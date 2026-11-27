package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.client.preview.StructurePreview;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 经典菜单预览下面那排工具按钮：预览自带的几样工具加最后一个「收起」，等宽均分、隔 2、余数给最后一个。
 * 按钮上写两个字，全名在提示里；开关类开着时照选中画。
 */
final class ClassicPreviewBar extends SwWidget {
    static final String COLLAPSE = "collapse";
    private static final int GAP = 2;
    private static final Set<String> TOGGLES = Set.of("auto_rotate", "slice", "ground", "bounds", "block_entities");

    private final StructurePreview preview;
    private final Runnable onCollapse;
    private int pressIndex = -1;

    ClassicPreviewBar(StructurePreview preview, Runnable onCollapse) {
        super(Component.empty());
        this.preview = preview;
        this.onCollapse = onCollapse;
    }

    private List<String> keys() {
        List<String> k = new ArrayList<>(preview.toolKeys());
        k.add(COLLAPSE);
        return k;
    }

    /** 第 i 格的 {x, 宽}，都是整数。 */
    private int[] cell(int i, int n) {
        int x0 = (int) Math.floor(fx());
        int total = (int) Math.floor(fw());
        int each = Math.max(0, (total - GAP * (n - 1)) / n);
        int x = x0 + i * (each + GAP);
        int w = i == n - 1 ? x0 + total - x : each;
        return new int[] {x, w};
    }

    private int indexAt(double mx, double my, int n) {
        if (my < fy() || my >= fy() + fh()) {
            return -1;
        }
        for (int i = 0; i < n; i++) {
            int[] c = cell(i, n);
            if (mx >= c[0] && mx < c[0] + c[1]) {
                return i;
            }
        }
        return -1;
    }

    private static Component shortName(String key) {
        return Component.translatable("structworkshop.classic.tool." + key);
    }

    private static Component fullName(String key) {
        return COLLAPSE.equals(key) ? Names.t("detail.collapse_preview")
                : Component.translatable("structworkshop.preview.tool." + key);
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        pressIndex = button == 0 ? indexAt(mx, my, keys().size()) : -1;
        return super.onMouseDown(mx, my, button);
    }

    @Override
    public void onClick(double mx, double my) {
        List<String> k = keys();
        int i = indexAt(mx, my, k.size());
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
        int n = k.size();
        boolean dis = !interactive() || preview.state() == StructurePreview.State.EMPTY;
        int hov = contains(mx, my) ? indexAt(mx, my, n) : -1;
        int y = (int) Math.floor(fy());
        int h = (int) Math.floor(fh());
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < n; i++) {
                String key = k.get(i);
                int[] c = cell(i, n);
                boolean collapseKey = COLLAPSE.equals(key);
                boolean d = dis && !collapseKey;
                boolean sel = TOGGLES.contains(key) && preview.toolOn(key);
                boolean over = i == hov;
                PartState st = PartState.of(over, pressed && pressIndex == i, over ? 1f : 0f, 0f, d, false, sel);
                Ui.paint(b, Part.BUTTON, Variant.SECONDARY, st, c[0], y, c[1], h);
                // 能来回点的开关悬停照普通悬停，字换淡黄
                Tone tone = d ? (sel ? Tone.SELECTED_DISABLED : Tone.DISABLED)
                        : over ? Tone.LINK_HOVER : sel ? Tone.SELECTED : Tone.PRIMARY;
                FormattedCharSequence seq = UiText.ellipsize(shortName(key), c[1] - 4f, TextRole.BODY);
                float tw = UiText.width(seq, TextRole.BODY);
                b.text(seq, (float) Math.floor(c[0] + (c[1] - tw) / 2f), UiText.centerY(y, h, TextRole.BODY),
                        TextRole.BODY, Ui.style(tone, Surface.BUTTON));
                if (over && screen() != null) {
                    screen().offerTooltip(key, new SwTooltip(fullName(key), null, null), c[0], y, c[1], h);
                }
            }
        }
    }
}
