package pers.roinflam.structworkshop.client.ui.kit;

/** 缓动曲线，输入输出都在 0..1（OUT_BACK 的输出会短暂超过 1）。纯数学，不碰客户端类。 */
public enum Easing {
    LINEAR, OUT_CUBIC, IN_CUBIC, IN_OUT_CUBIC, OUT_BACK;

    /** 开关滑块用的回弹幅度。 */
    private static final float BACK = 1.3f;

    public float apply(float t) {
        float x = t < 0f ? 0f : Math.min(t, 1f);
        switch (this) {
            case OUT_CUBIC: {
                float u = 1f - x;
                return 1f - u * u * u;
            }
            case IN_CUBIC:
                return x * x * x;
            case IN_OUT_CUBIC: {
                if (x < 0.5f) {
                    return 4f * x * x * x;
                }
                float u = -2f * x + 2f;
                return 1f - u * u * u / 2f;
            }
            case OUT_BACK: {
                float c3 = BACK + 1f;
                float u = x - 1f;
                return 1f + c3 * u * u * u + BACK * u * u;
            }
            default:
                return x;
        }
    }
}
