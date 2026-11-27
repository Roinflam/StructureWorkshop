package pers.roinflam.structworkshop.client.preview;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 预览用的绕中心旋转相机（设计 10.6「相机与交互」）。只用 joml，不碰任何客户端类，GameTest 里也能直接测。
 *
 * <p>包围球半径 R = 0.5·|size|；透视竖直视角 30°，基准距离 d0 = R / sin(15°) · 1.05，滚轮在 [0.25, 3] 倍之间缩放；
 * near = max(0.05, d − 1.5R)、far = d + 1.5R；正交半高 1.05R（同样乘缩放）。默认视角 yaw 225°、pitch 28°。
 * 视图矩阵 = 平移(−pan, −d) · 绕 X 转 pitch · 绕 Y 转 yaw · 平移(−中心)，模型空间就是模板局部坐标。
 */
public final class PreviewCamera {
    public static final float FOV_DEG = 30f;
    public static final float DEFAULT_YAW = 225f;
    public static final float DEFAULT_PITCH = 28f;
    public static final float MIN_ZOOM = 0.25f, MAX_ZOOM = 3f;
    /** 左键拖动每个界面像素转多少度。 */
    public static final float DEG_PER_PX = 0.6f;
    /** 滚轮一格把距离乘这个数。 */
    public static final float WHEEL_STEP = 0.88f;
    /** 自动旋转速度（度 / 秒）、开始前的静止时间、渐入时长（毫秒）。 */
    public static final float AUTO_DEG_PER_SEC = 6f;
    public static final long AUTO_IDLE_MS = 2500, AUTO_FADE_MS = 600;
    /** 重置视角的过渡时长。 */
    public static final long TRANSITION_MS = 300;

    private float sx = 1, sy = 1, sz = 1;
    private float radius = 0.866f;

    private float yaw = DEFAULT_YAW, pitch = DEFAULT_PITCH, zoom = 1f, panX, panY;
    private boolean ortho;
    private boolean fitWidth;

    // 过渡动画：从 from* 到当前目标值（yaw/pitch/zoom/pan），t 走 0..1
    private float fromYaw, fromPitch, fromZoom, fromPanX, fromPanY;
    private long transitionStart = -1;

    private long lastInteraction;
    private long autoStart = -1;

    /** 换了结构：按新尺寸重算包围球，并回到默认视角（不播过渡）。 */
    public void setSize(float sizeX, float sizeY, float sizeZ) {
        this.sx = Math.max(1, sizeX);
        this.sy = Math.max(1, sizeY);
        this.sz = Math.max(1, sizeZ);
        this.radius = 0.5f * (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        snapDefault();
    }

    public float radius() {
        return radius;
    }

    public float sizeX() {
        return sx;
    }

    public float sizeY() {
        return sy;
    }

    public float sizeZ() {
        return sz;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public float zoom() {
        return zoom;
    }

    public boolean ortho() {
        return ortho;
    }

    public void setOrtho(boolean ortho) {
        this.ortho = ortho;
    }

    /** 视角的一份拷贝：换主题、改窗口大小重建界面时带到新建的预览上。 */
    public record View(float yaw, float pitch, float zoom, float panX, float panY) {
    }

    /** 现在的目标视角（过渡动画的终点）。 */
    public View view() {
        return new View(yaw, pitch, zoom, panX, panY);
    }

    /** 直接换成 v（不播过渡）。 */
    public void restore(View v) {
        yaw = v.yaw();
        pitch = v.pitch();
        zoom = clamp(v.zoom(), MIN_ZOOM, MAX_ZOOM);
        panX = v.panX();
        panY = v.panY();
        transitionStart = -1;
    }

    public void snapDefault() {
        yaw = DEFAULT_YAW;
        pitch = DEFAULT_PITCH;
        zoom = 1f;
        panX = 0;
        panY = 0;
        transitionStart = -1;
    }

    /** 双击 / 工具条「重置视角」：带 300 ms 过渡回到默认视角。 */
    public void resetAnimated(long now) {
        fromYaw = yaw;
        fromPitch = pitch;
        fromZoom = zoom;
        fromPanX = panX;
        fromPanY = panY;
        // yaw 走最短的那一侧
        float target = DEFAULT_YAW;
        float d = wrap(target - fromYaw);
        fromYaw = target - d;
        yaw = target;
        pitch = DEFAULT_PITCH;
        zoom = 1f;
        panX = 0;
        panY = 0;
        transitionStart = now;
        touch(now);
    }

    /**
     * 「在预览里定位」：保持现在的朝向和缩放，平移到让模型坐标 (x, y, z) 落在画面中心，带 300 ms 过渡。
     * 传的是格子中心（方块坐标 + 0.5）。平移量照常限制在 ±R 以内，包围盒里的点都够得着。
     */
    public void lookAt(float x, float y, float z, long now) {
        Vector3f r = new Matrix4f()
                .rotateX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(yaw))
                .transformPosition(new Vector3f(x - sx / 2f, y - sy / 2f, z - sz / 2f));
        fromYaw = yaw;
        fromPitch = pitch;
        fromZoom = zoom;
        fromPanX = panX;
        fromPanY = panY;
        panX = clamp(r.x, -radius, radius);
        panY = clamp(r.y, -radius, radius);
        transitionStart = now;
        touch(now);
    }

    /** 过渡结束后画面中心对着的模型坐标（在包围盒中心那个深度上）。 */
    public Vector3f target() {
        Vector3f p = new Matrix4f()
                .rotateX((float) Math.toRadians(pitch))
                .rotateY((float) Math.toRadians(yaw))
                .invert()
                .transformPosition(new Vector3f(panX, panY, 0));
        return p.add(sx / 2f, sy / 2f, sz / 2f);
    }

    /** 拖动旋转：dx / dy 是界面像素。 */
    public void rotate(float dx, float dy, long now) {
        endTransition();
        yaw = wrap360(yaw + dx * DEG_PER_PX);
        pitch = clamp(pitch + dy * DEG_PER_PX, -89f, 89f);
        touch(now);
    }

    /** 拖动平移：dx / dy 是界面像素，viewH 是控件高（界面像素），换算成模型空间的距离，限制在 ±R。 */
    public void pan(float dx, float dy, float viewH, long now) {
        endTransition();
        float unitsPerPx = 2f * visibleHalfHeight() / Math.max(1f, viewH);
        panX = clamp(panX - dx * unitsPerPx, -radius, radius);
        panY = clamp(panY + dy * unitsPerPx, -radius, radius);
        touch(now);
    }

    /** 滚轮：向上（正数）拉近。 */
    public void scroll(double notches, long now) {
        endTransition();
        zoom = clamp((float) (zoom * Math.pow(WHEEL_STEP, notches)), MIN_ZOOM, MAX_ZOOM);
        touch(now);
    }

    /** 记一次用户操作：自动旋转从这一刻起重新计时。 */
    public void touch(long now) {
        lastInteraction = now;
        autoStart = -1;
    }

    /**
     * 每帧调用：推进过渡动画和自动旋转。allowAuto 为假（不可见、失焦、配置关了或 reduceMotion）时停转。
     *
     * @param dtMs 距上一帧的毫秒数
     */
    public void tick(long now, long dtMs, boolean allowAuto) {
        if (!allowAuto || transitionStart >= 0 || now - lastInteraction < AUTO_IDLE_MS) {
            autoStart = -1;
            return;
        }
        if (autoStart < 0) {
            autoStart = now;
        }
        float fade = Math.min(1f, (now - autoStart) / (float) AUTO_FADE_MS);
        // 渐入用 smoothstep，避免一下子动起来
        fade = fade * fade * (3f - 2f * fade);
        yaw = wrap360(yaw + AUTO_DEG_PER_SEC * fade * Math.min(dtMs, 100) / 1000f);
    }

    /** 这一帧实际用的 yaw / pitch / zoom / pan（过渡动画期间是插值）。 */
    private float[] current(long now) {
        if (transitionStart < 0) {
            return new float[] {yaw, pitch, zoom, panX, panY};
        }
        float t = (now - transitionStart) / (float) TRANSITION_MS;
        if (t >= 1f) {
            transitionStart = -1;
            return new float[] {yaw, pitch, zoom, panX, panY};
        }
        float e = 1f - (1f - t) * (1f - t) * (1f - t);
        return new float[] {lerp(fromYaw, yaw, e), lerp(fromPitch, pitch, e), lerp(fromZoom, zoom, e),
                lerp(fromPanX, panX, e), lerp(fromPanY, panY, e)};
    }

    private void endTransition() {
        transitionStart = -1;
    }

    /** 基准距离（缩放 1 倍时相机到中心的距离）。 */
    public float baseDistance() {
        return radius / (float) Math.sin(Math.toRadians(FOV_DEG / 2f)) * 1.05f;
    }

    public float distance() {
        return baseDistance() * zoom;
    }

    /** 中心处看得见的半高（模型空间）：正交就是 1.05R·zoom，透视按距离和视角算。 */
    public float visibleHalfHeight() {
        if (ortho) {
            return 1.05f * radius * zoom;
        }
        return distance() * (float) Math.tan(Math.toRadians(FOV_DEG / 2f));
    }

    public Matrix4f view(long now) {
        float[] c = current(now);
        float d = baseDistance() * c[2];
        return new Matrix4f()
                .translate(-c[3], -c[4], -d)
                .rotateX((float) Math.toRadians(c[1]))
                .rotateY((float) Math.toRadians(c[0]))
                .translate(-sx / 2f, -sy / 2f, -sz / 2f);
    }

    public void fitWidth(boolean v) {
        this.fitWidth = v;
    }

    public Matrix4f projection(float aspect, long now) {
        float[] c = current(now);
        float d = baseDistance() * c[2];
        // 按宽装时视口比 1 窄就放大竖直视野，让水平视野等于原来的竖直视野
        float stretch = fitWidth && aspect < 1f ? 1f / aspect : 1f;
        if (ortho) {
            float hh = 1.05f * radius * c[2] * stretch;
            float hw = hh * aspect;
            return new Matrix4f().setOrtho(-hw, hw, -hh, hh, d - 2f * radius, d + 2f * radius);
        }
        float near = Math.max(0.05f, d - 1.5f * radius);
        float far = d + 1.5f * radius;
        float fov = 2f * (float) Math.atan(Math.tan(Math.toRadians(FOV_DEG / 2f)) * stretch);
        return new Matrix4f().setPerspective(fov, aspect, near, far);
    }

    /** 相机在模型空间的位置。 */
    public static Vector3f eye(Matrix4f view) {
        return new Matrix4f(view).invert().transformPosition(new Vector3f());
    }

    /** 视线方向（模型空间，单位向量，从相机指向场景）。 */
    public static Vector3f forward(Matrix4f view) {
        Matrix4f inv = new Matrix4f(view).invert();
        return inv.transformDirection(new Vector3f(0, 0, -1)).normalize();
    }

    static float wrap(float deg) {
        float d = deg % 360f;
        if (d > 180f) {
            d -= 360f;
        } else if (d < -180f) {
            d += 360f;
        }
        return d;
    }

    static float wrap360(float deg) {
        float d = deg % 360f;
        return d < 0 ? d + 360f : d;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
