package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 动效。animate 为 false 时悬停、按下、展开都直接切换（和 ui.reduceMotion 走同一条路）；
 * 工坊给 true，是否真的动还要再看 ui.reduceMotion。
 *
 * @param fast / base / slow / page 四档时长（毫秒），不动画的主题全 0
 * @param caretBlinkMs              输入框光标闪一次的半周期
 * @param smoothScroll              滚动带惯性和回弹；false 时滚动位置取整、滚轮一格取 Metrics.scrollStep
 * @param toast                     提示条怎么进出
 */
public record Motion(boolean animate, int fast, int base, int slow, int page, int caretBlinkMs,
                     boolean smoothScroll, ToastMotion toast) {
    public enum ToastMotion {
        /** 上滑淡入淡出（工坊现有）。 */
        FADE_SLIDE,
        /** 直接出现 / 消失。 */
        NONE,
        /** 从右边滑入（原版进度提示的样子）。 */
        SLIDE_RIGHT
    }
}
