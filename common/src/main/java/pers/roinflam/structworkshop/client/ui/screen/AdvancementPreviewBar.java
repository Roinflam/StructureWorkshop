package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.preview.StructurePreview;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 进度主题的预览工具条：预览框里右侧一列 20 的方框按钮（贴着说明框里圈，间隔 2），预览自带的几样工具从上往下排，
 * 「收起」单独压在最下面；开着的开关是金框。预览矮、一列放不下时在右上角排成几列（行内从左往右读，「收起」落在右下）。
 */
final class AdvancementPreviewBar extends SwWidget {
    private static final String COLLAPSE = "collapse";
    private static final float BTN = 20f, GAP = 2f, INSET = 2f;
    private static final Set<String> TOGGLES = Set.of("auto_rotate", "slice", "ground", "bounds", "block_entities");
    private static final Map<String, String> ICONS = Map.of(
            "auto_rotate", "preview.rotate", "ortho", "preview.view", "slice", "preview.layers",
            "ground", "preview.ground", "bounds", "preview.grid", "block_entities", "preview.blockEntities",
            "reset", "preview.reset", "fullscreen", "preview.fullscreen");

    private final StructurePreview preview;
    private final Runnable onCollapse;
    private Rect frame = Rect.EMPTY;
    private int pressIndex = -1;

    AdvancementPreviewBar(StructurePreview preview, Runnable onCollapse) {
        super(Component.empty());
        this.preview = preview;
        this.onCollapse = onCollapse;
    }

    private List<String> keys() {
        List<String> k = new ArrayList<>(preview.toolKeys());
        k.add(COLLAPSE);
        return k;
    }

    /** 排在 frame（预览框）里；自己的区域取按钮排出来的外包框，别处的鼠标照常给预览。 */
    void place(Rect previewFrame) {
        frame = previewFrame;
        List<Rect> cells = cells(keys().size());
        if (cells.isEmpty()) {
            bounds(0f, 0f, 0f, 0f);
            return;
        }
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (Rect c : cells) {
            x0 = Math.min(x0, c.x());
            y0 = Math.min(y0, c.y());
            x1 = Math.max(x1, c.right());
            y1 = Math.max(y1, c.bottom());
        }
        bounds(x0, y0, x1 - x0, y1 - y0);
    }

    /** 每个按钮的格；最后一个是「收起」。 */
    private List<Rect> cells(int n) {
        List<Rect> out = new ArrayList<>();
        if (frame.isEmpty() || n == 0) {
            return out;
        }
        float right = (float) Math.floor(frame.right()) - INSET;
        float top = (float) Math.floor(frame.y()) + INSET;
        float bottom = (float) Math.floor(frame.bottom()) - INSET;
        int rows = Math.max(1, (int) Math.floor((bottom - top + GAP) / (BTN + GAP)));
        if (rows >= n) {
            for (int i = 0; i < n - 1; i++) {
                out.add(new Rect(right - BTN, top + i * (BTN + GAP), BTN, BTN));
            }
            out.add(new Rect(right - BTN, bottom - BTN, BTN, BTN));
            return out;
        }
        int cols = (n + rows - 1) / rows;
        for (int i = 0; i < n; i++) {
            int idx = i == n - 1 ? rows * cols - 1 : i;
            int r = idx / cols;
            int c = idx % cols;
            out.add(new Rect(right - (cols - c) * BTN - (cols - 1 - c) * GAP, top + r * (BTN + GAP), BTN, BTN));
        }
        return out;
    }

    private int indexAt(double mx, double my, List<Rect> cells) {
        for (int i = 0; i < cells.size(); i++) {
            Rect c = cells.get(i);
            if (mx >= c.x() && mx < c.right() && my >= c.y() && my < c.bottom()) {
                return i;
            }
        }
        return -1;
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
        pressIndex = button == 0 ? indexAt(mx, my, cells(keys().size())) : -1;
        return super.onMouseDown(mx, my, button);
    }

    @Override
    public void onClick(double mx, double my) {
        List<String> k = keys();
        int i = indexAt(mx, my, cells(k.size()));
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
        List<Rect> cells = cells(k.size());
        boolean dis = !interactive() || preview.state() == StructurePreview.State.EMPTY;
        int hov = contains(mx, my) ? indexAt(mx, my, cells) : -1;
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < cells.size(); i++) {
                String key = k.get(i);
                Rect c = cells.get(i);
                boolean collapseKey = COLLAPSE.equals(key);
                boolean d = dis && !collapseKey;
                boolean on = TOGGLES.contains(key) && preview.toolOn(key);
                boolean over = i == hov;
                PartState st = PartState.of(over, pressed && pressIndex == i, over ? 1f : 0f, 0f, d, false, on);
                Ui.paint(b, Part.ICON_BUTTON, Variant.DEFAULT, st, c.x(), c.y(), c.w(), c.h());
                if (collapseKey) {
                    AdvancementPaint.collapseGlyph(b, c.x(), c.y(), c.w(), c.h(), true);
                } else {
                    AdvancementPaint.item(b, ICONS.get(key), c.x() + 2f, c.y() + 2f);
                }
                if (over && screen() != null) {
                    screen().offerTooltip(key, new SwTooltip(fullName(key), null, null), c.x(), c.y(), c.w(), c.h());
                }
            }
        }
    }
}
