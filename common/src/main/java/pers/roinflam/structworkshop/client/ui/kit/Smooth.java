package pers.roinflam.structworkshop.client.ui.kit;

/**
 * 指数平滑：每次 {@link #update} 按距上次调用的时间差，向目标靠 {@code 1 - exp(-dt/tau)}，和帧率无关。
 * 悬停 / 按下的颜色渐变、滚动逼近都用它。
 */
public final class Smooth {
    private final float tauMs;
    private float value;
    private long lastNs;

    public Smooth(float tauMs, float initial) {
        this.tauMs = tauMs;
        this.value = initial;
        this.lastNs = System.nanoTime();
    }

    public float update(float target) {
        long now = System.nanoTime();
        float dtMs = (now - lastNs) / 1_000_000f;
        lastNs = now;
        if (LayoutMath.instantMotion()) {
            value = target;
            return value;
        }
        return step(target, dtMs);
    }

    /**
     * 按给定的时间差走一步（GameTest 用；不看「减少动效」，也不更新内部时钟）。
     * 单次最多按 250 ms 算：窗口很久没画再回来时，不至于一步跳到位。
     */
    public float step(float target, float dtMs) {
        float dt = Math.max(0f, Math.min(dtMs, 250f));
        value += (target - value) * LayoutMath.smoothFactor(dt, tauMs);
        // 差得很小时直接到位，免得浮点尾巴让「是否还在动」一直为真
        if (Math.abs(target - value) < 1e-4f) {
            value = target;
        }
        return value;
    }

    /** 直接设成某个值（不过渡）。 */
    public void set(float v) {
        this.value = v;
        this.lastNs = System.nanoTime();
    }

    public float value() {
        return value;
    }
}
