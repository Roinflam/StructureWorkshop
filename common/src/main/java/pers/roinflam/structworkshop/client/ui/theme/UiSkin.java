package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

/**
 * 界面主题。骨架（控件、交互、区域划分）四套共用，主题只回答「什么色、多大、怎么画底、怎么排结构库」。
 *
 * <p>取值类方法（palette / metrics / motion / text / textScale / libraryLayout / dialogLayout）必须是纯算术，不碰客户端类；
 * 画法类方法（paint / paintFocus）只在渲染线程、开着的 UiBatch 里调。
 */
public interface UiSkin {
    UiThemeId id();

    /** 结构库底部状态字的颜色；进度的状态字写在窗口框上，取窗口框的字色。 */
    default int footerText() {
        return pers.roinflam.structworkshop.client.ui.kit.UiTheme.TEXT_TERTIARY;
    }

    /** 状态字上沿那道分隔线的颜色，0 不画。 */
    default int footerRule() {
        return pers.roinflam.structworkshop.client.ui.kit.UiTheme.DIVIDER;
    }

    /**
     * 控件只传颜色（没给字样）时这个颜色的字带不带阴影。进度主题按颜色分底：窗口框上的 #404040 不带，
     * 凹槽和暗条上的浅色字带。shadowAllText 为真时一律带，不看这里。
     */
    default boolean shadowColorOnly(int argb) {
        return false;
    }

    /**
     * 详情页的节画成「标题条 + 说明框」：节标题是 20 高的条（不是第一节时上面再空 6），白字，
     * 条和框由详情页按节画在内容下面。默认 false（小方块 + 灰字 + 虚线）。
     */
    default boolean sectionBars() {
        return false;
    }

    /** 多行输入画成纸上每 10 一条的淡横线（图册），字写在线上、不留内边距；默认是带框的输入框。 */
    default boolean linedTextArea() {
        return false;
    }

    /** 分段画成一排圈字（图册）：项挨着排、字左右各 4、没选的字和正文同色；默认是带槽的分段条。 */
    default boolean circledSegments() {
        return false;
    }

    /** 参数行排成一行：左边参数名列（metrics 的 paramLabelW，长的折行）、中间控件、右边尾列放「?」和恢复默认（图册）。 */
    default boolean inlineParamRows() {
        return false;
    }

    /** 词条画成纸上的签条（图册）：高 10、字左右各 3、能删的字后面一个「×」，「添加」是可点文字。 */
    default boolean inkChips() {
        return false;
    }

    /** 大于 0 时滚动条常显、这么宽（槽 + 滑块），内容让出宽 + 2；0 是细条、闲置淡出、内容让 6。 */
    default float fixedScrollbar() {
        return 0f;
    }

    /** 稀有度档位条画成一排方格时的格子边长（进度：26 的进度框）；0 照常画滑条。 */
    default float stepCell() {
        return 0f;
    }

    /** 方格之间的间隔。 */
    default float stepGap() {
        return 0f;
    }

    /** 画第 i 档的方格（stepCell 不为 0 时才调）；st 选中 = 当前档。 */
    default void paintStep(UiBatch b, int i, PartState st, float x, float y, float size) {
    }

    Palette palette();

    Metrics metrics();

    Motion motion();

    LayoutStrategy libraryLayout();

    /** 弹窗的外框、标题栏、底栏和按钮排怎么摆。 */
    DialogStrategy dialogLayout();

    /** 字色和阴影：同一种语气放在不同底上可以不同（图册纸上的字不带阴影、书下按钮上的带）。 */
    TextStyle text(Tone tone, Surface on);

    /** 某个字级下一个字体像素合几个物理像素（必须是整数，字才不发虚）；s 是界面倍数。 */
    int textScale(TextRole role, int s);

    /** 画一个部件的底和边（不含字）。x y w h 是界面像素；贴图主题要求整数。 */
    void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h);

    /** 键盘焦点的标记，画在部件之上。 */
    void paintFocus(UiBatch b, Part part, float x, float y, float w, float h);

    /** 装饰（木纹、品牌线、图纸网格、角括号）画不画。原版风三套全部返回 Decor.NONE。 */
    Decor decor();

    /** 页签、几选一画成一排等宽按钮（整数均分、余数给最后一个），每格一个 TAB / SEGMENT（经典菜单）。 */
    default boolean buttonRows() {
        return false;
    }

    /**
     * 按钮、页签、几选一上的字由主题按状态给色：悬停 / 焦点取 LINK_HOVER、选中 SELECTED、禁用 DISABLED、
     * 禁用但选中 SELECTED_DISABLED（都在 Surface.BUTTON 上取），带不带阴影照 {@link #text}；禁用不靠整体变淡。
     */
    default boolean stateText() {
        return false;
    }

    /** 结构库标题没有徽标，在整屏顶上居中（经典菜单 y = 8）；版式这时不给 TITLE 槽。 */
    default boolean centeredTitle() {
        return false;
    }

    /** 按钮、输入框、分类行只写字不带图标，排序下拉写成「排序：…」（经典菜单）。 */
    default boolean plainControls() {
        return false;
    }

    /** 所有字都带原版阴影，控件只传颜色时也加（经典菜单）。 */
    default boolean shadowAllText() {
        return false;
    }

    /** 主题自己画这个图标（像素小图）就画好返回 true；返回 false 照常画矢量图标。 */
    default boolean icon(UiBatch b, pers.roinflam.structworkshop.client.ui.kit.UiIcon icon, float x, float y,
                         float size, int argb) {
        return false;
    }

    /**
     * 版式给的页签区域比宽高、分类栏单开一列时，画成贴在窗口边上的一列标签（进度）；null 时照骨架画。
     * 只在渲染线程调。
     */
    @javax.annotation.Nullable
    default TabColumn tabColumn() {
        return null;
    }

    /**
     * 这个高的按钮画成「可点文字」（没有底，字用 LINK 语气、带下划线）还是普通按钮。图册纸上没有按钮，
     * 比书下按钮矮的都是可点文字；别的主题都画按钮。
     */
    default boolean linkButton(Variant v, float h) {
        return false;
    }
}
