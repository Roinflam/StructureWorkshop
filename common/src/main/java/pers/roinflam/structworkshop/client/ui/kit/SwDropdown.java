package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 下拉选择（设计 10.5）：外观同输入框但是 SURFACE_3 底，右侧 CHEVRON_DOWN（打开时转 180°）。
 * 弹层宽 = 字段宽（≥ 120）、最高 160、超出滚动、下面放不下翻到上方；选项行 16 高（图标、标签、可选说明），
 * 当前项铜色字 + 打勾；超过 10 项（或 searchable）时顶部带搜索框。↑↓ / Enter / Esc / 直接打字跳到首字匹配的项。
 * 点弹层外关闭，这次点击不再传下去（SwScreen 统一处理）。
 */
public class SwDropdown<T> extends SwWidget {
    public record Option<T>(T value, Component label, @Nullable Component description, @Nullable UiIcon icon) {
        public static <T> Option<T> of(T value, Component label) {
            return new Option<>(value, label, null, null);
        }
    }

    /** 展开层一项的高；工坊 18，和菜单的行一样高。 */
    private static float rowH() {
        return Ui.skin().id() == pers.roinflam.structworkshop.client.ui.theme.UiThemeId.WORKSHOP ? 18f : 16f;
    }

    private final Consumer<T> onChange;
    private List<Option<T>> options;
    @Nullable
    private T value;
    private boolean searchable;
    @Nullable
    private Component placeholder;
    /** 收起时当前项套进这个译名键（如「排序：%s」）；null 照原样写。 */
    @Nullable
    private String shownKey;
    @Nullable
    private Popup popup;
    /** 点开时改走调用方自己的弹层（图册的排序纸条底下要带升降序）；null 用自带的选项列表。 */
    @Nullable
    private Runnable opener;
    private final Anim chevron = new Anim(0f);
    /** 主题自己的下拉纸条（图册是当前项打勾的纸条），由界面层登记；返回 null 用自带的选项列表，可搜索的下拉不走它。 */
    @Nullable
    private static java.util.function.Function<SwDropdown<?>, SwPopover> themedPopup;

    public static void themedPopup(@Nullable java.util.function.Function<SwDropdown<?>, SwPopover> f) {
        themedPopup = f;
    }

    public SwDropdown(List<Option<T>> options, @Nullable T value, Consumer<T> onChange) {
        super(Component.empty());
        this.options = List.copyOf(options);
        this.value = value;
        this.onChange = onChange;
    }

    public void setOptions(List<Option<T>> options) {
        this.options = List.copyOf(options);
        if (popup != null) {
            popup.refilter();
        }
    }

    public List<Option<T>> options() {
        return options;
    }

    @Nullable
    public T value() {
        return value;
    }

    public void setValue(@Nullable T v, boolean notify) {
        this.value = v;
        if (notify && v != null) {
            onChange.accept(v);
        }
    }

    public SwDropdown<T> searchable(boolean v) {
        this.searchable = v;
        return this;
    }

    public SwDropdown<T> opener(@Nullable Runnable r) {
        this.opener = r;
        return this;
    }

    public SwDropdown<T> shownAs(@Nullable String translationKey) {
        this.shownKey = translationKey;
        return this;
    }

    public SwDropdown<T> placeholder(Component text) {
        this.placeholder = text;
        return this;
    }

    /** 弹层现在开着吗。 */
    public boolean isOpen() {
        return popup != null && popup.screen() != null;
    }

    @Nullable
    private Option<T> current() {
        for (Option<T> o : options) {
            if (Objects.equals(o.value(), value)) {
                return o;
            }
        }
        return null;
    }

    // ================================================================ 打开 / 关闭

    private void open() {
        SwScreen s = screen();
        if (s == null || options.isEmpty() && !searchable) {
            return;
        }
        if (opener != null) {
            opener.run();
            return;
        }
        SwPopover themed = themedPopup == null || searchable ? null : themedPopup.apply(this);
        if (themed != null) {
            s.showPopover(themed);
            return;
        }
        popup = new Popup();
        s.showPopover(popup);
        chevron.animateTo(1f, Ui.motion().base(), Easing.OUT_CUBIC);
    }

    private void choose(Option<T> o) {
        boolean changed = !Objects.equals(o.value(), value);
        value = o.value();
        SwScreen s = screen();
        if (popup != null) {
            popup.close();
        }
        if (s != null) {
            s.setSwFocus(this);
        }
        if (changed) {
            onChange.accept(o.value());
        }
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    /** 下拉在纸上画成可点文字的主题（图册）按自己的 dropdownH 排高；别的主题照旧取按钮高。 */
    @Override
    public float preferredHeight(float width) {
        float dh = Ui.metrics().dropdownH();
        return Ui.skin().linkButton(Variant.DEFAULT, dh) ? dh : super.preferredHeight(width);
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
        if (isOpen()) {
            popup.close();
        } else {
            open();
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE
                || key == GLFW.GLFW_KEY_DOWN) {
            if (!isOpen()) {
                open();
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP && !isOpen()) {
            open();
            return true;
        }
        return false;
    }

    @Override
    public float preferredWidth() {
        float w = 0f;
        for (Option<T> o : options) {
            w = Math.max(w, UiText.width(o.label(), TextRole.BODY) + (o.icon() != null ? UiTheme.ICON + UiTheme.S2 : 0f));
        }
        return w + 2f * UiTheme.S3 + UiTheme.ICON + UiTheme.S2;
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        if (popup != null && popup.screen() == null) {
            popup = null;
            chevron.animateTo(0f, Ui.motion().base(), Easing.OUT_CUBIC);
        }
        float hover = hoverAmount();
        float press = pressAmount();
        boolean open = isOpen();
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        if (Ui.skin().linkButton(Variant.DEFAULT, h)) {
            // 纸上的下拉（图册）：当前项写成可点文字 + 小三角
            Option<T> cur = current();
            Component label = cur != null ? cur.label() : placeholder != null ? placeholder : Component.empty();
            Tone tone = !active ? Tone.DISABLED : hover > 0.5f || press > 0.5f || open ? Tone.LINK_HOVER
                    : error() != null ? Tone.DANGER : Tone.LINK;
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.DROPDOWN, partState(hover, press).withOpen(open), x, y, w, h);
                if (showFocusRing()) {
                    drawFocus(b, Part.DROPDOWN, x, y, w, h);
                }
                SwButton.caretLink(b, label, x, y, w, h, Ui.text(tone));
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.DROPDOWN, partState(hover, press).withOpen(open).withError(error() != null), x, y, w, h);
            if (showFocusRing()) {
                drawFocus(b, Part.DROPDOWN, x, y, w, h);
            }
            Option<T> cur = current();
            // 进度主题照原版按钮：字和小三角离两边 7
            float pad = Ui.skin().sectionBars() ? 7f : UiTheme.S3;
            float tx = x + pad;
            float right = Ui.skin().sectionBars() ? x + w - 20f : x + w - pad - UiTheme.ICON - UiTheme.S2;
            if (cur != null && cur.icon() != null) {
                b.icon(cur.icon(), tx, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON, Ui.text(Tone.SECONDARY));
                tx += UiTheme.ICON + UiTheme.S2;
            }
            Component label = cur != null ? cur.label() : placeholder != null ? placeholder : Component.empty();
            if (cur != null && shownKey != null) {
                label = Component.translatable(shownKey, cur.label());
            }
            b.textEllipsized(label, tx, UiText.centerY(y, h, TextRole.BODY), right - tx, TextRole.BODY,
                    stateColor(Ui.text(cur != null ? Tone.PRIMARY : Tone.HINT)));
            if (Ui.skin().sectionBars()) {
                pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint.dropdownCaret(b, x, y, w, h, open);
                return;
            }
            // 箭头绕自己的中心转：登记时的 pose 会跟着图标一起回放
            float ix = x + w - pad - UiTheme.ICON;
            float iy = y + (h - UiTheme.ICON) / 2f;
            float c = UiTheme.ICON / 2f;
            g.pose().pushPose();
            g.pose().translate(ix + c, iy + c, 0f);
            g.pose().mulPose(Axis.ZP.rotationDegrees(180f * chevron.value()));
            b.icon(UiIcon.CHEVRON_DOWN, -c, -c, UiTheme.ICON, Ui.text(open ? Tone.LINK : Tone.HINT));
            g.pose().popPose();
        }
    }

    // ================================================================ 弹层

    /** 下拉的弹层：可选的搜索框 + 选项列表。 */
    private final class Popup extends SwPopover {
        private final List<Option<T>> shown = new ArrayList<>();
        @Nullable
        private SwTextField search;
        private OptionList list;
        private int highlight = -1;
        private boolean scrolledToCurrent;

        Popup() {
            super(SwDropdown.this, Math.max(120f, SwDropdown.this.fw()));
        }

        @Override
        protected float maxContentHeight() {
            return 160f;
        }

        @Override
        protected void buildBody(SwPanel body) {
            body.gap(UiTheme.S1);
            if (searchable || options.size() > 10) {
                search = body.add(new SwTextField(Component.translatable("structworkshop.ui.search"), 64,
                        q -> refilter()));
                search.leadingIcon(UiIcon.SEARCH).clearable(true);
            }
            list = body.add(new OptionList());
            refilter();
            for (int i = 0; i < shown.size(); i++) {
                if (Objects.equals(shown.get(i).value(), value)) {
                    highlight = i;
                }
            }
        }

        @Override
        protected void onOpened() {
            SwScreen s = screen();
            if (s != null && search != null) {
                s.setSwFocus(search);
            }
        }

        void refilter() {
            shown.clear();
            String q = search == null ? "" : search.value().trim().toLowerCase(Locale.ROOT);
            for (Option<T> o : options) {
                if (q.isEmpty() || o.label().getString().toLowerCase(Locale.ROOT).contains(q)
                        || (o.description() != null
                        && o.description().getString().toLowerCase(Locale.ROOT).contains(q))) {
                    shown.add(o);
                }
            }
            highlight = shown.isEmpty() ? -1 : Math.min(Math.max(0, highlight), shown.size() - 1);
        }

        private void ensureHighlightVisible() {
            if (highlight >= 0) {
                // 滚动视图要的是内容坐标（0 = 面板顶边），列表和面板一起随滚动平移，差值不变
                float rowTop = list.fy() - body().fy() + highlight * rowH();
                scrollView().ensureVisible(rowTop, rowTop + rowH(), true);
            }
        }

        @Override
        protected boolean onKey(int key, int scan, int mods) {
            switch (key) {
                case GLFW.GLFW_KEY_DOWN:
                    if (!shown.isEmpty()) {
                        highlight = Math.min(shown.size() - 1, highlight + 1);
                        ensureHighlightVisible();
                    }
                    return true;
                case GLFW.GLFW_KEY_UP:
                    if (!shown.isEmpty()) {
                        highlight = Math.max(0, highlight - 1);
                        ensureHighlightVisible();
                    }
                    return true;
                case GLFW.GLFW_KEY_ENTER:
                case GLFW.GLFW_KEY_KP_ENTER:
                    if (highlight >= 0 && highlight < shown.size()) {
                        choose(shown.get(highlight));
                    }
                    return true;
                case GLFW.GLFW_KEY_ESCAPE: {
                    SwScreen s = screen();
                    close();
                    if (s != null) {
                        s.setSwFocus(SwDropdown.this);
                    }
                    return true;
                }
                default:
                    return false;
            }
        }

        @Override
        protected boolean onChar(char c, int mods) {
            if (search != null) {
                return false;
            }
            // 没有搜索框时按首字跳转：从当前高亮的下一项开始找
            String k = String.valueOf(c).toLowerCase(Locale.ROOT);
            for (int step = 1; step <= shown.size(); step++) {
                int i = (Math.max(0, highlight) + step) % shown.size();
                if (shown.get(i).label().getString().toLowerCase(Locale.ROOT).startsWith(k)) {
                    highlight = i;
                    ensureHighlightVisible();
                    return true;
                }
            }
            return true;
        }

        /** 选项列表：每行 16 高，只画落在弹层可视范围里的行。 */
        private final class OptionList extends SwWidget {
            private int hoverRow = -1;

            OptionList() {
                super(Component.empty());
            }

            @Override
            public float preferredHeight(float width) {
                return Math.max(1, shown.size()) * rowH();
            }

            @Override
            protected boolean clickable() {
                return true;
            }

            @Override
            public boolean focusable() {
                return false;
            }

            private int rowAt(double my) {
                int i = (int) Math.floor((my - fy()) / rowH());
                return i >= 0 && i < shown.size() ? i : -1;
            }

            @Override
            public void onClick(double mx, double my) {
                int i = rowAt(my);
                if (i >= 0) {
                    choose(shown.get(i));
                }
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                if (!scrolledToCurrent && highlight >= 0) {
                    scrolledToCurrent = true;
                    float rowTop = fy() - body().fy() + highlight * rowH();
                    scrollView().ensureVisible(rowTop, rowTop + rowH(), false);
                }
                int h = contains(mx, my) ? rowAt(my) : -1;
                if (h != hoverRow && h >= 0) {
                    highlight = h;
                }
                hoverRow = h;
                try (UiBatch b = UiBatch.begin(g)) {
                    if (shown.isEmpty()) {
                        b.text(Component.translatable("structworkshop.ui.no_match"), fx() + UiTheme.S3,
                                UiText.centerY(fy(), rowH(), TextRole.BODY), TextRole.BODY, Ui.text(Tone.HINT, Surface.POPUP));
                        return;
                    }
                    for (int i = 0; i < shown.size(); i++) {
                        float ry = fy() + i * rowH();
                        Option<T> o = shown.get(i);
                        boolean cur = Objects.equals(o.value(), value);
                        Ui.paint(b, Part.POPUP_ITEM, PartState.of(i == highlight, false, i == highlight ? 1f : 0f, 0f,
                                false, false, cur), fx(), ry, fw(), rowH());
                        float tx = fx() + UiTheme.S3;
                        if (o.icon() != null) {
                            b.icon(o.icon(), tx, ry + (rowH() - UiTheme.ICON) / 2f, UiTheme.ICON,
                                    Ui.text(cur ? Tone.SELECTED : Tone.SECONDARY, Surface.POPUP));
                            tx += UiTheme.ICON + UiTheme.S2;
                        }
                        float right = fx() + fw() - UiTheme.S3 - (cur ? UiTheme.ICON + UiTheme.S2 : 0f);
                        float used = b.textEllipsized(o.label(), tx, UiText.centerY(ry, rowH(), TextRole.BODY),
                                right - tx, TextRole.BODY, Ui.text(cur ? Tone.SELECTED : Tone.PRIMARY, Surface.POPUP));
                        if (o.description() != null && right - tx - used > 24f) {
                            float dx = tx + used + UiTheme.S3;
                            b.textEllipsized(o.description(), dx, UiText.centerY(ry, rowH(), TextRole.CAPTION),
                                    right - dx, TextRole.CAPTION, Ui.text(Tone.HINT, Surface.POPUP));
                        }
                        if (cur) {
                            b.icon(UiIcon.CHECK, fx() + fw() - UiTheme.S3 - UiTheme.ICON,
                                    ry + (rowH() - UiTheme.ICON) / 2f, UiTheme.ICON, Ui.text(Tone.LINK, Surface.POPUP));
                        }
                    }
                }
            }
        }
    }
}
