package pers.roinflam.structworkshop.client.ui.kit;

import java.util.function.IntUnaryOperator;
import pers.roinflam.structworkshop.client.ui.theme.Motion;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.SwClientConfig;

// 纯逻辑，不碰任何客户端类，GameTest 里可以直接测
public final class LayoutMath {
    private LayoutMath() {
    }

    // 只往下找到一半宽；一行就放得下的原样返回 maxPx
    public static int balancedWidth(int maxPx, IntUnaryOperator linesAt) {
        int lines = linesAt.applyAsInt(maxPx);
        if (lines <= 1) {
            return maxPx;
        }
        int lo = Math.max(1, maxPx / 2);
        int hi = maxPx;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (linesAt.applyAsInt(mid) <= lines) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return hi;
    }

    // 先找让界面空间不小于 900×500 的最大倍数（够 LG 版式：预览和参数左右并排），它至少是 2 就用它；
    // 否则（小屏幕）退回不小于 600×340 的最大倍数，免得 1280×720、1366×768 这类屏幕上字缩成 1 倍；再不行（854×480 这类）只要 2 倍下还有 400×220 就取 2，都不满足取 1
    public static int autoScale(int fbW, int fbH, int guiScale) {
        int gs = Math.max(1, guiScale);
        for (int s = gs; s >= 2; s--) {
            if (fbW >= 900L * s && fbH >= 500L * s) {
                return s;
            }
        }
        for (int s = gs; s >= 2; s--) {
            if (fbW >= 600L * s && fbH >= 340L * s) {
                return s;
            }
        }
        // 1 倍时中文（8 像素的 Unifont）糊成一片认不出，只要 2 倍还放得下 400×220 就宁可窄一点
        if (gs >= 2 && fbW >= 800L && fbH >= 440L) {
            return 2;
        }
        return 1;
    }

    public static int resolveScale(String setting, int fbW, int fbH, int guiScale) {
        int gs = Math.max(1, guiScale);
        if (setting != null) {
            String t = setting.trim();
            if (t.equals("follow")) {
                return gs;
            }
            if (t.length() == 1 && t.charAt(0) >= '1' && t.charAt(0) <= '6') {
                return t.charAt(0) - '0';
            }
        }
        return autoScale(fbW, fbH, gs);
    }

    public enum Breakpoint { XS, SM, MD, LG }

    public static Breakpoint breakpoint(float innerW, float innerH) {
        if (innerW < 380f) {
            return Breakpoint.XS;
        }
        if (innerW < 600f) {
            return Breakpoint.SM;
        }
        return (innerW < 880f || innerH < 400f) ? Breakpoint.MD : Breakpoint.LG;
    }

    public static boolean compact(float innerH, Breakpoint bp) {
        return innerH < 320f || bp == Breakpoint.XS;
    }

    // 必须是整数，字才不发虚。
    // DISPLAY = 2s；TITLE = s + ceil(s/3)；BODY = s；CAPTION 在 s ≤ 2 时 = s，s ≥ 3 时 = s − 1
    public static int textScale(TextRole role, int s) {
        int n = Math.max(1, s);
        switch (role) {
            case DISPLAY:
                return 2 * n;
            case TITLE:
                return n + (n + 2) / 3;
            case CAPTION:
                return n <= 2 ? n : n - 1;
            default:
                return n;
        }
    }

    public static float snap(float v, int s) {
        int n = Math.max(1, s);
        return Math.round(v * n) / (float) n;
    }

    // r 折成物理像素后 ×0.35，夹在 2..10
    public static int cornerSegments(float radius, float px) {
        double n = Math.ceil(radius / Math.max(1e-4f, px) * 0.35);
        return (int) Math.max(2, Math.min(10, n));
    }

    public static boolean reduceMotion() {
        try {
            return SwClientConfig.UI_REDUCE_MOTION.get();
        } catch (RuntimeException e) {
            return false;
        }
    }

    // 定时动画、平滑过渡、滚动逼近都看这个；「减少动效」开关本身仍读 reduceMotion()
    public static boolean instantMotion() {
        return reduceMotion() || !Ui.motion().animate();
    }

    public static float smoothFactor(float dtMs, float tauMs) {
        if (tauMs <= 0f) {
            return 1f;
        }
        return 1f - (float) Math.exp(-Math.max(0f, dtMs) / tauMs);
    }

    public static double sliderFraction(double v, double min, double max, boolean log) {
        if (max <= min) {
            return 0;
        }
        double c = Math.max(min, Math.min(max, v));
        double t;
        if (log && min > 0) {
            t = Math.log(c / min) / Math.log(max / min);
        } else {
            t = (c - min) / (max - min);
        }
        return Math.max(0, Math.min(1, t));
    }

    public static double sliderValue(double t, double min, double max, boolean log) {
        double u = Math.max(0, Math.min(1, t));
        if (log && min > 0 && max > min) {
            return min * Math.pow(max / min, u);
        }
        return min + (max - min) * u;
    }

    public static double quantize(double v, double step, double min, double max) {
        double r = v;
        if (step > 0) {
            r = min + Math.round((v - min) / step) * step;
            // 消掉 0.1 这类步长累出来的尾巴
            r = Math.round(r * 1e9) / 1e9;
        }
        return Math.max(min, Math.min(max, r));
    }

    // 距离按轨道上的位置算（对数刻度也一样），所以吸附手感和刻度无关
    public static int snapIndex(double v, double[] points, double min, double max, boolean log, float trackPx,
                                float tolerancePx) {
        if (points == null || points.length == 0 || trackPx <= 0f) {
            return -1;
        }
        double t = sliderFraction(v, min, max, log);
        int best = -1;
        double bestD = tolerancePx;
        for (int i = 0; i < points.length; i++) {
            double d = Math.abs(sliderFraction(points[i], min, max, log) - t) * trackPx;
            if (d <= bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    public static int stepIndexAt(float x, float trackX, float trackW, int count) {
        if (count <= 1 || trackW <= 0f) {
            return 0;
        }
        float t = (x - trackX) / trackW;
        int i = Math.round(t * (count - 1));
        return Math.max(0, Math.min(count - 1, i));
    }

    // 前 400 ms 不连发（返回 −1），之后 80 ms 在一秒内收到 30 ms
    public static int repeatIntervalMs(long heldMs) {
        if (heldMs < 400) {
            return -1;
        }
        float t = Math.min(1f, (heldMs - 400) / 1000f);
        return Math.round(80f + (30f - 80f) * t);
    }

    public static float wheelStep(float rowHeight) {
        return Math.max(2f * rowHeight, 24f);
    }

    public static float rubberBand(float over) {
        if (over <= 0f) {
            return 0f;
        }
        return Math.min(over * 0.5f, 32f);
    }

    public static float inertiaDecay(float dtMs) {
        return (float) Math.exp(-Math.max(0f, dtMs) / 325f);
    }

    public static int[] visibleRows(float scroll, float viewH, float rowH, int count) {
        if (count <= 0 || rowH <= 0f) {
            return new int[] {0, -1};
        }
        int first = (int) Math.floor(scroll / rowH) - 1;
        int last = (int) Math.ceil((scroll + viewH) / rowH) + 1;
        return new int[] {Math.max(0, first), Math.min(count - 1, last)};
    }

    public static int rowAt(float[] tops, int count, float y) {
        int lo = 0;
        int hi = count - 1;
        int ans = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (tops[mid] <= y) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return ans;
    }

    // 行高变了（换主题、换密度）以后按锚点换算回滚动位置，比照搬像素准
    public static float[] scrollAnchor(float[] tops, float[] heights, int count, float scroll) {
        if (count <= 0) {
            return new float[]{-1f, 0f};
        }
        int i = rowAt(tops, count, scroll);
        float h = Math.max(1f, heights[i]);
        return new float[]{i, (scroll - tops[i]) / h};
    }

    public static float scrollFromAnchor(float[] tops, float[] heights, int count, int index, float frac, float max) {
        if (count <= 0 || index < 0) {
            return 0f;
        }
        int i = Math.min(index, count - 1);
        float y = tops[i] + frac * Math.max(1f, heights[i]);
        return Math.max(0f, Math.min(Math.max(0f, max), y));
    }

    // 锚点那一行（按 equals 找）还在就按「那一行 + 几成」换算，没了就照搬旧的像素位置
    public static float restoreScroll(java.util.List<?> rows, float[] tops, float[] heights, @javax.annotation.Nullable
            Object row, float frac, float pixels, float max) {
        int idx = row == null ? -1 : rows.indexOf(row);
        return idx >= 0
                ? scrollFromAnchor(tops, heights, rows.size(), idx, frac, max)
                : Math.max(0f, Math.min(Math.max(0f, max), pixels));
    }

    public static float thumbSize(float viewH, float contentH) {
        if (contentH <= viewH || contentH <= 0f) {
            return viewH;
        }
        return Math.max(Math.min(16f, viewH), viewH * viewH / contentH);
    }

    public static long toastDurationMs(boolean hasAction, boolean error) {
        if (error) {
            return 8000L;
        }
        return hasAction ? 6000L : 4000L;
    }
}
