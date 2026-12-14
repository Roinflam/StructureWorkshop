package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;

// 没有 SwScreen 在画、也不在 withGameScale 里时，取游戏自己的缩放（s = guiScale、f = 1）。
// 裁剪一律走这里的 pushScissor / popScissor：按物理像素维护栈，不经 GuiGraphics 的 int 栈。
public final class UiCanvas {
    public record PxRect(int x, int y, int w, int h) {
    }

    @Nullable
    private static UiCanvas active;
    private static final List<PxRect> SCISSORS = new ArrayList<>();

    private final int s;
    private final float f;
    private final double guiScale;

    private UiCanvas(int s, double guiScale) {
        this.s = Math.max(1, s);
        this.guiScale = guiScale;
        this.f = (float) (this.s / guiScale);
    }

    private static UiCanvas game() {
        Window w = Minecraft.getInstance().getWindow();
        double gs = Math.max(1.0, w.getGuiScale());
        UiCanvas c = new UiCanvas((int) Math.round(gs), gs);
        return c;
    }

    public static UiCanvas current() {
        UiCanvas a = active;
        return a != null ? a : game();
    }

    static UiCanvas ofGame() {
        return game();
    }

    static UiCanvas ofScale(int s) {
        return new UiCanvas(s, Math.max(1.0, Minecraft.getInstance().getWindow().getGuiScale()));
    }

    @Nullable
    static UiCanvas enter(@Nullable UiCanvas c) {
        UiCanvas old = active;
        active = c;
        return old;
    }

    static void restore(@Nullable UiCanvas old) {
        active = old;
    }

    public int s() {
        return s;
    }

    public float f() {
        return f;
    }

    public double guiScale() {
        return guiScale;
    }

    public float px() {
        return 1f / s;
    }

    public PxRect toPhysical(GuiGraphics g, float x, float y, float w, float h) {
        Matrix4f m = g.pose().last().pose();
        double x0 = (m.m00() * x + m.m30()) * guiScale;
        double y0 = (m.m11() * y + m.m31()) * guiScale;
        double x1 = (m.m00() * (x + w) + m.m30()) * guiScale;
        double y1 = (m.m11() * (y + h) + m.m31()) * guiScale;
        int ix0 = (int) Math.round(x0);
        int iy0 = (int) Math.round(y0);
        int ix1 = (int) Math.round(x1);
        int iy1 = (int) Math.round(y1);
        return new PxRect(ix0, iy0, Math.max(0, ix1 - ix0), Math.max(0, iy1 - iy0));
    }

    public void pushScissor(GuiGraphics g, float x, float y, float w, float h) {
        g.flush();
        PxRect r = toPhysical(g, x, y, w, h);
        if (!SCISSORS.isEmpty()) {
            PxRect top = SCISSORS.get(SCISSORS.size() - 1);
            int nx0 = Math.max(top.x(), r.x());
            int ny0 = Math.max(top.y(), r.y());
            int nx1 = Math.min(top.x() + top.w(), r.x() + r.w());
            int ny1 = Math.min(top.y() + top.h(), r.y() + r.h());
            r = new PxRect(nx0, ny0, Math.max(0, nx1 - nx0), Math.max(0, ny1 - ny0));
        }
        SCISSORS.add(r);
        apply(r);
    }

    public void popScissor(GuiGraphics g) {
        g.flush();
        if (SCISSORS.isEmpty()) {
            RenderSystem.disableScissor();
            return;
        }
        SCISSORS.remove(SCISSORS.size() - 1);
        reapplyScissor();
    }

    public void reapplyScissor() {
        if (SCISSORS.isEmpty()) {
            RenderSystem.disableScissor();
        } else {
            apply(SCISSORS.get(SCISSORS.size() - 1));
        }
    }

    public int scissorDepth() {
        return SCISSORS.size();
    }

    @Nullable
    public PxRect currentScissor() {
        return SCISSORS.isEmpty() ? null : SCISSORS.get(SCISSORS.size() - 1);
    }

    // 上一帧画到一半抛了异常会留下没配对的 push，这里清空并关掉 GL 裁剪，免得之后整个界面都被裁在一个小框里
    static void resetScissors() {
        if (!SCISSORS.isEmpty()) {
            SCISSORS.clear();
            RenderSystem.disableScissor();
        }
    }

    private static void apply(PxRect r) {
        int fbH = Minecraft.getInstance().getWindow().getHeight();
        // GL 的裁剪框原点在左下角
        RenderSystem.enableScissor(r.x(), fbH - (r.y() + r.h()), r.w(), r.h());
    }

    public static void withGameScale(GuiGraphics g, Runnable body) {
        UiCanvas old = enter(game());
        try {
            body.run();
        } finally {
            restore(old);
        }
    }
}
