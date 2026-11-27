package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Metrics;
import pers.roinflam.structworkshop.client.ui.theme.Motion;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 滚动手感（设计 10.5）：滚轮平滑逼近（τ = 70 ms）、拖动、松手惯性 exp(−t/325ms)、过界 ×0.5（≤ 32）、松手 220 ms 回弹，
 * 以及滚动条（宽 3、悬停 5，停 900 ms 后淡出，可拖、点轨道翻页）。SwScrollView、SwList、下拉弹层共用；
 * 结构库的分类栏在界面层自己画行，也用它，所以是公开的。
 * 位置单位是界面像素，0 = 顶，max = 底。
 *
 * <p>主题的 {@link Motion#smoothScroll()} 为 false 时（原版风的主题）不逼近、不惯性、不回弹、拖动不过界，位置取整，
 * 滚轮一格取 {@link Metrics#scrollStep()}；主题不动画或开了「减少动效」时同样直接到位，但位置不取整。
 * 滑块的画法交给主题（{@link Part#SCROLL_THUMB}），淡出用整体不透明度。
 */
public final class ScrollState {
    private static final float BAR_ZONE = 8f;

    private float target;
    private float pos;
    private float max;
    /** 惯性速度，界面像素 / 毫秒，正数往下滚。 */
    private float velocity;
    private boolean dragging;
    private float dragStartY;
    private float dragStartPos;
    private float lastY;
    private long lastMoveNs;
    private float dragVelocity;
    private boolean bouncing;
    private float bounceFrom;
    private long bounceStartNs;
    private long lastNs = System.nanoTime();
    private long lastActivityNs;
    private boolean barDragging;
    private float barGrab;
    private final Smooth barWidth = new Smooth(60f, 3f);

    public float pos() {
        return pos;
    }

    public float target() {
        return target;
    }

    public float max() {
        return max;
    }

    public boolean scrollable() {
        return max > 0.5f;
    }

    public boolean dragging() {
        return dragging || barDragging;
    }

    public void setMax(float m) {
        this.max = Math.max(0f, m);
        if (!dragging && !bouncing) {
            target = clamp(target);
            if (velocity == 0f && (pos > max || pos < 0f)) {
                pos = settle(pos);
            }
        }
    }

    private float clamp(float v) {
        return Math.max(0f, Math.min(max, v));
    }

    /** 主题要不要平滑滚动（逼近、惯性、回弹、过界拖动）。 */
    private static boolean smooth() {
        return Ui.motion().smoothScroll();
    }

    /**
     * 直接到位时的落点：不平滑滚动的主题取整到界面像素。上限按 floor(max) 算：视口高常带 .5（奇数窗口高、倍数 2），
     * 先取整再夹回小数的 max 会让滚到底时停在半像素上。
     */
    private float settle(float v) {
        if (smooth()) {
            return clamp(v);
        }
        return Math.min(Math.round(clamp(v)), (float) Math.floor(max));
    }

    /** 滚轮一格滚多少：平滑滚动的主题按行高算（{@link LayoutMath#wheelStep}），否则取主题给的固定步长。 */
    public static float wheelStep(float rowHeight) {
        return smooth() ? LayoutMath.wheelStep(rowHeight) : Ui.metrics().scrollStep();
    }

    private void touch() {
        lastActivityNs = System.nanoTime();
    }

    public void wheel(float delta) {
        velocity = 0f;
        bouncing = false;
        target = clamp(target + delta);
        touch();
    }

    public void scrollTo(float y, boolean animate) {
        velocity = 0f;
        bouncing = false;
        target = clamp(y);
        if (!animate || LayoutMath.instantMotion() || !smooth()) {
            pos = settle(target);
        }
        touch();
    }

    /** 按下时停住惯性（不改位置）。 */
    public void stop() {
        if (velocity != 0f || bouncing) {
            velocity = 0f;
            bouncing = false;
            pos = settle(pos);
            target = pos;
        }
    }

    public void beginDrag(float y) {
        dragging = true;
        velocity = 0f;
        bouncing = false;
        dragStartY = y;
        dragStartPos = pos;
        lastY = y;
        lastMoveNs = System.nanoTime();
        dragVelocity = 0f;
        touch();
    }

    public void drag(float y) {
        if (!dragging) {
            return;
        }
        float raw = dragStartPos - (y - dragStartY);
        if (!smooth()) {
            pos = settle(raw);
        } else if (raw < 0f) {
            pos = -LayoutMath.rubberBand(-raw);
        } else if (raw > max) {
            pos = max + LayoutMath.rubberBand(raw - max);
        } else {
            pos = raw;
        }
        target = clamp(raw);
        long now = System.nanoTime();
        float dt = Math.max(1f, (now - lastMoveNs) / 1_000_000f);
        float v = -(y - lastY) / dt;
        dragVelocity = dragVelocity * 0.3f + v * 0.7f;
        lastY = y;
        lastMoveNs = now;
        touch();
    }

    public void endDrag() {
        if (!dragging) {
            return;
        }
        dragging = false;
        long idle = (System.nanoTime() - lastMoveNs) / 1_000_000L;
        if (pos < 0f || pos > max) {
            startBounce();
        } else if (!LayoutMath.instantMotion() && smooth() && idle < 80 && Math.abs(dragVelocity) > 0.05f) {
            velocity = Math.max(-8f, Math.min(8f, dragVelocity));
            target = pos;
        } else {
            target = pos;
        }
        touch();
    }

    private void startBounce() {
        bouncing = true;
        bounceFrom = pos;
        bounceStartNs = System.nanoTime();
        target = clamp(pos);
        if (LayoutMath.instantMotion() || !smooth()) {
            bouncing = false;
            pos = settle(target);
        }
    }

    /** 每帧调一次，推进逼近、惯性、回弹。 */
    public void update() {
        long now = System.nanoTime();
        float dt = Math.min(100f, (now - lastNs) / 1_000_000f);
        lastNs = now;
        if (dragging) {
            return;
        }
        if (LayoutMath.instantMotion() || !smooth()) {
            velocity = 0f;
            bouncing = false;
            pos = settle(target);
            return;
        }
        if (bouncing) {
            float t = (now - bounceStartNs) / 220_000_000f;
            if (t >= 1f) {
                bouncing = false;
                pos = target;
            } else {
                pos = bounceFrom + (target - bounceFrom) * Easing.OUT_CUBIC.apply(t);
            }
            return;
        }
        if (velocity != 0f) {
            pos += velocity * dt;
            velocity *= LayoutMath.inertiaDecay(dt);
            if (pos < 0f || pos > max) {
                pos = clamp(pos);
                velocity = 0f;
            }
            if (Math.abs(velocity) < 0.01f) {
                velocity = 0f;
            }
            target = pos;
            touch();
            return;
        }
        pos += (target - pos) * LayoutMath.smoothFactor(dt, 70f);
        if (Math.abs(target - pos) < 0.05f) {
            pos = target;
        } else {
            touch();
        }
    }

    // ---------------------------------------------------------------- 滚动条

    /** (mx, my) 在不在滚动条的可点区域（视口右侧 8 界面像素）。 */
    public boolean onBar(double mx, double my, float x, float y, float w, float h) {
        return scrollable() && mx >= x + w - BAR_ZONE && mx < x + w && my >= y && my < y + h;
    }

    /** 按在滚动条上：按在滑块上开始拖滑块，按在轨道上翻一页。 */
    public void pressBar(double my, float y, float h, float contentH) {
        float thumb = LayoutMath.thumbSize(h, contentH);
        float ty = y + (h - thumb) * (max > 0f ? pos / max : 0f);
        if (my >= ty && my < ty + thumb) {
            barDragging = true;
            barGrab = (float) my - ty;
        } else {
            wheel(my < ty ? -h * 0.9f : h * 0.9f);
        }
        touch();
    }

    public void dragBar(double my, float y, float h, float contentH) {
        if (!barDragging) {
            return;
        }
        float thumb = LayoutMath.thumbSize(h, contentH);
        float room = Math.max(1f, h - thumb);
        float t = ((float) my - barGrab - y) / room;
        scrollTo(t * max, false);
    }

    public boolean releaseBar() {
        boolean was = barDragging;
        barDragging = false;
        return was;
    }

    /** 为真时细滚动条不随闲置淡出（默认 false，照常淡出）。 */
    public boolean alwaysVisible;

    /** 画滚动条：hover 为真时加宽到 5；没内容可滚时不画。 */
    public void drawBar(UiBatch b, float x, float y, float w, float h, float contentH, boolean hover) {
        if (!scrollable()) {
            return;
        }
        float fixed = Ui.skin().fixedScrollbar();
        if (fixed > 0f) {
            float tx = x + w - fixed;
            float thumb = LayoutMath.thumbSize(h, contentH);
            float shown = Math.max(0f, Math.min(max, pos));
            float ty = y + (float) Math.floor((h - thumb) * (max > 0f ? shown / max : 0f));
            PartState ts = PartState.of(hover, barDragging, hover ? 1f : 0f, barDragging ? 1f : 0f, false, false, false);
            Ui.paint(b, Part.SCROLL_TRACK, PartState.NORMAL, tx, y, fixed, h);
            Ui.paint(b, Part.SCROLL_THUMB, ts, tx, ty, fixed, thumb);
            return;
        }
        long idle = (System.nanoTime() - lastActivityNs) / 1_000_000L;
        float alpha;
        if (hover || barDragging || dragging) {
            alpha = 1f;
            touch();
        } else if (idle < 900 || alwaysVisible) {
            alpha = 1f;
        } else {
            alpha = Math.max(0f, 1f - (idle - 900) / 200f);
        }
        if (LayoutMath.instantMotion() && alpha < 1f && !alwaysVisible) {
            alpha = 0f;
        }
        if (alpha <= 0f) {
            return;
        }
        float bw = barWidth.update(hover || barDragging ? 5f : 3f);
        float thumb = LayoutMath.thumbSize(h, contentH);
        float shown = Math.max(-32f, Math.min(max + 32f, pos));
        float ty = y + (h - thumb) * (max > 0f ? Math.max(0f, Math.min(1f, shown / max)) : 0f);
        float bx = x + w - bw - 1f;
        PartState ts = PartState.of(hover, barDragging, hover ? 1f : 0f, barDragging ? 1f : 0f, false, false, false);
        Opacity.push(alpha);
        try {
            Ui.paint(b, Part.SCROLL_THUMB, ts, bx, ty, bw, thumb);
        } finally {
            Opacity.pop();
        }
    }
}
