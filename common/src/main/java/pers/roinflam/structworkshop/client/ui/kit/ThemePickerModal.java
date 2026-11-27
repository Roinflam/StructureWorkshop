package pers.roinflam.structworkshop.client.ui.kit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

/**
 * 界面主题对话框（规格 6.2，工坊的样子）：普通弹窗外壳，四行单选卡（圆点 + 名字 + 一句说明），现在用着的那套行尾挂中性小标
 * 「使用中」，还没做好的几套整行变淡、行尾写「尚未完成」、点不了。「完成」才换（先关自己再换，免得开着的框自己换皮）；
 * 双击一行 = 选中并完成；Esc / 取消不换；选的就是现在这套只关窗口（开着对话框时配置被热改过的除外，见 {@link #done}）。
 *
 * <p>「使用中」标的是实际在画的那套（{@link Skins#current()}）：配置写的是还没做好的图册时退回工坊，「使用中」和圆点都在工坊上；
 * 这时直接点「完成」只关窗口，不把配置改成工坊（等图册做好了照样换过去）。
 */
public final class ThemePickerModal extends SwModal {
    private static final float ROW_H = 30f;
    private static final float ROW_GAP = 4f;
    private static final float RADIO = 10f;
    private static final float PAD_L = 8f;
    private static final float PAD_R = 6f;
    private static final float RADIO_GAP = 8f;
    private static final float LINE_GAP = 4f;

    private UiThemeId chosen;
    private final List<Row> rows = new ArrayList<>();

    private ThemePickerModal() {
        super(Component.translatable("structworkshop.ui.theme.title"), 300f);
        widthFor(UiThemeId.BOOK, 240f);
        widthFor(UiThemeId.CLASSIC, 270f);
        chosen = Skins.current().id();
    }

    public static void open(SwScreen screen) {
        screen.pushModal(new ThemePickerModal());
    }

    @Override
    protected void buildBody(SwPanel body) {
        // 427×240 下整框高度正好容下四行和一行提示，弹窗默认的 8 间距会把提示挤出可视区
        body.gap(UiTheme.S2);
        SwPanel list = new SwPanel().gap(book() || plainRows() ? 0f : ROW_GAP);
        for (UiThemeId id : UiThemeId.values()) {
            Row r = new Row(id);
            rows.add(r);
            list.add(r);
        }
        body.add(list);
        if (!book() && !advancement() && !plainRows()) {
            body.add(new SwLabel(Component.translatable("structworkshop.ui.theme.note")).role(TextRole.CAPTION)
                    .color(Tone.HINT));
        }
    }

    /** 图册的小册子：一行 26 高、行间不留空，「正在用」是行尾一行褪色墨字，没有底下那行说明（原型 5 的主题册子）。 */
    private static final float BOOK_ROW_H = 26f, BOOK_PAD = 4f, BOOK_LINE = 10f;

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /** 进度主题：四个进度，一行 26、行间 4，没有底下那行说明（原型 10 的 rTheme）。 */
    /** 经典菜单：照结构行的格式，36 高、内边距 2、图标 32、字从 38 起，两行 y = 9 / 20（原型 6 的界面主题窗口）。 */
    private static final float PLAIN_ROW_H = 36f, PLAIN_PAD = 2f, PLAIN_TEXT_X = 38f, PLAIN_LINE1 = 9f,
            PLAIN_LINE2 = 20f, PLAIN_SCROLL = 6f;
    private static final java.util.Map<String, ItemStack> ICONS = new java.util.HashMap<>();

    private static boolean plainRows() {
        return Ui.skin().plainControls() && !book() && !advancement();
    }

    private static ItemStack iconStack(String itemId) {
        return ICONS.computeIfAbsent(itemId, k -> {
            net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(k);
            return rl == null ? ItemStack.EMPTY
                    : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl));
        });
    }

    private static boolean advancement() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
    }

    /** 名称一列取四套里最宽的那个，说明从同一列起。 */
    private static float nameColumn() {
        float w = 0f;
        for (UiThemeId id : UiThemeId.values()) {
            w = Math.max(w, UiText.width(Component.translatable(id.nameKey()), TextRole.BODY));
        }
        return (float) Math.ceil(w);
    }

    @Override
    protected List<SwButton> buildButtons() {
        SwButton cancel = new SwButton(Component.translatable("structworkshop.ui.theme.cancel"),
                SwButton.Style.SECONDARY, this::close);
        SwButton done = new SwButton(Component.translatable("structworkshop.ui.theme.done"), SwButton.Style.PRIMARY,
                this::done);
        return plainRows() ? List.of(done, cancel) : List.of(cancel, done);
    }

    @Override
    protected boolean onEnter() {
        done();
        return true;
    }

    private void done() {
        UiThemeId pick = chosen;
        close();
        // 对话框开着时配置热改记下了待换的：玩家在对话框里点了完成，以这里选的为准（清掉待换、写配置），
        // 不然关窗后下一帧会换成配置文件里的那套
        if (pick != Skins.current().id() || Skins.pending() != null) {
            ThemeSwitcher.choose(pick);
        }
    }

    /** 一行单选卡。 */
    @Override
    protected boolean bareHeader() {
        return true;
    }

    @Override
    protected boolean bareWell() {
        return advancement();
    }

    /** 原型主题对话框的行一直给滚动条留位。 */
    @Override
    protected boolean fillsWidth() {
        return false;
    }

    private final class Row extends SwWidget {
        private final UiThemeId id;
        private final boolean ready;
        private long lastClickNs;

        Row(UiThemeId id) {
            super(Component.translatable(id.nameKey()));
            this.id = id;
            this.ready = Skins.implemented(id);
            enabled(ready);
            if (!ready) {
                tooltip(SwTooltip.of(Component.translatable("structworkshop.ui.theme.not_ready_tip")));
            }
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
        public void onClick(double mouseX, double mouseY) {
            if (!interactive()) {
                return;
            }
            long now = System.nanoTime();
            boolean dbl = chosen == id && now - lastClickNs < 300_000_000L;
            lastClickNs = now;
            chosen = id;
            if (dbl) {
                done();
            }
        }

        @Override
        public boolean keyPressed(int key, int scan, int mods) {
            // Space 选中这一行（Enter 交给弹窗当「完成」）
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE && interactive()) {
                chosen = id;
                return true;
            }
            return super.keyPressed(key, scan, mods);
        }

        @Override
        public float preferredHeight(float width) {
            if (plainRows()) {
                return PLAIN_ROW_H;
            }
            return book() || advancement() ? BOOK_ROW_H : ROW_H;
        }

        /** 选择世界那样的行：32 图标、名字和灰字说明两行，选中黑底白框，「正在用」灰字在名字行右端。 */
        private void drawPlain(GuiGraphics g, float x, float y, float w, float h, boolean sel) {
            try (UiBatch b = UiBatch.begin(g)) {
                PartState ps = partState(hoverAmount(), 0f).withSelected(sel);
                Ui.paint(b, Part.CHECKBOX, Variant.SECONDARY, ps, x, y, w, h);
                if (showFocusRing()) {
                    drawFocus(b, Part.CHECKBOX, x, y, w, h);
                }
                ItemStack icon = iconStack(id.iconItem());
                if (!icon.isEmpty()) {
                    // 物品图标是 16 格，放大一倍画成 32；矩阵在登记时取，所以放大只管这一个
                    g.pose().pushPose();
                    g.pose().translate(x + PLAIN_PAD, y + PLAIN_PAD, 0f);
                    g.pose().scale(2f, 2f, 1f);
                    b.item(icon, 0f, 0f);
                    g.pose().popPose();
                }
                float tx = x + PLAIN_TEXT_X;
                float right = x + w - PLAIN_PAD - 2f;
                Component tag = tag();
                float tagW = 0f;
                if (tag != null) {
                    tagW = (float) Math.ceil(UiText.width(tag, TextRole.BODY));
                    b.text(tag, right - tagW, y + PLAIN_LINE1, TextRole.BODY, Ui.text(Tone.HINT));
                    tagW += UiTheme.S3;
                }
                b.textEllipsized(getMessage(), tx, y + PLAIN_LINE1, right - tagW - tx, TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
                b.textEllipsized(Component.translatable(id.descKey()), tx, y + PLAIN_LINE2, right - tx,
                        TextRole.BODY, Ui.text(Tone.HINT));
            }
        }

        private Component tag() {
            if (!ready) {
                return Component.translatable("structworkshop.ui.theme.not_ready");
            }
            return id == Skins.current().id() ? Component.translatable("structworkshop.ui.theme.current") : null;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            boolean sel = chosen == id;
            float x = fx();
            float y = fy();
            float w = fw();
            float h = fh();
            if (plainRows()) {
                // 原型列表 270 宽，行右边给滚动条让出 6（原版选择世界的列表）
                drawPlain(g, x, y, w - PLAIN_SCROLL, h, sel);
                return;
            }
            if (advancement()) {
                try (UiBatch b = UiBatch.begin(g)) {
                    pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint.pickRow(b, x, y, w, sel,
                            ready && hoverAmount() > 0.5f, id == Skins.current().id(), id.iconItem(), getMessage(),
                            nameColumn(), Component.translatable(id.descKey()), tag());
                    if (showFocusRing()) {
                        drawFocus(b, Part.CHECKBOX, x, y + 3f, w, h - 6f);
                    }
                }
                return;
            }
            try (UiBatch b = UiBatch.begin(g)) {
                PartState ps = partState(hoverAmount(), 0f).withSelected(sel);
                Ui.paint(b, Part.CHECKBOX, Variant.SECONDARY, ps, x, y, w, h);
                if (showFocusRing()) {
                    drawFocus(b, Part.CHECKBOX, x, y, w, h);
                }
                float ry = b.snap(y + (h - RADIO) / 2f);
                Ui.paint(b, Part.RADIO, Variant.DEFAULT, ps, x + PAD_L, ry, RADIO, RADIO);

                boolean book = book();
                float tx = book ? x + BOOK_PAD : x + PAD_L + RADIO + RADIO_GAP;
                float right = book ? x + w - BOOK_PAD : x + w - PAD_R;
                Component tag = tag();
                float tagW = 0f;
                if (tag != null && book) {
                    tagW = (float) Math.ceil(UiText.width(tag, TextRole.BODY));
                    b.text(tag, right - tagW, b.snap(y + BOOK_PAD), TextRole.BODY, Ui.text(Tone.SECONDARY));
                    tagW += UiTheme.S3;
                } else if (tag != null) {
                    tagW = UiDecor.badgeWidth(tag);
                    float bh = UiDecor.badgeHeight();
                    float bx = right - tagW;
                    float by = b.snap(y + (h - bh) / 2f);
                    Ui.paint(b, Part.BADGE, PartState.NORMAL, bx, by, tagW, bh);
                    b.text(tag, bx + UiTheme.S2, UiText.centerY(by, bh, TextRole.CAPTION), TextRole.CAPTION,
                            Ui.text(Tone.SECONDARY));
                    tagW += UiTheme.S3;
                }
                float nameH = UiText.glyphHeight(TextRole.BODY);
                float descH = UiText.glyphHeight(TextRole.CAPTION);
                float top = b.snap(y + (h - nameH - LINE_GAP - descH) / 2f);
                float descY = top + nameH + LINE_GAP;
                if (book) {
                    // 图册两行字各占 10 高的一行（字在行里第 1～8 行），行盒上下各留 3
                    top = b.snap(y + BOOK_PAD);
                    descY = top + BOOK_LINE;
                }
                // 没做好的行只靠整行降透明度（主题的 disabledAlpha）表示禁用，字色照常，不再叠一层禁用字色
                Tone nameTone = sel && ready ? Tone.LINK_HOVER : Tone.PRIMARY;
                b.textEllipsized(getMessage(), tx, top, right - tagW - tx, TextRole.BODY, Ui.text(nameTone));
                b.textEllipsized(Component.translatable(id.descKey()), tx, descY, right - tagW - tx,
                        TextRole.CAPTION, Ui.text(book ? Tone.SECONDARY : Tone.HINT));
            }
        }
    }
}
