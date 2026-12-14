package pers.roinflam.structworkshop.client.ui.screen.widget;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwPopover;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

public class MenuPopover extends SwPopover {
    public record Item(Component label, @Nullable UiIcon icon, boolean enabled, @Nullable Component reason,
                       boolean danger, boolean separatorBefore, Runnable action, @Nullable Component note) {
        public static Item of(Component label, @Nullable UiIcon icon, Runnable action) {
            return new Item(label, icon, true, null, false, false, action, null);
        }

        public Item disabled(boolean disabled, @Nullable Component reason) {
            return new Item(label, icon, !disabled, disabled ? reason : null, danger, separatorBefore, action, note);
        }

        public Item asDanger() {
            return new Item(label, icon, enabled, reason, true, true, action, note);
        }

        public Item separated() {
            return new Item(label, icon, enabled, reason, danger, true, action, note);
        }

        public Item note(@Nullable Component note) {
            return new Item(label, icon, enabled, reason, danger, separatorBefore, action, note);
        }
    }

    private final List<Item> items;
    private boolean ticks;

    public MenuPopover(SwWidget anchor, float width, List<Item> items) {
        super(anchor, width);
        this.items = new ArrayList<>(items);
    }

    @Nullable
    public static SwPopover forDropdown(SwDropdown<?> dd) {
        return book() ? dropdownMenu(dd) : null;
    }

    private static <T> MenuPopover dropdownMenu(SwDropdown<T> dd) {
        List<Item> items = new ArrayList<>();
        for (SwDropdown.Option<T> o : dd.options()) {
            items.add(Item.of(o.label(), java.util.Objects.equals(o.value(), dd.value()) ? UiIcon.CHECK : null,
                    () -> dd.setValue(o.value(), true)));
        }
        return new MenuPopover(dd, 200f, items).ticks();
    }

    public MenuPopover ticks() {
        this.ticks = true;
        return this;
    }

    private static final float BOOK_TICK_W = 13f;
    private static final float BOOK_NOTE_GAP = 6f;

    @Override
    protected void buildBody(SwPanel body) {
        body.gap(0f);
        if (book()) {
            body.add(Paint.fixed(BOOK_PAD_Y, (g, x, y, w, h, mx, my, hov) -> { }));
        }
        if (classic()) {
            body.add(Paint.fixed(CLASSIC_PAD, (g, x, y, w, h, mx, my, hov) -> { }));
        }
        for (Item it : items) {
            body.add(new Row(it));
        }
        if (classic()) {
            body.add(Paint.fixed(CLASSIC_PAD, (g, x, y, w, h, mx, my, hov) -> { }));
        }
        if (book()) {
            body.add(Paint.fixed(BOOK_PAD_Y, (g, x, y, w, h, mx, my, hov) -> { }));
        }
    }

    private static final float BOOK_ITEM_H = 12f, BOOK_PAD_Y = 3f, BOOK_SEP = 5f;

    private static final float CLASSIC_ITEM_H = 12f, CLASSIC_PAD = 4f, CLASSIC_SEP = 3f;

    private static final float WS_ROW_H = 18f, WS_SEP = 6f, WS_ROW_H_MIN = 14f;

    private float wsRowH() {
        SwScreen s = anchor().screen();
        if (s == null) {
            return WS_ROW_H;
        }
        float seps = 0f;
        for (Item it : items) {
            if (it.separatorBefore()) {
                seps += WS_SEP;
            }
        }
        float gap = anchorGap();
        float below = s.uiH() - (anchor().fy() + anchor().fh() + gap) - 4f;
        float up = anchor().fy() - gap - 4f;
        float fit = (float) Math.floor((Math.max(below, up) - seps - padding() * 2f) / items.size());
        return Math.max(WS_ROW_H_MIN, Math.min(WS_ROW_H, fit));
    }

    private static boolean classic() {
        return Ui.skin().plainControls();
    }

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    @Override
    public float width() {
        if (advancement()) {
            float w = 0f;
            for (Item it : items) {
                w = Math.max(w, UiText.width(it.label(), TextRole.BODY));
            }
            return Math.max(132f, (float) Math.ceil(w) + 2f + 16f + 4f + 6f + 2f * 2f + 4f);
        }
        if (!book()) {
            return super.width();
        }
        float w = 0f;
        for (Item it : items) {
            float iw = UiText.width(it.label(), TextRole.BODY);
            if (it.note() != null) {
                iw += BOOK_NOTE_GAP + UiText.width(it.note(), TextRole.BODY);
            }
            w = Math.max(w, iw);
        }
        // 边 1 + 字左 3 + 勾位 13 + 字 + 字右 5 + 边 1；滚动区给滚动条留的位由行画进去，不另加宽
        return (float) Math.ceil(w) + 1f + 3f + BOOK_TICK_W + 5f + 1f;
    }

    @Override
    protected float padding() {
        return advancement() ? 2f : book() ? 0f : classic() ? 1f : super.padding();
    }

    @Override
    protected boolean alignRight() {
        // 只有从小方钮（更多、…）弹出的才右对齐；从行、列表弹出的照旧左对齐
        return advancement() && anchor().fw() <= 40f;
    }

    @Override
    protected float edgeLeft() {
        return book() ? 2f : super.edgeLeft();
    }

    @Override
    protected float edgeRight() {
        if (book() && rightLimit > 0f && anchor().screen() != null) {
            return Math.max(3f, anchor().screen().uiW() - rightLimit + 3f);
        }
        return book() ? 3f : super.edgeRight();
    }

    private float rightLimit = -1f;

    // 纸条右边不越过 right - 3，免得压到页签上
    public MenuPopover within(float right) {
        this.rightLimit = right;
        return this;
    }

    @Override
    protected float anchorGap() {
        // 图册的下拉纸条贴在字正下方：锚点是 12 高的一行，字 9 高再隔 1，正好是行底
        return advancement() ? 1f : book() && ticks ? 0f : super.anchorGap();
    }

    private static final float ADV_ROW_H = 18f, ADV_ROW_H_COMPACT = 16f;

    private float advRowH() {
        SwScreen s = anchor().screen();
        if (s == null) {
            return ADV_ROW_H;
        }
        float seps = 0f;
        for (Item it : items) {
            if (it.separatorBefore() && it != items.get(0)) {
                seps += 5f;
            }
        }
        float full = items.size() * ADV_ROW_H + seps + padding() * 2f;
        float gap = anchorGap();
        float below = s.uiH() - (anchor().fy() + anchor().fh() + gap) - 4f;
        float up = anchor().fy() - gap - 4f;
        return full > Math.max(below, up) ? ADV_ROW_H_COMPACT : ADV_ROW_H;
    }

    private static boolean advancement() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
    }

    private final class Row extends SwWidget {
        private final Item item;

        Row(Item item) {
            super(item.label());
            this.item = item;
            enabled(item.enabled());
            if (!item.enabled() && item.reason() != null) {
                tooltip(SwTooltip.of(item.reason()));
            }
        }

        @Override
        public float preferredHeight(float width) {
            if (advancement()) {
                return advRowH() + (sepAbove() ? 5f : 0f);
            }
            if (book()) {
                return BOOK_ITEM_H + (item.separatorBefore() && item != items.get(0) ? BOOK_SEP : 0f);
            }
            if (classic()) {
                return CLASSIC_ITEM_H + (item.separatorBefore() && item != items.get(0) ? CLASSIC_SEP : 0f);
            }
            return wsRowH() + (item.separatorBefore() ? WS_SEP : 0f);
        }

        @Override
        protected boolean clickable() {
            return true;
        }

        @Override
        public boolean interactive() {
            // 置灰的行也要能悬停出说明，所以不走 active=false 那套：只是点了没反应
            return true;
        }

        @Override
        protected Cursor hoverCursor(float mx, float my) {
            return item.enabled() ? Cursor.HAND : null;
        }

        @Override
        public void onClick(double mx, double my) {
            if (!item.enabled()) {
                return;
            }
            close();
            item.action().run();
        }

        private boolean sepAbove() {
            return item.separatorBefore() && item != items.get(0);
        }

        private void drawAdvancement(GuiGraphics g, float mx, float my) {
            float x = (float) Math.floor(fx());
            float w = (float) Math.floor(fw());
            float sy = (float) Math.floor(fy());
            float top = sy + (sepAbove() ? 5f : 0f);
            float rh = advRowH();
            float dy = rh < ADV_ROW_H ? -1f : 0f;
            boolean hov = contains(mx, my) && my >= top && item.enabled();
            try (UiBatch b = UiBatch.begin(g)) {
                if (sepAbove()) {
                    b.quad(x + 2f, sy + 2f, x + w - 2f, sy + 3f, 0xFF212121);
                    b.quad(x + 2f, sy + 3f, x + w - 2f, sy + 4f, 0xFF555555);
                }
                if (hov) {
                    pers.roinflam.structworkshop.client.ui.theme.Ui.paint(b, pers.roinflam.structworkshop.client.ui.theme.Part.POPUP_ITEM,
                            item.danger() ? pers.roinflam.structworkshop.client.ui.theme.Variant.DANGER : pers.roinflam.structworkshop.client.ui.theme.Variant.DEFAULT,
                            pers.roinflam.structworkshop.client.ui.theme.PartState.of(true, false, 1f, 0f, false, false, false), x, top, w, rh);
                }
                pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint.menuIcon(b, item.icon(), item.danger(), x + 2f, top + 1f + dy);
                float tx = x + 2f + 16f + 4f;
                pers.roinflam.structworkshop.client.ui.theme.Tone tone = !item.enabled() ? pers.roinflam.structworkshop.client.ui.theme.Tone.DISABLED
                        : item.danger() ? pers.roinflam.structworkshop.client.ui.theme.Tone.DANGER : pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY;
                b.text(UiText.ellipsize(item.label(), x + w - 6f - tx, TextRole.BODY), tx, top + 5f + dy, TextRole.BODY,
                        pers.roinflam.structworkshop.client.ui.theme.Ui.style(tone, pers.roinflam.structworkshop.client.ui.theme.Surface.BASE));
            }
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            if (advancement()) {
                drawAdvancement(g, mx, my);
                return;
            }
            if (book()) {
                drawBook(g, mx, my);
                return;
            }
            if (classic()) {
                drawClassic(g, mx, my);
                return;
            }
            float top = fy() + (item.separatorBefore() ? WS_SEP : 0f);
            float h = wsRowH();
            boolean hov = contains(mx, my) && my >= top && item.enabled();
            int disabled = Ui.text(Tone.DISABLED);
            int color = !item.enabled() ? disabled : item.danger() ? UiTheme.DANGER_TEXT
                    : UiTheme.TEXT_PRIMARY;
            boolean tick = item.icon() == UiIcon.CHECK;
            try (UiBatch b = UiBatch.begin(g)) {
                if (item.separatorBefore()) {
                    float ly = fy() + WS_SEP / 2f;
                    if (pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.on()) {
                        if (sepAbove()) {
                            pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.rule(b, fx() + 4f, ly, fw() - 8f);
                        }
                    } else {
                        b.quad(fx() + 4f, ly, fx() + fw() - 4f, ly + b.px(), UiTheme.DIVIDER);
                    }
                }
                if (hov) {
                    UiDraw.roundRect(b, fx(), top, fw(), h, UiTheme.R_SM,
                            item.danger() ? UiTheme.DANGER_SOFT : UiTheme.surface3());
                }
                float x = fx() + UiTheme.S3;
                int ic = item.danger() && item.enabled() ? UiTheme.DANGER_TEXT : item.enabled()
                        ? UiTheme.TEXT_SECONDARY : disabled;
                if (item.icon() != null && !tick) {
                    // 魔杖图标带一颗彩色星，菜单里换成单色的那张，和别的图标一样跟字色走
                    UiIcon icon = item.icon() == UiIcon.WAND ? UiIcon.WAND_MONO : item.icon();
                    b.icon(icon, x, top + (h - UiTheme.ICON) / 2f, UiTheme.ICON, ic);
                }
                x += UiTheme.ICON + UiTheme.S3;
                float right = fx() + fw() - UiTheme.S3;
                if (tick) {
                    b.icon(UiIcon.CHECK, right - UiTheme.ICON, top + (h - UiTheme.ICON) / 2f, UiTheme.ICON,
                            Ui.text(Tone.LINK));
                    right -= UiTheme.ICON + UiTheme.S2;
                }
                b.textEllipsized(item.label(), x, UiText.centerY(top, h, TextRole.BODY), right - x,
                        TextRole.BODY, color);
            }
        }
    
        private void drawClassic(GuiGraphics g, float mx, float my) {
            boolean sep = item.separatorBefore() && item != items.get(0);
            float top = fy() + (sep ? CLASSIC_SEP : 0f);
            boolean hov = contains(mx, my) && my >= top && item.enabled();
            Tone tone = !item.enabled() ? Tone.HINT : item.danger() ? Tone.DANGER : hov ? Tone.LINK_HOVER : Tone.PRIMARY;
            try (UiBatch b = UiBatch.begin(g)) {
                if (sep) {
                    b.quad(fx(), fy() + 1f, fx() + fw(), fy() + 2f, 0xFF404040);
                }
                float x = fx() + 3f;
                b.textEllipsized(item.label(), x, (float) Math.floor(UiText.centerY(top, CLASSIC_ITEM_H, TextRole.BODY)),
                        fx() + fw() - 3f - x, TextRole.BODY,
                        Ui.text(tone, pers.roinflam.structworkshop.client.ui.theme.Surface.POPUP));
            }
        }

        private void drawBook(GuiGraphics g, float mx, float my) {
            float x = fx() + 1f;
            // 行宽取整张纸条：滚动区给滚动条留的那条也算进来（纸条没有内边距）
            float w = Math.max(fw(), MenuPopover.this.width()) - 2f;
            boolean sep = item.separatorBefore() && item != items.get(0);
            float top = fy() + (sep ? BOOK_SEP : 0f);
            boolean hov = contains(mx, my) && my >= top && item.enabled();
            Tone tone = !item.enabled() ? Tone.DISABLED : pressed && hov ? Tone.SECONDARY
                    : item.danger() && !hov ? Tone.DANGER : Tone.PRIMARY;
            try (UiBatch b = UiBatch.begin(g)) {
                if (sep) {
                    float ly = (float) Math.floor(fy() + (BOOK_SEP - 1f) / 2f);
                    b.quad(x, ly, x + w, ly + 1f, Ui.palette().divider());
                }
                if (hov) {
                    Ui.paint(b, Part.POPUP_ITEM, PartState.of(true, false, 1f, 0f, false, false, false), x, top, w,
                            BOOK_ITEM_H);
                }
                float tx = x + 3f;
                if (item.icon() == UiIcon.CHECK) {
                    pers.roinflam.structworkshop.client.ui.theme.BookSkin.tick(b, tx, top + 1f);
                }
                tx += BOOK_TICK_W;
                float ty = (float) Math.floor(UiText.centerY(top, BOOK_ITEM_H, TextRole.BODY));
                b.textEllipsized(item.label(), tx, ty, x + w - 5f - tx, TextRole.BODY, Ui.text(tone));
                if (item.note() != null) {
                    float nx = tx + (float) Math.ceil(UiText.width(item.label(), TextRole.BODY)) + BOOK_NOTE_GAP;
                    b.textEllipsized(item.note(), nx, ty, Math.max(0f, x + w - 5f - nx), TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                }
            }
        }
    }
}
