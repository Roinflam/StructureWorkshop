package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.ScrollState;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

/**
 * 选方块弹窗（规格 7.3、warm notes 第 5 节）：最上一行写给哪种缺失方块选（从「全部换成…」进来时写全部几种），
 * 下面搜索框、带名称的方块格（客户端注册表里的全部方块，原版排前面）、「已选 名称 · ID」，确定后交回方块 ID。
 * 空气也列着：想把缺失方块变成空气就选它（和「清空」留空位不同）。目标能不能用以服务端为准。
 */
final class BlockPickerModal extends SwModal {
    /** 一格的方块；没有物品形态的（空气、水、火）画一个空框。 */
    record Entry(ResourceLocation id, Block block, Component name, String nameText, ItemStack stack) {
    }

    private static final String[] COMMON = {"minecraft:stone", "minecraft:cobblestone", "minecraft:stone_bricks",
            "minecraft:mossy_stone_bricks", "minecraft:polished_andesite", "minecraft:deepslate_bricks",
            "minecraft:sandstone", "minecraft:bricks", "minecraft:oak_planks", "minecraft:spruce_planks",
            "minecraft:oak_log", "minecraft:glass", "minecraft:dirt", "minecraft:torch", "minecraft:lantern",
            "minecraft:iron_bars", "minecraft:air"};

    private static List<Entry> cache;

    private static Entry entry(ResourceLocation id, Block b) {
        Component name = b.getName();
        return new Entry(id, b, name, name.getString(), new ItemStack(b.asItem()));
    }

    private final Component sourceId;
    private final long sourceCount;
    @Nullable
    private final ResourceLocation initial;
    private final Consumer<ResourceLocation> onPick;
    private SwTextField search;
    private Grid grid;
    private SwButton ok;
    @Nullable
    private Entry chosen;

    private BlockPickerModal(Component sourceId, long sourceCount, @Nullable ResourceLocation initial,
                             Consumer<ResourceLocation> onPick) {
        super(Names.t("remap.pick.title"), 460f);
        this.sourceId = sourceId;
        this.sourceCount = sourceCount;
        this.initial = initial;
        this.onPick = onPick;
    }

    /** sourceId 是那一行的缺失方块 ID（全部换成时是「全部 N 种缺失方块」），sourceCount 是格数。 */
    static void open(SwScreen parent, Component sourceId, long sourceCount, @Nullable ResourceLocation initial,
                     Consumer<ResourceLocation> onPick) {
        parent.pushModal(new BlockPickerModal(sourceId, sourceCount, initial, onPick));
    }

    static List<Entry> blocks() {
        if (cache == null) {
            List<Entry> out = new ArrayList<>();
            // 常用的建筑方块排最前，其余按注册顺序（原版在前，大致是创造物品栏的顺序）
            for (String c : COMMON) {
                ResourceLocation id = ResourceLocation.tryParse(c);
                Block b = id == null ? null : BuiltInRegistries.BLOCK.get(id);
                if (b != null && BuiltInRegistries.BLOCK.getKey(b).equals(id)) {
                    out.add(entry(id, b));
                }
            }
            java.util.Set<ResourceLocation> seen = new java.util.HashSet<>();
            for (Entry e : out) {
                seen.add(e.id());
            }
            for (Block b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
                ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b);
                if (seen.add(id)) {
                    out.add(entry(id, b));
                }
            }
            cache = List.copyOf(out);
        }
        return cache;
    }

    @Nullable
    static Entry find(@Nullable ResourceLocation id) {
        if (id == null) {
            return null;
        }
        for (Entry e : blocks()) {
            if (e.id().equals(id)) {
                return e;
            }
        }
        return null;
    }

    /** 缺失贴图：品红和黑两色的 2 × 2 棋盘格，和游戏里缺贴图的样子一致。 */
    static void paintMissing(UiBatch b, float x, float y, float size) {
        float h = size / 2f;
        b.quad(x, y, x + h, y + h, 0xFFF800F8);
        b.quad(x + h, y, x + size, y + h, 0xFF000000);
        b.quad(x, y + h, x + h, y + size, 0xFF000000);
        b.quad(x + h, y + h, x + size, y + size, 0xFFF800F8);
    }

    /** 方块图标画成 size 见方；物品图标本身是 16，别的尺寸靠缩放。 */
    static void paintBlock(GuiGraphics g, UiBatch b, @Nullable Entry e, float x, float y, float size) {
        if (e == null || e.stack().isEmpty()) {
            UiDraw.roundRectStroke(b, x + 1f, y + 1f, size - 2f, size - 2f, 1f, 1f, Ui.palette().divider());
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x, y, 0f);
        g.pose().scale(size / 16f, size / 16f, 1f);
        b.item(e.stack(), 0f, 0f);
        g.pose().popPose();
    }

    @Override
    protected void buildBody(SwPanel body) {
        if (BookPicker.book()) {
            buildBook(body);
            return;
        }
        body.add(Paint.fixed(RemapView.HEAD_H, (g, x, y, w, h, mx, my, hov) -> paintSource(g, x, y, w, h)));
        search = body.add(new SwTextField(Names.t("remap.pick.search"), 128, v -> refresh()).leadingIcon(UiIcon.SEARCH)
                .clearable(true));
        focusOnOpen(search);
        grid = body.add(new Grid());
        body.add(Paint.fixed(RemapView.HEAD_H, (g, x, y, w, h, mx, my, hov) -> paintChosen(g, x, y, w, h)));
        chosen = find(initial);
        refresh();
        grid.reveal(chosen);
    }

    // ================================================================ 图册

    /**
     * 图册照原型（DRAW.blocks）：一行「源方块 ID × 块数」（标签列 42），放大镜 + 搜索横线一行 16，隔 2 是两列方块格
     * （26 高，图标 16 在格左 4、顶 5，名字和褐字 ID 两行），选中红圈，隔 4 一行「已选 名称 · ID」。
     * 格子区按行数收高，至少 100，书高到原型的上限 400 后自己滚。
     */
    private static final float BOOK_CELL_H = 26f, BOOK_LIST_MIN = 100f, BOOK_DESIGN_MAX = 400f, BOOK_LINE = 10f,
            BOOK_TAIL_GAP = 4f;

    private boolean book;

    private void buildBook(SwPanel body) {
        book = true;
        body.gap(0f);
        search = new SwTextField(Names.t("remap.pick.search"), 128, v -> refresh()).clearable(true);
        focusOnOpen(search);
        grid = new Grid();
        BookPicker.SearchRow head = new BookPicker.SearchRow(search, null, null, null);
        body.add(new pers.roinflam.structworkshop.client.ui.screen.widget.Box() {
            private float top, gridH;

            {
                add(head);
                add(grid);
            }

            private float gridHeight(float w) {
                float rows = bookRows(grid.items.size()) * BOOK_CELL_H + 2f;
                float cap = BookPicker.maxBodyH(BlockPickerModal.this.screen(), BOOK_DESIGN_MAX) - fixedH();
                return (float) Math.floor(Math.max(0f, Math.min(Math.max(BOOK_LIST_MIN, rows), cap)));
            }

            private float fixedH() {
                return BOOK_LINE + BookPicker.HEAD_H + BookPicker.HEAD_GAP + BOOK_TAIL_GAP + BOOK_LINE;
            }

            @Override
            public float preferredHeight(float width) {
                return fixedH() + gridHeight(width);
            }

            @Override
            protected void layout() {
                float x = (float) Math.floor(fx());
                float y = (float) Math.floor(fy());
                head.bounds(x, y + BOOK_LINE, fw(), BookPicker.HEAD_H);
                top = y + BOOK_LINE + BookPicker.HEAD_H + BookPicker.HEAD_GAP;
                gridH = gridHeight(fw());
                grid.bounds(x, top, (float) Math.floor(fw() + BookPicker.EXTRA), gridH);
            }

            @Override
            protected void drawFront(GuiGraphics g, float mx, float my, float pt) {
                float x = (float) Math.floor(fx());
                float y = (float) Math.floor(fy());
                float pw = (float) Math.floor(fw() + BookPicker.EXTRA);
                try (UiBatch b = UiBatch.begin(g)) {
                    Component cnt = Names.t("remap.count", sourceCount);
                    float cw = (float) Math.ceil(UiText.width(cnt, TextRole.BODY));
                    float ix = x + BookPaper.LABEL_W;
                    b.textEllipsized(Names.t("remap.pick.source"), x, y + 1f, BookPaper.LABEL_W, TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                    float idRoom = Math.max(0f, x + pw - cw - 6f - ix);
                    float idW = Math.min(idRoom, (float) Math.ceil(UiText.width(sourceId, TextRole.BODY)));
                    b.textEllipsized(sourceId, ix, y + 1f, idRoom, TextRole.BODY, Ui.text(Tone.PRIMARY));
                    b.text(cnt, ix + idW + 6f, y + 1f, TextRole.BODY, Ui.text(Tone.SECONDARY));
                    float ly = top + gridH + BOOK_TAIL_GAP + 1f;
                    b.textEllipsized(Names.t("remap.pick.chosen"), x, ly, BookPaper.LABEL_W, TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                    Component v = chosen == null ? Names.t("remap.pick.none")
                            : Component.empty().append(chosen.name()).append(" · " + chosen.id());
                    b.textEllipsized(v, ix, ly, Math.max(0f, x + pw - ix), TextRole.BODY,
                            Ui.text(chosen == null ? Tone.HINT : Tone.PRIMARY));
                }
            }
        });
        chosen = find(initial);
        refresh();
        grid.reveal(chosen);
    }

    private static int bookRows(int n) {
        return (n + 1) / 2;
    }

    /** 一格（原型 .bk2）：内边距 4，图标再下移 1、右边空 4，名字和 ID 隔 2。 */
    private void paintBookCell(GuiGraphics g, UiBatch b, Entry e, float x, float y, float w, boolean sel,
                               boolean hov) {
        Ui.paint(b, Part.LIST_ROW, PartState.of(hov, false, hov ? 1f : 0f, 0f, false, false, sel), x, y, w,
                BOOK_CELL_H);
        paintBlock(g, b, e, x + 4f, y + 5f, 16f);
        float tx = x + 24f;
        float room = Math.max(0f, w - 28f);
        b.textEllipsized(e.name(), tx, y + 4f, room, TextRole.BODY, Ui.text(Tone.PRIMARY));
        b.textEllipsized(Component.literal(e.id().toString()), tx, y + 14f, room, TextRole.BODY,
                Ui.text(Tone.SECONDARY));
    }

    private void paintSource(GuiGraphics g, float x, float y, float w, float h) {
        try (UiBatch b = UiBatch.begin(g)) {
            float ty = UiText.centerY(y, h, TextRole.BODY);
            Component label = Names.t("remap.pick.source");
            float lw = UiText.width(label, TextRole.BODY);
            b.text(label, x, ty, TextRole.BODY, Ui.text(Tone.HINT));
            float ix = x + lw + RemapView.GAP;
            float is = 12f;
            paintMissing(b, ix, y + (h - is) / 2f, is);
            Component cnt = Names.t("remap.count", sourceCount);
            float cw = UiText.width(cnt, TextRole.BODY);
            b.text(cnt, x + w - cw, ty, TextRole.BODY, Ui.text(Tone.HINT));
            float nx = ix + is + RemapView.GAP;
            b.textEllipsized(sourceId, nx, ty, Math.max(0f, x + w - cw - RemapView.GAP - nx), TextRole.BODY,
                    Ui.text(Tone.PRIMARY));
        }
    }

    private void paintChosen(GuiGraphics g, float x, float y, float w, float h) {
        try (UiBatch b = UiBatch.begin(g)) {
            float ty = UiText.centerY(y, h, TextRole.BODY);
            Component label = Names.t("remap.pick.chosen");
            float lw = UiText.width(label, TextRole.BODY);
            b.text(label, x, ty, TextRole.BODY, Ui.text(Tone.HINT));
            float nx = x + lw + RemapView.GAP;
            Component v = chosen == null ? Names.t("remap.pick.none")
                    : Component.empty().append(chosen.name()).append(" · " + chosen.id());
            b.textEllipsized(v, nx, ty, Math.max(0f, x + w - nx), TextRole.BODY,
                    Ui.text(chosen == null ? Tone.HINT : Tone.PRIMARY));
        }
    }

    private void refresh() {
        String q = search == null ? "" : search.value();
        List<Entry> out = new ArrayList<>();
        for (Entry e : blocks()) {
            if (RemapView.matches(q, e.id().toString(), e.nameText())) {
                out.add(e);
            }
        }
        grid.setItems(out);
    }

    @Override
    protected List<SwButton> buildButtons() {
        ok = new SwButton(Names.t("remap.pick.ok"), SwButton.Style.PRIMARY, this::confirm);
        ok.enabled(chosen != null);
        return List.of(new SwButton(Names.t("remap.cancel"), SwButton.Style.SECONDARY, this::close), ok);
    }

    private void confirm() {
        if (chosen == null) {
            return;
        }
        ResourceLocation id = chosen.id();
        close();
        onPick.accept(id);
    }

    @Override
    protected boolean onEnter() {
        if (chosen != null) {
            confirm();
            return true;
        }
        return false;
    }

    private void choose(Entry e) {
        chosen = e;
        if (ok != null) {
            ok.enabled(true);
        }
    }

    /** 方块格：自己滚，只画落在可视范围里的格子（全部方块上千个）。 */
    private final class Grid extends SwWidget {
        private List<Entry> items = List.of();
        private final ScrollState st = new ScrollState();
        private boolean barPress;
        private int pressIndex = -1;

        Grid() {
            super(Component.empty());
        }

        void setItems(List<Entry> list) {
            items = list;
            st.scrollTo(0f, false);
        }

        void reveal(@Nullable Entry e) {
            int i = e == null ? -1 : items.indexOf(e);
            if (i < 0) {
                return;
            }
            // 第一帧之前还没有宽度，按弹窗正文的大概宽算
            float w = fw() > 0f ? fw() - 6f : 400f;
            Box c = cellOf(i, w);
            st.setMax(heightOf(items.size(), w) - Math.max(rowStep(), fh()));
            st.scrollTo(c.y(), false);
        }

        private Box cellOf(int i, float gw) {
            if (!book) {
                return RemapView.cell(i, gw);
            }
            float cw = (float) Math.floor(gw / 2f);
            return new Box((i % 2) * cw, (i / 2) * BOOK_CELL_H, cw, BOOK_CELL_H);
        }

        private float heightOf(int n, float gw) {
            return book ? bookRows(n) * BOOK_CELL_H : RemapView.gridHeight(n, gw);
        }

        private float rowStep() {
            return book ? BOOK_CELL_H : RemapView.CELL_H + RemapView.CELL_GAP;
        }

        private int cellIndexAt(float x, float y, float gw, int n) {
            if (!book) {
                return RemapView.cellAt(x, y, gw, n);
            }
            float cw = (float) Math.floor(gw / 2f);
            if (x < 0f || y < 0f || x >= 2f * cw) {
                return -1;
            }
            int i = (int) (y / BOOK_CELL_H) * 2 + (int) (x / cw);
            return i < n ? i : -1;
        }

        private float contentH() {
            return heightOf(items.size(), fw() - 6f);
        }

        @Override
        public float preferredHeight(float width) {
            float content = Math.max(RemapView.CELL_H, RemapView.gridHeight(items.size(), width - 6f));
            float cap = 5 * RemapView.CELL_H + 4 * RemapView.CELL_GAP;
            SwScreen s = screen();
            if (s != null) {
                // 屏高减去弹窗上下留白 16、标题栏 28、底栏 34、正文上下内边距 16、另外三行和三处间距
                float avail = s.uiH() - 16f - 28f - 34f - 16f - 2 * RemapView.HEAD_H - 18f - 3 * 8f;
                cap = Math.min(cap, Math.max(RemapView.CELL_H, avail));
            }
            return (float) Math.floor(Math.min(content, cap));
        }

        private int indexAt(double mx, double my) {
            if (!contains(mx, my)) {
                return -1;
            }
            return cellIndexAt((float) (mx - fx()), (float) (my - fy() + st.pos()), fw() - 6f, items.size());
        }

        @Override
        public boolean focusable() {
            return false;
        }

        @Override
        public boolean capturesDrag() {
            return true;
        }

        @Override
        protected Cursor hoverCursor(float mx, float my) {
            return indexAt(mx, my) >= 0 ? Cursor.HAND : null;
        }

        @Override
        protected boolean onMouseDown(double mx, double my, int button) {
            if (button != 0) {
                return false;
            }
            if (st.scrollable() && st.onBar(mx, my, fx(), fy(), fw(), fh())) {
                barPress = true;
                st.pressBar(my, fy() + 2f, fh() - 4f, contentH());
                return true;
            }
            pressIndex = indexAt(mx, my);
            return pressIndex >= 0;
        }

        @Override
        protected boolean onDragged(double mx, double my, double dx, double dy) {
            if (barPress) {
                st.dragBar(my, fy() + 2f, fh() - 4f, contentH());
                return true;
            }
            return pressIndex >= 0;
        }

        @Override
        protected boolean onMouseUp(double mx, double my, int button) {
            if (barPress) {
                barPress = false;
                st.releaseBar();
                return true;
            }
            int i = pressIndex;
            pressIndex = -1;
            if (i >= 0 && i == indexAt(mx, my) && i < items.size()) {
                choose(items.get(i));
                return true;
            }
            return i >= 0;
        }

        @Override
        protected boolean onScroll(double mx, double my, double delta) {
            if (!st.scrollable()) {
                return false;
            }
            st.wheel((float) (-delta * ScrollState.wheelStep(rowStep())));
            return true;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            // 右边留 6 给滚动条，和弹窗正文的滚动条留位一样
            float gw = fw() - 6f;
            st.setMax(heightOf(items.size(), gw) - fh());
            st.update();
            int hover = interactive() ? indexAt(mx, my) : -1;
            UiCanvas cv = UiCanvas.current();
            cv.pushScissor(g, fx(), fy(), fw(), fh());
            try (UiBatch b = UiBatch.begin(g)) {
                if (items.isEmpty()) {
                    Component t = Names.t("remap.pick.no_match");
                    b.text(t, fx() + (gw - UiText.width(t, TextRole.BODY)) / 2f,
                            UiText.centerY(fy(), RemapView.CELL_H, TextRole.BODY), TextRole.BODY, Ui.text(Tone.HINT));
                }
                int cols = book ? 2 : RemapView.columns(gw);
                int first = Math.max(0, (int) (st.pos() / rowStep()) * cols);
                for (int i = first; i < items.size(); i++) {
                    Box c = cellOf(i, gw);
                    float x = fx() + c.x();
                    float y = fy() + c.y() - st.pos();
                    if (y > fy() + fh()) {
                        break;
                    }
                    Entry e = items.get(i);
                    boolean sel = e == chosen;
                    boolean hov = i == hover;
                    if (book) {
                        paintBookCell(g, b, e, x, y, c.w(), sel, hov);
                        continue;
                    }
                    PartState ps = new PartState(hov, false, false, false, sel, false, false, false, false, false,
                            0f, 0f);
                    Ui.paint(b, Part.CHECKBOX, Variant.SECONDARY, ps, x, y, c.w(), c.h());
                    paintBlock(g, b, e, x + (float) Math.floor((c.w() - 16f) / 2f), y + RemapView.PAD, 16f);
                    float lh = UiText.lineHeight(TextRole.CAPTION);
                    float tw = Math.min(c.w() - 4f, UiText.width(e.name(), TextRole.CAPTION));
                    b.textEllipsized(e.name(), x + (float) Math.floor((c.w() - tw) / 2f), y + c.h() - lh - 3f,
                            c.w() - 4f, TextRole.CAPTION, Ui.text(sel ? Tone.LINK_HOVER : Tone.SECONDARY));
                    SwScreen s = screen();
                    if (hov && s != null) {
                        s.offerTooltip(e, new SwTooltip(e.name(), Component.literal(e.id().toString()), null));
                    }
                }
            } finally {
                cv.popScissor(g);
            }
            if (st.scrollable()) {
                try (UiBatch b = UiBatch.begin(g)) {
                    st.drawBar(b, fx(), fy() + 2f, fw(), fh() - 4f, contentH(),
                            contains(mx, my) && st.onBar(mx, my, fx(), fy(), fw(), fh()));
                }
            }
        }
    }
}
