package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * 弹窗（{@code SwModal}）的版式：外框多大、放在哪，标题栏、正文、底栏、关闭钮和按钮排各占哪一块。
 * 每个主题一套（工坊是居中浮框、按钮靠右在底栏里；图册的按钮排在小册子下面；经典菜单整屏换界面；进度在窗底）。
 * 实现必须是纯算术（GameTest 里直接调），界面像素。
 */
public interface DialogStrategy {
    Box compute(Input in);

    /**
     * 带两个提示的版式：context = 标题下要多一行上下文（选群系、选维度、选表、选结构集写「结构名 · 用途」），
     * centered = 正文很短的确认框、单行输入（整屏主题按原版「确认删除世界」把标题、正文、按钮一起竖直居中）。
     * 不理会这两项的主题照 {@link #compute(Input)} 排。
     */
    default Box compute(Input in, boolean context, boolean centered) {
        return compute(in);
    }

    /** bareHeader = 正文顶上没有搜索行之类的控件（界面主题、回收站），整屏主题的标题区可以矮一截；别的主题不理会。 */
    default Box compute(Input in, boolean context, boolean centered, boolean bareHeader) {
        return compute(in, context, centered);
    }

    /**
     * footRow = 弹窗要在底栏按钮排上方放一行（选群系的已选词条和汇总），整屏主题的底栏加高一行；别的主题不理会。
     * 这一行和标题区里的那排控件放在哪由 {@link #headerRow} / {@link #footerRow} 给。
     */
    default Box compute(Input in, boolean context, boolean centered, boolean bareHeader, boolean footRow) {
        return compute(in, context, centered, bareHeader);
    }

    /** 标题区里放一排控件（搜索行）的位置；这套主题把它留在正文里时是 {@link Rect#EMPTY}。 */
    default Rect headerRow(Box box) {
        return Rect.EMPTY;
    }

    /** 底栏按钮排上方那一行的位置；这套主题把它留在正文里时是 {@link Rect#EMPTY}。 */
    default Rect footerRow(Box box) {
        return Rect.EMPTY;
    }

    /** 被上层弹窗盖住时藏起按钮排（图册的按钮排在书外，叠开时会露在上层小册子旁边）。 */
    default boolean hideCoveredButtons() {
        return false;
    }

    /** 上层按钮排压到下面那层外框上时，按钮排后面垫的底色（ARGB）；0 不垫。 */
    default int stackedButtonBacking() {
        return 0;
    }

    /** 上下文那一行的位置（字从这块左上起、在这块里横向居中）；这套主题不画上下文时是 {@link Rect#EMPTY}。 */
    default Rect contextLine(Box box) {
        return Rect.EMPTY;
    }

    /**
     * @param uiW / uiH   界面大小
     * @param preferredW  弹窗自己想要的宽
     * @param buttonWs    底部按钮各自想要的宽，从左到右（最后一个是主操作）
     * @param bodyH       正文在给定内容宽下的高（正文宽要等按钮排定了框宽才知道，所以传函数）
     * @param s           界面倍数（外框的左上角对齐到物理像素）
     * @param leftCount   按钮排前几个靠左成一组（回收站的清空 / 彻底删除）；只有进度主题理会，默认 0
     */
    record Input(float uiW, float uiH, float preferredW, float[] buttonWs, DoubleUnaryOperator bodyH, int s,
                 int leftCount) {
        public Input(float uiW, float uiH, float preferredW, float[] buttonWs, DoubleUnaryOperator bodyH, int s) {
            this(uiW, uiH, preferredW, buttonWs, bodyH, s, 0);
        }
    }

    /**
     * 排好的结果。没有的块是 {@link Rect#EMPTY}。
     *
     * @param panel         外框（画 DIALOG、DIALOG_EDGE，缩放动画以它的中心为准）
     * @param header        标题栏的底（DIALOG_HEADER、标题栏装饰）
     * @param title         标题文字的可用区：文字在这块里竖直居中，放不下截短
     * @param titleCentered 标题在这块里横向居中（否则靠左）
     * @param body          正文滚动区（含滚动条的位置）
     * @param footer        底栏的底（DIALOG_FOOTER）；没有按钮时为空
     * @param close         标题栏上的关闭钮；这套主题不画关闭钮（靠取消按钮或整屏返回）时为空
     * @param buttons       各按钮的位置，顺序同 {@link Input#buttonWs}
     */
    record Box(Rect panel, Rect header, Rect title, boolean titleCentered, Rect body, Rect footer, Rect close,
               List<Rect> buttons) {
    }
}
