package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

// 取值类方法（palette / metrics / motion / text / textScale / libraryLayout / dialogLayout）必须是纯算术，不碰客户端类；
// 画法类方法（paint / paintFocus）只在渲染线程、开着的 UiBatch 里调。
public interface UiSkin {
    UiThemeId id();

    default int footerText() {
        return pers.roinflam.structworkshop.client.ui.kit.UiTheme.TEXT_TERTIARY;
    }

    default int footerRule() {
        return pers.roinflam.structworkshop.client.ui.kit.UiTheme.DIVIDER;
    }

    // 控件只传颜色时靠它决定带不带阴影：进度主题按颜色分底，窗口框上的 #404040 不带，凹槽和暗条上的浅色字带
    default boolean shadowColorOnly(int argb) {
        return false;
    }

    default boolean sectionBars() {
        return false;
    }

    default boolean linedTextArea() {
        return false;
    }

    default boolean circledSegments() {
        return false;
    }

    default boolean inlineParamRows() {
        return false;
    }

    default boolean inkChips() {
        return false;
    }

    default float fixedScrollbar() {
        return 0f;
    }

    default float stepCell() {
        return 0f;
    }

    default float stepGap() {
        return 0f;
    }

    default void paintStep(UiBatch b, int i, PartState st, float x, float y, float size) {
    }

    Palette palette();

    Metrics metrics();

    Motion motion();

    LayoutStrategy libraryLayout();

    DialogStrategy dialogLayout();

    TextStyle text(Tone tone, Surface on);

    // 必须是整数，字才不发虚
    int textScale(TextRole role, int s);

    void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h);

    void paintFocus(UiBatch b, Part part, float x, float y, float w, float h);

    Decor decor();

    default boolean buttonRows() {
        return false;
    }

    default boolean stateText() {
        return false;
    }

    default boolean centeredTitle() {
        return false;
    }

    default boolean plainControls() {
        return false;
    }

    default boolean shadowAllText() {
        return false;
    }

    default boolean icon(UiBatch b, pers.roinflam.structworkshop.client.ui.kit.UiIcon icon, float x, float y,
                         float size, int argb) {
        return false;
    }

    @javax.annotation.Nullable
    default TabColumn tabColumn() {
        return null;
    }

    default boolean linkButton(Variant v, float h) {
        return false;
    }

    // 返回的数组调用方不能改
    @javax.annotation.Nullable
    default int[] accentSet() {
        return null;
    }

    default int ink(int argb) {
        return argb;
    }

    default void libraryBackdrop(UiBatch b, float uiW, float uiH, LibraryLayout l, boolean natives) {
    }
}
