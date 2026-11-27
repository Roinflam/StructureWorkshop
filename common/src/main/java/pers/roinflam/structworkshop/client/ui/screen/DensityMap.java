package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.DensityModel;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 简易页稀有度右边那张 64×64 的密度示意图：代表 2048×2048 格，图纸蓝底，按 spacing × 16 画网格，
 * 每格点一个铜色点（按出现概率去掉一部分），中间画玩家标记。参数没变就不重算。
 */
final class DensityMap extends SwWidget {
    public static final float SIZE = 64f;

    private final Supplier<StructureEntry> entry;
    private int lastSpacing = -1;
    private int lastSeparation = -1;
    private float lastChance = -1f;
    private int lastSalt;
    @Nullable
    private DensityModel.Result model;

    DensityMap(Supplier<StructureEntry> entry) {
        super(Component.empty());
        this.entry = entry;
        tooltip(new SwTooltip(Names.t("simple.map.title"), Names.t("simple.map.body"), null));
    }

    /** 图册：上面一行「密度示意」，51×51 褪色墨框 + 8 格淡方格，红点画在框内 49×49 里，下面一行「2048 格」。 */
    static final float BOOK_SIZE = 51f;

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    /** 经典菜单：66 见方黑底灰边，内 64 格一像素代表 32 格，区域线暗灰，点是 2×2 黄点；标题和说明由外面写在右边。 */
    static final float CLASSIC_SIZE = 66f;

    private static boolean classic() {
        return Ui.skin().plainControls();
    }

    private static boolean adv() {
        return Ui.skin().sectionBars();
    }

    @Override
    public float preferredHeight(float width) {
        if (adv()) {
            return SIZE;
        }
        return book() ? BOOK_SIZE + 20f : classic() ? CLASSIC_SIZE : SIZE + UiText.lineHeight(TextRole.CAPTION) + 2f;
    }

    @Override
    public float preferredWidth() {
        return book() ? BOOK_SIZE : classic() ? CLASSIC_SIZE : SIZE;
    }

    /** 草地 n 见方（两种深浅的绿按固定伪随机撒，同原型），外面 1 圈黑；区块网格暗绿线，每个点 2×2 橙、右下压一圈暗影。 */
    void paintAdvancement(GuiGraphics g, float fx, float fy, int n) {
        StructureEntry e = entry.get();
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        try (UiBatch b = UiBatch.begin(g)) {
            b.quad(x - 1, y - 1, x + n + 1, y + n + 1, 0xFF000000);
            b.quad(x, y, x + n, y + n, 0xFF5B8731);
            long seed = 7;
            for (int py = 0; py < n; py++) {
                for (int px = 0; px < n; px++) {
                    seed = seed * 16807 % 2147483647L;
                    int c = 0;
                    if (seed / 2147483647.0 < 0.18) {
                        c = 0xFF6A9A3A;
                    } else {
                        seed = seed * 16807 % 2147483647L;
                        if (seed / 2147483647.0 < 0.1) {
                            c = 0xFF4A7226;
                        }
                    }
                    if (c != 0) {
                        b.quad(x + px, y + py, x + px + 1, y + py + 1, c);
                    }
                }
            }
            if (e == null || e.placement().mode() != PlacementMode.GRID) {
                return;
            }
            DensityModel.Result m = model(e);
            float cell = m.cellFrac() * n;
            if (cell >= 2f) {
                for (float gx = m.originFrac() * n; gx < n; gx += cell) {
                    int k = Math.round(gx);
                    if (k >= 1 && k < n) {
                        b.quad(x + k, y, x + k + 1, y + n, 0xFF3E5E22);
                        b.quad(x, y + k, x + n, y + k + 1, 0xFF3E5E22);
                    }
                }
            }
            if (!e.enabled()) {
                return;
            }
            for (float[] pnt : m.points()) {
                int px = (int) Math.floor(pnt[0] * n);
                int py = (int) Math.floor(pnt[1] * n);
                if (px >= 0 && py >= 0 && px + 3 <= n && py + 3 <= n) {
                    b.quad(x + px + 2, y + py, x + px + 3, y + py + 3, 0xFF3F2A00);
                    b.quad(x + px, y + py + 2, x + px + 2, y + py + 3, 0xFF3F2A00);
                    b.quad(x + px, y + py, x + px + 2, y + py + 2, 0xFFFFAA00);
                }
            }
        }
    }

    private void drawClassic(GuiGraphics g) {
        StructureEntry e = entry.get();
        int x = (int) Math.floor(fx());
        int y = (int) Math.floor(fy());
        int n = (int) CLASSIC_SIZE;
        int in = n - 2;
        try (UiBatch b = UiBatch.begin(g)) {
            b.quad(x, y, x + n, y + n, 0xFF000000);
            b.quad(x, y, x + n, y + 1, 0xFF808080);
            b.quad(x, y + n - 1, x + n, y + n, 0xFF808080);
            b.quad(x, y + 1, x + 1, y + n - 1, 0xFF808080);
            b.quad(x + n - 1, y + 1, x + n, y + n - 1, 0xFF808080);
            if (e == null || e.placement().mode() != PlacementMode.GRID) {
                return;
            }
            DensityModel.Result m = model(e);
            float cell = m.cellFrac() * in;
            if (cell >= 2f) {
                for (float gx = m.originFrac() * in; gx < in; gx += cell) {
                    int k = (int) Math.floor(gx);
                    if (k >= 1 && k < in) {
                        b.quad(x + 1 + k, y + 1, x + 2 + k, y + 1 + in, 0xFF262626);
                        b.quad(x + 1, y + 1 + k, x + 1 + in, y + 2 + k, 0xFF262626);
                    }
                }
            }
            for (float[] pnt : m.points()) {
                int px = (int) Math.floor(pnt[0] * in);
                int py = (int) Math.floor(pnt[1] * in);
                if (px >= 0 && py >= 0 && px <= in - 2 && py <= in - 2) {
                    b.quad(x + 1 + px, y + 1 + py, x + 3 + px, y + 3 + py, 0xFFFFFF55);
                }
            }
        }
    }

    private void drawBook(GuiGraphics g) {
        StructureEntry e = entry.get();
        float x = (float) Math.floor(fx());
        float y = (float) Math.floor(fy());
        try (UiBatch b = UiBatch.begin(g)) {
            Component title = Names.t("simple.map.title");
            Component cap = Names.t("simple.map.caption");
            int sepia = Ui.text(Tone.SECONDARY);
            b.text(title, x + (float) Math.floor((BOOK_SIZE - BookPaper.width(title)) / 2f), y + 1f, TextRole.BODY,
                    sepia);
            Ui.paint(b, Part.PREVIEW_FRAME, PartState.NORMAL, x, y + 10f, BOOK_SIZE, BOOK_SIZE);
            b.text(cap, x + (float) Math.floor((BOOK_SIZE - BookPaper.width(cap)) / 2f), y + 10f + BOOK_SIZE + 1f,
                    TextRole.BODY, sepia);
            if (e == null || e.placement().mode() != PlacementMode.GRID || !e.enabled()) {
                return;
            }
            DensityModel.Result m = model(e);
            // 原型：区域边长 512 格以上的点画 2×2，更密的画 1×1
            float dot = e.placement().spacing() * 16 >= 512 ? 2f : 1f;
            float ix = x + 1f;
            float iy = y + 11f;
            for (float[] pnt : m.points()) {
                float px = (float) Math.floor(pnt[0] * 49f);
                float py = (float) Math.floor(pnt[1] * 49f);
                if (px + dot <= 49f && py + dot <= 49f && px >= 0f && py >= 0f) {
                    b.quad(ix + px, iy + py, ix + px + dot, iy + py + dot, BookSkin.RED);
                }
            }
        }
    }

    private DensityModel.Result model(StructureEntry e) {
        StructureEntry.PlacementRules p = e.placement();
        if (model == null || p.spacing() != lastSpacing || p.separation() != lastSeparation
                || p.chance() != lastChance || p.salt() != lastSalt) {
            model = DensityModel.compute(p.spacing(), p.separation(), p.chance(), p.salt());
            lastSpacing = p.spacing();
            lastSeparation = p.separation();
            lastChance = p.chance();
            lastSalt = p.salt();
        }
        return model;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        if (adv()) {
            paintAdvancement(g, fx(), fy(), (int) SIZE);
            return;
        }
        if (book()) {
            drawBook(g);
            return;
        }
        if (classic()) {
            drawClassic(g);
            return;
        }
        StructureEntry e = entry.get();
        float x = fx() + (fw() - SIZE) / 2f;
        float y = fy();
        try (UiBatch b = UiBatch.begin(g)) {
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            UiDraw.roundRect(b, x, y, SIZE, SIZE, UiTheme.R_SM, UiTheme.BLUEPRINT);
            UiDraw.roundRectStroke(b, x, y, SIZE, SIZE, UiTheme.R_SM, 1f, UiTheme.BLUEPRINT_BORDER);
            if (e != null && e.placement().mode() == PlacementMode.GRID) {
                DensityModel.Result m = model(e);
                float cell = m.cellFrac() * SIZE;
                if (cell >= 3f) {
                    for (float gx = m.originFrac() * SIZE; gx < SIZE; gx += cell) {
                        if (gx > 0.5f) {
                            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                            b.quad(x + gx, y + 1f, x + gx + b.px(), y + SIZE - 1f, UiTheme.BLUEPRINT_GRID_MINOR);
                            b.quad(x + 1f, y + gx, x + SIZE - 1f, y + gx + b.px(), UiTheme.BLUEPRINT_GRID_MINOR);
                        }
                    }
                }
                float r = SIZE >= 64f && cell >= 6f ? 1.2f : 0.8f;
                for (float[] pnt : m.points()) {
                    b.quad(x + pnt[0] * SIZE - r, y + pnt[1] * SIZE - r, x + pnt[0] * SIZE + r,
                            y + pnt[1] * SIZE + r, UiTheme.AMBER);
                }
            }
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            // 玩家标记：中心一个小三角
            float cx = x + SIZE / 2f;
            float cy = y + SIZE / 2f;
            b.tri(cx, cy - 3f, UiTheme.TEXT_PRIMARY, cx - 2.5f, cy + 2.5f, UiTheme.TEXT_PRIMARY, cx + 2.5f, cy + 2.5f,
                    UiTheme.TEXT_PRIMARY);
            UiDecor.cornerBrackets(b, x, y, SIZE, SIZE, 1f, 5f, 1f, UiTheme.withAlpha(UiTheme.accent(), 0.8f));
            Component cap = Names.t("simple.map.caption");
            b.text(cap, x + (SIZE - UiText.width(cap, TextRole.CAPTION)) / 2f, y + SIZE + 2f, TextRole.CAPTION,
                    UiTheme.TEXT_TERTIARY);
        }
    }
}
