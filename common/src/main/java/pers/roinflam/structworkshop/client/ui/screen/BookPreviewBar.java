package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.preview.StructurePreview;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 图册图版下沿的工具条：预览自带的几样工具加最后一个「收起」，写成两行可点文字。上下两行左对齐，每列宽取这一列最宽的字，
 * 剩下的空均分给列距；开着的开关红字，关着的蓝字，悬停、按下变黑。
 */
final class BookPreviewBar extends SwWidget {
    static final String COLLAPSE = "collapse";
    static final int ROW_H = 10, ROWS = 2;
    private static final Set<String> TOGGLES = Set.of("auto_rotate", "slice", "ground", "bounds", "block_entities");

    private final StructurePreview preview;
    private final Runnable onCollapse;
    private int pressIndex = -1;

    BookPreviewBar(StructurePreview preview, Runnable onCollapse) {
        super(Component.empty());
        this.preview = preview;
        this.onCollapse = onCollapse;
    }

    /** 开关类的工具（开着时红字、纸条里打勾），别的是点一下就做的动作。 */
    static boolean isToggle(String key) {
        return TOGGLES.contains(key);
    }

    private List<String> keys() {
        List<String> k = new ArrayList<>(preview.toolKeys());
        k.add(COLLAPSE);
        return k;
    }

    static Component label(String key) {
        // 图版下面第一列放得下四个字，「自动旋转」写全，其余和经典菜单的按钮字一样
        return "auto_rotate".equals(key) ? Component.translatable("structworkshop.book.tool.auto_rotate")
                : Component.translatable("structworkshop.classic.tool." + key);
    }

    /** 窄窗口「预览」纸条里每项后面的说明。 */
    static Component note(String key) {
        return Component.translatable("structworkshop.book.tool." + key + ".note");
    }

    private static Component fullName(String key) {
        return COLLAPSE.equals(key) ? Names.t("detail.collapse_preview")
                : Component.translatable("structworkshop.preview.tool." + key);
    }

    /** 每项的 {x, y, 字宽}：先排满第一行，余下的排第二行，第 i 项在第 i % cols 列。 */
    static int[][] cells(int x0, int y0, int width, int[] textW) {
        int n = textW.length;
        int cols = Math.max(1, (n + ROWS - 1) / ROWS);
        int[] colW = new int[cols];
        for (int i = 0; i < n; i++) {
            colW[i % cols] = Math.max(colW[i % cols], textW[i]);
        }
        int used = 0;
        for (int w : colW) {
            used += w;
        }
        int gaps = cols - 1;
        int spare = Math.max(0, width - used);
        int[] colX = new int[cols];
        int x = x0;
        for (int c = 0; c < cols; c++) {
            colX[c] = x;
            // 除不尽的那几像素给靠右的列距，最后一列的右边正好落在区域右边
            int gap = gaps == 0 ? 0 : spare / gaps + (c >= gaps - spare % gaps ? 1 : 0);
            x += colW[c] + gap;
        }
        int[][] out = new int[n][];
        for (int i = 0; i < n; i++) {
            out[i] = new int[] {colX[i % cols], y0 + (i / cols) * ROW_H, textW[i]};
        }
        return out;
    }

    private int[][] cells(List<String> k) {
        int[] tw = new int[k.size()];
        for (int i = 0; i < tw.length; i++) {
            tw[i] = (int) Math.ceil(UiText.width(label(k.get(i)), TextRole.BODY));
        }
        return cells((int) Math.floor(fx()), (int) Math.floor(fy()), (int) Math.floor(fw()), tw);
    }

    private static int indexAt(double mx, double my, int[][] cells) {
        for (int i = 0; i < cells.length; i++) {
            int[] c = cells[i];
            if (mx >= c[0] && mx < c[0] + c[2] && my >= c[1] && my < c[1] + ROW_H) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        pressIndex = button == 0 ? indexAt(mx, my, cells(keys())) : -1;
        return super.onMouseDown(mx, my, button);
    }

    @Override
    public void onClick(double mx, double my) {
        List<String> k = keys();
        int i = indexAt(mx, my, cells(k));
        if (i < 0 || i != pressIndex) {
            return;
        }
        if (COLLAPSE.equals(k.get(i))) {
            onCollapse.run();
        } else {
            preview.clickTool(k.get(i));
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        List<String> k = keys();
        int[][] cells = cells(k);
        boolean dis = !interactive() || preview.state() == StructurePreview.State.EMPTY;
        int hov = contains(mx, my) ? indexAt(mx, my, cells) : -1;
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < cells.length; i++) {
                String key = k.get(i);
                int[] c = cells[i];
                boolean d = dis && !COLLAPSE.equals(key);
                boolean on = TOGGLES.contains(key) && preview.toolOn(key);
                boolean over = i == hov && !d;
                boolean down = over && pressed && pressIndex == i;
                Ui.paint(b, Part.BUTTON, Variant.LINK, PartState.of(over, down, over ? 1f : 0f, 0f, d, false, false),
                        c[0], c[1], c[2], ROW_H);
                Tone tone = d ? Tone.DISABLED : over ? Tone.LINK_HOVER : on ? Tone.DANGER : Tone.LINK;
                int color = Ui.text(tone);
                float ty = (float) Math.floor(UiText.centerY(c[1], ROW_H, TextRole.BODY));
                b.text(label(key), c[0], ty, TextRole.BODY, color);
                float uy = ty + UiText.glyphHeight(TextRole.BODY);
                b.quad(c[0], uy, c[0] + c[2], uy + 1f, color);
                if (i == hov && screen() != null) {
                    screen().offerTooltip(key, new SwTooltip(fullName(key), null, null), c[0], c[1], c[2], ROW_H);
                }
            }
        }
    }
}
