package pers.roinflam.structworkshop.client.ui.kit;

/**
 * 整体不透明度栈：禁用控件 ×0.4、模态框淡入淡出、提示条进出都靠它，
 * UiBatch 的形状、登记的字和图标、UiText、UiDraw.icon 画之前都乘上当前值。只在渲染线程用。
 */
final class Opacity {
    private static final float[] STACK = new float[64];
    private static int depth;
    private static float current = 1f;

    private Opacity() {
    }

    static void push(float alpha) {
        if (depth < STACK.length) {
            STACK[depth] = current;
        }
        depth++;
        current *= Math.max(0f, Math.min(1f, alpha));
    }

    static void pop() {
        if (depth <= 0) {
            return;
        }
        depth--;
        current = depth < STACK.length ? STACK[depth] : current;
        if (depth == 0) {
            current = 1f;
        }
    }

    static float get() {
        return current;
    }

    static int apply(int argb) {
        return current >= 0.999f ? argb : UiTheme.withAlpha(argb, current);
    }

    /** 一帧开始时清掉上一帧没配对的 push（画到一半抛异常时会留下）。 */
    static void reset() {
        depth = 0;
        current = 1f;
    }
}
