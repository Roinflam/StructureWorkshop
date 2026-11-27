package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;

/**
 * 这一帧的缩放上下文（设计 10.1）：界面倍数 s、相对游戏缩放的比例 f = s / guiScale、游戏的 guiScale。
 * 没有 SwScreen 在画、也不在 {@link #withGameScale} 里时，取游戏自己的缩放（s = guiScale、f = 1）。
 * 裁剪一律走这里的 pushScissor / popScissor：按物理像素维护栈，不经 GuiGraphics 的 int 栈。
 */
public final class UiCanvas {
    /** 物理像素矩形，左上原点。 */
    public record PxRect(int x, int y, int w, int h) {
    }

    /** SwScreen 画界面期间设进来的上下文；为空就用游戏缩放。只在渲染线程读写。 */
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

    /** 游戏当前缩放下的上下文。 */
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

    /** 游戏当前缩放的上下文（SwScreen 还没算出自己的倍数时先用它）。 */
    static UiCanvas ofGame() {
        return game();
    }

    /** 按界面倍数 s 建一个上下文（SwScreen 用）。 */
    static UiCanvas ofScale(int s) {
        return new UiCanvas(s, Math.max(1.0, Minecraft.getInstance().getWindow().getGuiScale()));
    }

    /** 设进当前上下文，返回之前的，画完用 {@link #restore} 还回去。 */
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

    /** 一个物理像素合多少界面像素。 */
    public float px() {
        return 1f / s;
    }

    /** 界面像素矩形换成物理像素：按当前 pose 的平移和缩放，再乘 guiScale，取整到物理像素。 */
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

    /** 先把已排队的绘制画出去，再和栈顶求交并设上 GL 裁剪。 */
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

    /** 恢复上一层裁剪；栈空了就关掉裁剪。多调一次不报错。 */
    public void popScissor(GuiGraphics g) {
        g.flush();
        if (SCISSORS.isEmpty()) {
            RenderSystem.disableScissor();
            return;
        }
        SCISSORS.remove(SCISSORS.size() - 1);
        reapplyScissor();
    }

    /** 别人动过 GL 裁剪后（离屏绘制等），按栈顶重新设。 */
    public void reapplyScissor() {
        if (SCISSORS.isEmpty()) {
            RenderSystem.disableScissor();
        } else {
            apply(SCISSORS.get(SCISSORS.size() - 1));
        }
    }

    /** 当前裁剪栈有几层（0 = 没裁剪）。 */
    public int scissorDepth() {
        return SCISSORS.size();
    }

    /** 栈顶的物理像素裁剪框，没有时为 null。 */
    @Nullable
    public PxRect currentScissor() {
        return SCISSORS.isEmpty() ? null : SCISSORS.get(SCISSORS.size() - 1);
    }

    /**
     * 一帧开始 / 结束时调用：上一帧画到一半抛了异常会留下没配对的 push，这里清空并关掉 GL 裁剪，
     * 免得之后整个界面都被裁在一个小框里。
     */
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

    /** HUD 用：这段里 s = guiScale、f = 1，不受上一帧界面留下的倍数影响。 */
    public static void withGameScale(GuiGraphics g, Runnable body) {
        UiCanvas old = enter(game());
        try {
            body.run();
        } finally {
            restore(old);
        }
    }
}
