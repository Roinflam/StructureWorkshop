package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 主题画底的部件。字、图标和三角不算部件，由控件自己取色画；复选框的勾、开关的滑块算部件的一部分（跟着开合过渡量走）。
 *
 * <p>TAB_STRIP 是整排页签底下那条分隔线，TAB_INDICATOR 是选中页签下面会滑动的那条（传进来的是它此刻的矩形）；
 * 页签本身（TAB）各画各的，贴图主题靠它画签，工坊的签没有底。NOTICE 是带底色的提示框（信息、警告、危险、成功，
 * 用 Variant 区分）。
 *
 * <p>INPUT 是输入框的底，INPUT_EDGE 是它的边（描边、焦点光圈、出错红边），分开画是为了让数字框两端的 −/+ 底
 * （STEPPER_DEC / STEPPER_INC）夹在中间；贴图主题的边一般在 INPUT 的贴图里，INPUT_EDGE 可以什么都不画。
 * 输入框的 focused 指有输入焦点（鼠标点进来也算），不只是键盘焦点。CHIP 用 Variant 分三种：DEFAULT 普通词条、
 * SECONDARY「还有 N 个」、GHOST「添加」。ROW_ACTION 是参数行尾的小图标按钮（恢复默认）。
 *
 * <p>滑条：SLIDER_TRACK 是轨道；SLIDER_FILL 是已选段（DEFAULT 传整条轨道 + selectT 已选比例，SECONDARY 传区间那段）；
 * SLIDER_HANDLE 传把手圆的外接方框（DEFAULT 单值，pressT 是拖动光晕；SECONDARY 区间的一头）；VALUE_BUBBLE 是拖动时
 * 把手上方的数值小胶囊的底（字由控件画）。档位滑条的每一档是 STEP_NODE（颜色走 PartState.tint，selected = 当前档的
 * 把手）。LIST_ROW 是列表行的底（selected 选中、hovered 悬停）；CATEGORY_ROW 是分类栏和分类弹层里一项的底（同样用
 * selected / hovered），记号、名字和个数由界面画；SCROLL_THUMB 是滚动条滑块（hovered / pressed =
 * 悬停 / 拖动中；淡出由控件用整体不透明度做）。
 *
 * <p>整屏和弹层：SCREEN_BG 是界面整屏的底（DEFAULT 盖在世界上、半透明；SECONDARY 没有世界时的不透明底）。
 * WINDOW 是主窗口外壳，PANEL 是窗口里的普通面板。弹窗分四层画，让底栏、标题栏分隔线压在面板上、外边压在最上面：
 * DIALOG 面板（含阴影），DIALOG_FOOTER 底栏（传底栏那一条），DIALOG_HEADER 标题栏（传标题栏那一条），DIALOG_EDGE 外边；
 * 标题栏的装饰（工坊的木纹）不算部件。SCRIM 是弹窗后面压暗整屏的遮罩，selectT = 遮罩此刻的浓度（淡入淡出进度）。
 * POPUP 是弹出层（菜单、选择浮层），TOOLTIP 是悬停提示框，TOAST 是界面里的提示条，三者都传整个框。
 *
 * <p>BADGE 是字后面的中性小胶囊（详情头的「只读」），传整个胶囊；字和图标由调用方用 SECONDARY 语气画。
 * RADIO 是单选圆点（主题对话框每行前面那个），传圆点的外接方框，selected = 选中；行的卡片底照 CHECKBOX 的 SECONDARY。
 */
public enum Part {
    SCREEN_BG, WINDOW, PANEL, DIALOG, SCRIM,
    BUTTON, ICON_BUTTON, INPUT, DROPDOWN, POPUP, POPUP_ITEM,
    TAB, LIST_ROW, CATEGORY_ROW, CHECKBOX, TOGGLE, SEGMENT, SEGMENT_TRACK,
    SLIDER_TRACK, SLIDER_FILL, SLIDER_HANDLE, STEP_TRACK, STEP_NODE,
    CHIP, SCROLL_TRACK, SCROLL_THUMB, TOOLTIP, TOAST,
    SECTION_HEADER, SECTION_BODY, APPLY_BAR, DANGER_ZONE, PREVIEW_FRAME, SLOT,
    TAB_STRIP, TAB_INDICATOR, NOTICE,
    INPUT_EDGE, STEPPER_DEC, STEPPER_INC, ROW_ACTION,
    VALUE_BUBBLE,
    DIALOG_HEADER, DIALOG_FOOTER, DIALOG_EDGE,
    BADGE, RADIO
}
