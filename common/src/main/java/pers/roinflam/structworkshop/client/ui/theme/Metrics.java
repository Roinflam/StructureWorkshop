package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 一套主题的尺寸（界面像素）。间距阶梯 S1~S8、图标格、z 分层不在这里，四套共用 UiTheme 的。
 *
 * @param buttonLargeH    大号按钮高；只有工坊有大号，别的主题填普通高
 * @param tabW            竖签的宽；横签给 0，表示按字宽
 * @param dialogRowH      弹窗列表一行的高（工坊各弹窗略有不同，这里是选表、选结构集用的那档）
 * @param popupItemH      弹层一项的高（工坊的菜单项；下拉展开层的项更矮，见控件）
 * @param scrollStep      滚轮一格的距离；smoothScroll 的主题按行高另算（LayoutMath.wheelStep），这里是下限
 * @param paramLabelW     参数行名字列宽；0 = 按行宽比例（工坊 FieldRow 的做法：并排时 40%）
 * @param fieldLabelW     简易页标签列宽；0 同上
 * @param toastW          提示条宽；0 = 按内容
 * @param radius          圆角；只有工坊非 0（各部件具体用哪一档仍在画法里定）
 * @param pressSink       按钮按下时字和图标往下沉几个物理像素；只有工坊是 1，贴图主题的按下态由贴图表现
 * @param dialogHeaderH   弹窗标题栏高
 * @param dialogFooterH   弹窗底栏高（按钮一排放得下时；竖排时按按钮数另算）
 */
public record Metrics(
        int buttonH, int buttonSmallH, int buttonLargeH, int buttonPadX, int buttonMinW,
        int iconButton,
        int inputH, int dropdownH, int numberMinW,
        int tabH, int tabW, int tabGap,
        int listRowH, int listRowCompactH, int listThumb,
        int categoryRowH, int groupHeaderH,
        int dialogRowH, int dialogRowTallH,
        int popupItemH, int popupPad,
        int scrollbarW, int scrollbarHitW, int scrollStep,
        int panelPad, int dialogPadX, int dialogPadY,
        int gapInGroup, int gapControls, int gapSections,
        int paramLabelW, int paramTailW, int paramRowMinH,
        int fieldLabelW,
        int applyBarH,
        int toastW, int toastMinH, int toastMs,
        int tooltipMaxW, int tooltipPad,
        int radius,
        int pressSink,
        int dialogHeaderH, int dialogFooterH) {
}
