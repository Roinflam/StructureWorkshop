package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

import java.util.ArrayList;
import java.util.List;

/**
 * 图册的筛选纸条整张：每类一行，左边一列节名（宽 34），右边方框选项排成等宽的格子（分类两列，选项多于 4 个的四列，
 * 少的一项一列，格距 8、行距 2）；「状态」是几个圈字；分隔线下面一行左边「只看有问题的」方框、右边「清除筛选」可点文字。
 * 区域就是纸条本身（弹层正文不留内边距），坐标都相对纸条左上角。
 */
final class BookFilterSheet extends SwWidget {
    /** 纸条宽 280：框 1 + 行左右各 5 + 节名列 34，剩下给格子。 */
    static final int WIDTH = 280, BORDER = 1, PAD_X = 5, LABEL_W = 34, PAD_Y = 3;
    static final int CELL_H = 10, BOX_W = 11, BOX_TEXT = 2, COL_GAP = 8, ROW_GAP = 2, GRID_PAD = 2;
    static final int SEG_H = 14, SEG_PAD = 4, LAST_H = 14, RULE_GAP = 2, RULE_INSET = 3;

    record Item(Component label, Component count, boolean on, Runnable toggle) {
    }

    record Section(Component title, List<Item> items, boolean segmented) {
    }

    private List<Section> sections = List.of();
    private Component problemsLabel = Component.empty(), clearLabel = Component.empty();
    private boolean problemsOn, clearEnabled;
    private Runnable onProblems = () -> {
    }, onClear = () -> {
    };
    private int pressIndex = -1;

    BookFilterSheet() {
        super(Component.empty());
    }

    void set(List<Section> sections, Component problemsLabel, boolean problemsOn, Runnable onProblems,
             Component clearLabel, boolean clearEnabled, Runnable onClear) {
        this.sections = sections;
        this.problemsLabel = problemsLabel;
        this.problemsOn = problemsOn;
        this.onProblems = onProblems;
        this.clearLabel = clearLabel;
        this.clearEnabled = clearEnabled;
        this.onClear = onClear;
    }

    static int columns(int sectionIndex, int n) {
        return n > 4 ? (sectionIndex == 0 ? 2 : 4) : Math.max(1, n);
    }

    static int cellWidth(int cols) {
        int inner = WIDTH - 2 * BORDER - 2 * PAD_X - LABEL_W;
        return (inner - (cols - 1) * COL_GAP) / cols;
    }

    private static int sectionHeight(Section s, int si) {
        if (s.segmented()) {
            return SEG_H;
        }
        int rows = (s.items().size() + columns(si, s.items().size()) - 1) / columns(si, s.items().size());
        return GRID_PAD * 2 + rows * CELL_H + Math.max(0, rows - 1) * ROW_GAP;
    }

    private int contentH() {
        int h = PAD_Y;
        for (int i = 0; i < sections.size(); i++) {
            h += sectionHeight(sections.get(i), i);
        }
        return h + RULE_GAP * 2 + 1 + LAST_H + PAD_Y;
    }

    @Override
    public float preferredHeight(float width) {
        return contentH();
    }

    /** 一个能点的东西：{x, y, w, h}，相对屏幕；顺序是各节各项，再是「只看有问题的」「清除筛选」。 */
    private List<int[]> hits() {
        List<int[]> out = new ArrayList<>();
        int x0 = (int) Math.floor(fx()), y = (int) Math.floor(fy()) + PAD_Y;
        int cx0 = x0 + BORDER + PAD_X + LABEL_W;
        for (int si = 0; si < sections.size(); si++) {
            Section s = sections.get(si);
            if (s.segmented()) {
                int x = cx0;
                for (Item it : s.items()) {
                    int w = (int) Math.ceil(UiText.width(it.label(), TextRole.BODY)) + 2 * SEG_PAD;
                    out.add(new int[]{x, y, w, SEG_H});
                    x += w;
                }
            } else {
                int cols = columns(si, s.items().size());
                int cw = cellWidth(cols);
                for (int i = 0; i < s.items().size(); i++) {
                    out.add(new int[]{cx0 + (i % cols) * (cw + COL_GAP), y + GRID_PAD + (i / cols) * (CELL_H + ROW_GAP),
                            cw, CELL_H});
                }
            }
            y += sectionHeight(s, si);
        }
        y += RULE_GAP * 2 + 1;
        int pw = BOX_W + BOX_TEXT + (int) Math.ceil(UiText.width(problemsLabel, TextRole.BODY));
        out.add(new int[]{x0 + BORDER + PAD_X, y + 2, pw, CELL_H});
        int lw = (int) Math.ceil(UiText.width(clearLabel, TextRole.BODY));
        out.add(new int[]{x0 + WIDTH - BORDER - PAD_X - lw, y + 3, lw, CELL_H});
        return out;
    }

    private static int indexAt(double mx, double my, List<int[]> hits) {
        for (int i = 0; i < hits.size(); i++) {
            int[] r = hits.get(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                return i;
            }
        }
        return -1;
    }

    private Runnable action(int index) {
        int i = index;
        for (Section s : sections) {
            if (i < s.items().size()) {
                return s.items().get(i).toggle();
            }
            i -= s.items().size();
        }
        if (i == 0) {
            return onProblems;
        }
        return clearEnabled ? onClear : null;
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    protected void playPressSound() {
        playClickSound();
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        pressIndex = button == 0 ? indexAt(mx, my, hits()) : -1;
        return super.onMouseDown(mx, my, button);
    }

    @Override
    public void onClick(double mx, double my) {
        int i = indexAt(mx, my, hits());
        if (i < 0 || i != pressIndex) {
            return;
        }
        Runnable r = action(i);
        if (r != null) {
            r.run();
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        List<int[]> hits = hits();
        int hov = contains(mx, my) ? indexAt(mx, my, hits) : -1;
        int x0 = (int) Math.floor(fx()), y = (int) Math.floor(fy()) + PAD_Y;
        int ink = Ui.text(Tone.PRIMARY), sepia = Ui.text(Tone.SECONDARY);
        int k = 0;
        try (UiBatch b = UiBatch.begin(g)) {
            for (int si = 0; si < sections.size(); si++) {
                Section s = sections.get(si);
                b.text(s.title(), x0 + BORDER + PAD_X, y + 3, TextRole.BODY, sepia);
                for (Item it : s.items()) {
                    int[] r = hits.get(k);
                    boolean over = k == hov;
                    boolean down = over && pressed && pressIndex == k;
                    if (s.segmented()) {
                        Ui.paint(b, Part.SEGMENT, Variant.DEFAULT, PartState.of(over, down, over ? 1f : 0f, 0f, false,
                                false, it.on()), r[0], r[1], r[2], r[3]);
                        b.text(it.label(), r[0] + SEG_PAD, r[1] + 3, TextRole.BODY, ink);
                    } else {
                        drawCheck(b, it.label(), it.count(), it.on(), over, down, r, ink);
                    }
                    k++;
                }
                y += sectionHeight(s, si);
            }
            y += RULE_GAP;
            b.quad(x0 + RULE_INSET, y, x0 + WIDTH - RULE_INSET, y + 1, BookSkin.RULE);
            int[] pr = hits.get(k);
            boolean overP = k == hov;
            drawCheck(b, problemsLabel, null, problemsOn, overP, overP && pressed && pressIndex == k, pr, ink);
            k++;
            int[] cr = hits.get(k);
            boolean overC = k == hov && clearEnabled;
            boolean downC = overC && pressed && pressIndex == k;
            Ui.paint(b, Part.BUTTON, Variant.LINK, PartState.of(overC, downC, overC ? 1f : 0f, 0f, !clearEnabled,
                    false, false), cr[0], cr[1], cr[2], cr[3]);
            int lc = Ui.text(!clearEnabled ? Tone.DISABLED : overC ? Tone.LINK_HOVER : Tone.LINK);
            b.text(clearLabel, cr[0], cr[1] + 1, TextRole.BODY, lc);
            float uy = cr[1] + 1 + UiText.glyphHeight(TextRole.BODY);
            b.quad(cr[0], uy, cr[0] + cr[2], uy + 1f, lc);
        }
    }

    private void drawCheck(UiBatch b, Component label, Component count, boolean on, boolean over, boolean down,
                           int[] r, int ink) {
        Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT, PartState.of(over, down, over ? 1f : 0f, 0f, false, false, false)
                .withSelectT(on ? 1f : 0f), r[0], r[1], BOX_W, CELL_H);
        int tx = r[0] + BOX_W + BOX_TEXT;
        float room = r[0] + r[2] - tx;
        Component cnt = count == null ? null : Component.literal(" ").append(count);
        float cntW = cnt == null ? 0f : UiText.width(cnt, TextRole.BODY);
        FormattedCharSequence name = UiText.ellipsize(label, Math.max(0f, room - cntW), TextRole.BODY);
        b.text(name, tx, r[1] + 1, TextRole.BODY, ink);
        if (cnt != null) {
            b.text(cnt, tx + UiText.width(name, TextRole.BODY), r[1] + 1, TextRole.BODY, ink);
        }
        if (over && screen() != null && UiText.width(label, TextRole.BODY) > room - cntW) {
            screen().offerTooltip(label.getString(), new SwTooltip(label, null, null), r[0], r[1], r[2], r[3]);
        }
    }
}
