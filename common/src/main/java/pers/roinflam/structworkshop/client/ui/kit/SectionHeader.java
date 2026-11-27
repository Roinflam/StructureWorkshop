package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 分组标题（可折叠）：16 高；可折叠的最前面一个箭头（展开朝下、收起朝右），然后是两色小方块（琥珀 / 铜暗）、
 * 次级色标题，后面接一条图纸蓝的虚线拉到行尾。整行可点，Space / Enter 也能切换。
 */
public class SectionHeader extends SwWidget {
    private final boolean collapsible;
    private boolean bar;
    private final BooleanConsumer onToggle;
    private boolean expanded;
    @Nullable
    private Component trailing;

    public SectionHeader(Component title, boolean collapsible, boolean expanded, BooleanConsumer onToggle) {
        super(title);
        this.collapsible = collapsible;
        this.expanded = expanded;
        this.onToggle = onToggle;
    }

    public boolean expanded() {
        return expanded;
    }

    public void setExpanded(boolean v) {
        this.expanded = v;
    }

    /** 行尾的小字（例如这一组有几项），虚线停在它前面。 */
    public SectionHeader trailing(@Nullable Component text) {
        this.trailing = text;
        return this;
    }

    private boolean danger;

    /** 危险区的节：sectionBars 主题下标题条换成红条（条由详情页画，这里只记着）。 */
    public SectionHeader danger(boolean v) {
        this.danger = v;
        return this;
    }

    public boolean danger() {
        return danger;
    }

    /** 详情页的节标题：主题 sectionBars 时画成标题条（弹层里的分组标题不设，照旧）。 */
    public SectionHeader bar(boolean v) {
        this.bar = v;
        return this;
    }

    private static final float TRI = 5f, TRI_GAP = 4f;

    private boolean plainCentered() {
        return !barred() && Ui.skin().plainControls() && trailing == null;
    }

    public boolean barred() {
        return bar && Ui.skin().sectionBars();
    }

    /** 标题条的高；条上面隔开上一节的空（sectionBars 主题用）。 */
    public static final float BAR_H = 20f, BAR_GAP = 6f;

    @Override
    public float preferredHeight(float width) {
        if (barred()) {
            return firstInPanel() ? BAR_H : BAR_H + BAR_GAP;
        }
        // 经典菜单的段头字顶在 4，原型字下到下一块只空 7（再加块距 6），比别的主题矮 3
        return plainCentered() ? 13f : 16f;
    }

    private boolean firstInPanel() {
        if (!(parent() instanceof SwPanel p)) {
            return true;
        }
        for (SwWidget c : p.children()) {
            if (c.visible) {
                return c == this;
            }
        }
        return true;
    }

    @Override
    protected boolean clickable() {
        return collapsible;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (collapsible && active) {
            expanded = !expanded;
            onToggle.accept(expanded);
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        float x = fx();
        float y = fy();
        float h = fh();
        try (UiBatch b = UiBatch.begin(g)) {
            if (showFocusRing()) {
                drawFocus(b, Part.SECTION_HEADER, x, y, fw(), h);
            }
            if (barred()) {
                // 条由详情页画在底下，这里只写字：白字离条左 6（折叠的先画箭头），尾字灰色靠右 6
                float by = y + h - BAR_H;
                float cx = x;
                if (collapsible) {
                    b.icon(expanded ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT, cx,
                            (float) Math.floor(by + (BAR_H - UiTheme.ICON_SMALL) / 2f), UiTheme.ICON_SMALL,
                            Ui.text(Tone.PRIMARY));
                    cx += UiTheme.ICON_SMALL + UiTheme.S2;
                }
                float ty = by + (float) Math.floor((BAR_H - 8f) / 2f);
                float right = x + fw();
                if (trailing != null) {
                    float tw = UiText.width(trailing, TextRole.BODY);
                    b.text(trailing, (float) Math.floor(right - tw), ty, TextRole.BODY, Ui.text(Tone.SECONDARY));
                    right -= tw + 6f;
                }
                b.textEllipsized(getMessage(), cx, ty, Math.max(0f, right - cx), TextRole.BODY, Ui.text(Tone.PRIMARY));
                return;
            }
            if (plainCentered()) {
                // 经典菜单的段头：黄字在整行里居中，不画小方块和虚线
                // 能折叠的前面一个 5 宽的黄三角，三角和字一起居中
                Component t = getMessage();
                float lead = collapsible ? TRI + TRI_GAP : 0f;
                float tw = Math.min(UiText.width(t, TextRole.BODY), fw() - lead);
                float tx = (float) Math.floor(x + (fw() - lead - tw) / 2f);
                float ty = UiText.centerY(y, 16f, TextRole.BODY);
                int c = Ui.text(Tone.ACCENT);
                if (collapsible) {
                    float gy = (float) Math.floor(ty + (UiText.glyphHeight(TextRole.BODY) - TRI) / 2f);
                    for (int i = 0; i < 3; i++) {
                        if (expanded) {
                            b.quad(tx + i, gy + 1f + i, tx + TRI - i, gy + 2f + i, c);
                        } else {
                            b.quad(tx + 1f + i, gy + i, tx + 2f + i, gy + TRI - i, c);
                        }
                    }
                }
                b.textEllipsized(t, tx + lead, ty, fw() - lead, TextRole.BODY, c);
                return;
            }
            float cx = x;
            if (collapsible) {
                b.icon(expanded ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT, cx, y + (h - UiTheme.ICON_SMALL) / 2f,
                        UiTheme.ICON_SMALL, UiTheme.lerp(Ui.text(Tone.HINT), Ui.text(Tone.SECONDARY), hover));
                cx += UiTheme.ICON_SMALL + UiTheme.S2;
            }
            // 图册的分组只是褪色墨小标题 + 一条拉到头的实线，没有前面的小方块
            boolean book = Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
            if (!book) {
                float mark = 3f;
                UiDecor.sectionMark(b, cx, y + (h - mark) / 2f, mark);
                cx += mark + UiTheme.S2;
            }
            float titleW = b.textEllipsized(getMessage(), cx, UiText.centerY(y, h, TextRole.BODY),
                    x + fw() - cx - 12f, TextRole.BODY, UiTheme.lerp(Ui.text(Tone.SECONDARY), Ui.text(Tone.PRIMARY), hover));
            float ruleEnd = x + fw();
            if (trailing != null) {
                float tw = UiText.width(trailing, TextRole.CAPTION);
                ruleEnd -= tw + UiTheme.S3;
                b.text(trailing, x + fw() - tw, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                        Ui.text(Tone.HINT));
            }
            float ruleStart = cx + titleW + UiTheme.S3;
            if (book && ruleEnd - ruleStart > 4f) {
                float ly = (float) Math.floor(UiText.centerY(y, h, TextRole.BODY) + UiText.glyphHeight(TextRole.BODY) / 2f);
                b.quad(b.snap(ruleStart), ly, b.snap(ruleEnd), ly + 1f, Ui.palette().divider());
            } else if (ruleEnd - ruleStart > 4f) {
                UiDecor.dashedHLine(b, ruleStart, ruleEnd, y + h / 2f, 1.5f, 1.5f, UiDecor.SECTION_RULE);
            }
        }
    }
}
