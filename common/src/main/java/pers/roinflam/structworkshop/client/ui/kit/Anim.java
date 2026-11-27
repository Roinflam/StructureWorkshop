package pers.roinflam.structworkshop.client.ui.kit;

/**
 * 单个数值的定时动画：{@link #animateTo} 从当前值出发，按时长和缓动走到目标。
 * 取时间用 System.nanoTime，不碰客户端类；「减少动效」打开、或当前主题不做动画时直接跳到目标。
 * 带 {@code At} 的几个方法把时间当参数传进来，GameTest 用它们验证曲线，不用真的等。
 */
public final class Anim {
    private float from;
    private float to;
    private long startNs;
    private long durationNs;
    private Easing easing = Easing.LINEAR;

    public Anim(float initial) {
        this.from = initial;
        this.to = initial;
    }

    public void animateTo(float target, int durationMs, Easing easing) {
        animateToAt(target, durationMs, easing, System.nanoTime(), LayoutMath.instantMotion());
    }

    /** 同 {@link #animateTo}，但时间点和「减少动效」由调用方给。目标没变时不重新起动画。 */
    public void animateToAt(float target, int durationMs, Easing easing, long nowNs, boolean reduceMotion) {
        if (target == to && (durationNs > 0L || from == to)) {
            return;
        }
        float now = valueAt(nowNs);
        if (durationMs <= 0 || reduceMotion) {
            snapTo(target);
            return;
        }
        this.from = now;
        this.to = target;
        this.startNs = nowNs;
        this.durationNs = durationMs * 1_000_000L;
        this.easing = easing;
    }

    public void snapTo(float v) {
        this.from = v;
        this.to = v;
        this.durationNs = 0L;
    }

    public float value() {
        return valueAt(System.nanoTime());
    }

    /** 某个时间点的值。 */
    public float valueAt(long nowNs) {
        if (durationNs <= 0L) {
            return to;
        }
        float t = (nowNs - startNs) / (float) durationNs;
        if (t >= 1f) {
            return to;
        }
        if (t <= 0f) {
            return from;
        }
        return from + (to - from) * easing.apply(t);
    }

    /** 动画的终点。 */
    public float target() {
        return to;
    }

    public boolean running() {
        return runningAt(System.nanoTime());
    }

    public boolean runningAt(long nowNs) {
        return durationNs > 0L && nowNs - startNs < durationNs;
    }
}
