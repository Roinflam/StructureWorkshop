package pers.roinflam.structworkshop.gametest.uikit;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.Anim;
import pers.roinflam.structworkshop.client.ui.kit.Easing;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.Smooth;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * ui-kit 的纯逻辑：界面倍数、断点、字级、缓动、定时动画、指数平滑、滑条刻度与吸附、连发间隔、滚动手感、
 * 强调色推导，以及 ui-kit 的语言键。这些类都不碰客户端类，专用服的 GameTest 里能直接跑。
 */
public final class UiKitLogicTests {
    private static final String EMPTY = "empty";
    private static final double EPS = 1e-4;

    private UiKitLogicTests() {
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Exception e) {
            throw new GameTestAssertException(e.toString());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static void near(double actual, double expected, double eps, String what) {
        check(Math.abs(actual - expected) <= eps, what + "：期望 " + expected + "，实际 " + actual);
    }

    // ------------------------------------------------------------------ 倍数与断点（设计 10.1）

    @GameTest(template = EMPTY)
    public static void autoScaleFollowsTable(GameTestHelper helper) {
        run(helper, () -> {
            check(LayoutMath.autoScale(854, 480, 2) == 2, "854×480 应是 2（1 倍中文认不出）");
            check(LayoutMath.autoScale(640, 480, 2) == 1, "640×480 应是 1");
            check(LayoutMath.autoScale(1280, 720, 2) == 2, "1280×720 应是 2");
            check(LayoutMath.autoScale(1920, 1080, 4) == 2, "1920×1080 应是 2（LG）");
            check(LayoutMath.autoScale(2560, 1440, 4) == 2, "2560×1440 应是 2（LG）");
            check(LayoutMath.autoScale(3840, 2160, 4) == 4, "3840×2160 应是 4（LG）");
            check(LayoutMath.autoScale(1600, 900, 3) == 2, "1600×900 应是 2");
            check(LayoutMath.autoScale(1366, 768, 3) == 2, "1366×768 应是 2");
            // 不超过游戏当前的 guiScale
            check(LayoutMath.autoScale(3840, 2160, 2) == 2, "guiScale 2 时最多 2");
            // 太小的窗口也至少是 1
            check(LayoutMath.autoScale(320, 240, 1) == 1, "小窗口应是 1");
            check(LayoutMath.resolveScale("follow", 1920, 1080, 4) == 4, "follow 跟随 guiScale");
            check(LayoutMath.resolveScale("2", 1920, 1080, 4) == 2, "固定 2");
            check(LayoutMath.resolveScale("6", 1920, 1080, 4) == 6, "固定 6 照给");
            check(LayoutMath.resolveScale("auto", 1920, 1080, 4) == 2, "auto：1080p 是 2（LG）");
            check(LayoutMath.resolveScale("bogus", 1920, 1080, 4) == 2, "写错的值按 auto");
            check(LayoutMath.resolveScale(null, 1920, 1080, 4) == 2, "null 按 auto");
        });
    }

    @GameTest(template = EMPTY)
    public static void balancedWrapWidth(GameTestHelper helper) {
        run(helper, () -> {
            // 21 个单位宽的一段字：宽 20 折两行（20 + 1，第二行只剩一个字），均衡后宽 11 仍是两行（11 + 10）
            java.util.function.IntUnaryOperator lines = w -> (21 + w - 1) / w;
            check(LayoutMath.balancedWidth(20, lines) == 11, "两行时取最窄的两行宽：" + LayoutMath.balancedWidth(20, lines));
            check(LayoutMath.balancedWidth(30, lines) == 30, "一行放得下就不动");
            // 三行（宽 8：8 + 8 + 5）均衡后宽 7（7 + 7 + 7）
            check(LayoutMath.balancedWidth(8, lines) == 7, "三行时取最窄的三行宽：" + LayoutMath.balancedWidth(8, lines));
        });
    }

    @GameTest(template = EMPTY)
    public static void breakpointsAndDensity(GameTestHelper helper) {
        run(helper, () -> {
            check(LayoutMath.breakpoint(379f, 500f) == LayoutMath.Breakpoint.XS, "宽 < 380 是 XS");
            check(LayoutMath.breakpoint(380f, 500f) == LayoutMath.Breakpoint.SM, "380 是 SM");
            check(LayoutMath.breakpoint(599f, 500f) == LayoutMath.Breakpoint.SM, "599 是 SM");
            check(LayoutMath.breakpoint(600f, 500f) == LayoutMath.Breakpoint.MD, "600 是 MD");
            check(LayoutMath.breakpoint(1000f, 399f) == LayoutMath.Breakpoint.MD, "矮的宽屏是 MD");
            check(LayoutMath.breakpoint(880f, 400f) == LayoutMath.Breakpoint.LG, "880×400 是 LG");
            check(LayoutMath.compact(319f, LayoutMath.Breakpoint.LG), "高 < 320 是紧凑");
            check(!LayoutMath.compact(320f, LayoutMath.Breakpoint.MD), "高 320 的 MD 是舒适");
            check(LayoutMath.compact(600f, LayoutMath.Breakpoint.XS), "XS 一律紧凑");
        });
    }

    @GameTest(template = EMPTY)
    public static void textScalesAreIntegers(GameTestHelper helper) {
        run(helper, () -> {
            int[][] title = {{1, 2}, {2, 3}, {3, 4}, {4, 6}, {5, 7}, {6, 8}};
            for (int[] t : title) {
                check(LayoutMath.textScale(TextRole.TITLE, t[0]) == t[1], "TITLE s=" + t[0]);
            }
            check(LayoutMath.textScale(TextRole.CAPTION, 1) == 1, "CAPTION s=1");
            check(LayoutMath.textScale(TextRole.CAPTION, 2) == 2, "CAPTION s=2 缩不了");
            check(LayoutMath.textScale(TextRole.CAPTION, 3) == 2, "CAPTION s=3");
            check(LayoutMath.textScale(TextRole.CAPTION, 4) == 3, "CAPTION s=4");
            for (int s = 1; s <= 6; s++) {
                check(LayoutMath.textScale(TextRole.BODY, s) == s, "BODY = s");
                check(LayoutMath.textScale(TextRole.DISPLAY, s) == 2 * s, "DISPLAY = 2s");
            }
            near(LayoutMath.snap(1.37f, 3), 4 / 3.0, EPS, "对齐到 1/3");
            check(LayoutMath.cornerSegments(0.5f, 1f) == 2, "小圆角至少 2 段");
            check(LayoutMath.cornerSegments(100f, 0.25f) == 10, "大圆角至多 10 段");
            check(LayoutMath.cornerSegments(4f, 1f / 3f) == 5, "R_MD 在 s=3 是 5 段");
        });
    }

    // ------------------------------------------------------------------ 动效（设计 10.4）

    @GameTest(template = EMPTY)
    public static void easingCurves(GameTestHelper helper) {
        run(helper, () -> {
            for (Easing e : Easing.values()) {
                near(e.apply(0f), 0f, EPS, e + " 起点");
                near(e.apply(1f), 1f, EPS, e + " 终点");
                near(e.apply(-1f), 0f, EPS, e + " 夹住负数");
                near(e.apply(2f), 1f, EPS, e + " 夹住超出");
            }
            near(Easing.IN_OUT_CUBIC.apply(0.5f), 0.5f, EPS, "IN_OUT 中点");
            near(Easing.OUT_CUBIC.apply(0.5f), 0.875f, EPS, "OUT_CUBIC 中点");
            near(Easing.IN_CUBIC.apply(0.5f), 0.125f, EPS, "IN_CUBIC 中点");
            float peak = 0f;
            for (int i = 0; i <= 100; i++) {
                peak = Math.max(peak, Easing.OUT_BACK.apply(i / 100f));
            }
            check(peak > 1.05f && peak < 1.2f, "OUT_BACK(1.3) 应短暂冲过 1，峰值 " + peak);
        });
    }

    @GameTest(template = EMPTY)
    public static void animFollowsTimeline(GameTestHelper helper) {
        run(helper, () -> {
            Anim a = new Anim(0f);
            long t0 = 1_000_000_000L;
            a.animateToAt(10f, 160, Easing.LINEAR, t0, false);
            near(a.valueAt(t0), 0f, EPS, "开始时");
            near(a.valueAt(t0 + 80_000_000L), 5f, EPS, "过一半");
            near(a.valueAt(t0 + 160_000_000L), 10f, EPS, "结束时");
            near(a.valueAt(t0 + 900_000_000L), 10f, EPS, "结束之后");
            check(a.runningAt(t0 + 1), "进行中");
            check(!a.runningAt(t0 + 160_000_000L), "已结束");
            near(a.target(), 10f, EPS, "终点");
            // 半路改目标：从当前值出发
            a.animateToAt(0f, 100, Easing.LINEAR, t0 + 80_000_000L, false);
            near(a.valueAt(t0 + 80_000_000L), 5f, EPS, "改目标时从当前值出发");
            near(a.valueAt(t0 + 130_000_000L), 2.5f, EPS, "改目标后一半");
            // 减少动效：直接到位
            Anim b = new Anim(1f);
            b.animateToAt(7f, 240, Easing.OUT_CUBIC, t0, true);
            near(b.valueAt(t0), 7f, EPS, "减少动效时直接到位");
            check(!b.runningAt(t0), "减少动效时不在动");
            // 时长 0 也直接到位
            Anim c = new Anim(0f);
            c.animateToAt(3f, 0, Easing.LINEAR, t0, false);
            near(c.valueAt(t0), 3f, EPS, "时长 0");
            c.snapTo(-2f);
            near(c.valueAt(t0 + 5), -2f, EPS, "snapTo");
        });
    }

    @GameTest(template = EMPTY)
    public static void smoothIsFrameRateIndependent(GameTestHelper helper) {
        run(helper, () -> {
            Smooth one = new Smooth(45f, 0f);
            one.step(1f, 45f);
            near(one.value(), 1 - Math.exp(-1), 1e-3, "一步 45 ms 走 1 − 1/e");
            // 同样 45 ms 分成九步，结果一样
            Smooth nine = new Smooth(45f, 0f);
            for (int i = 0; i < 9; i++) {
                nine.step(1f, 5f);
            }
            near(nine.value(), one.value(), 1e-3, "和帧率无关");
            // 单步最多按 250 ms 算
            Smooth big = new Smooth(70f, 0f);
            big.step(1f, 10_000f);
            near(big.value(), 1 - Math.exp(-250.0 / 70.0), 1e-3, "单步上限 250 ms");
            near(LayoutMath.smoothFactor(10f, 0f), 1f, EPS, "τ = 0 一步到位");
            // 很接近时直接到位
            Smooth s = new Smooth(10f, 0.99999f);
            s.step(1f, 1f);
            near(s.value(), 1f, 0, "差得很小时到位");
        });
    }

    // ------------------------------------------------------------------ 控件手感（设计 10.5）

    @GameTest(template = EMPTY)
    public static void sliderMath(GameTestHelper helper) {
        run(helper, () -> {
            near(LayoutMath.sliderFraction(50, 0, 100, false), 0.5, EPS, "线性中点");
            near(LayoutMath.sliderFraction(-5, 0, 100, false), 0, EPS, "夹到下限");
            near(LayoutMath.sliderFraction(10, 1, 100, true), 0.5, EPS, "对数中点是 10");
            near(LayoutMath.sliderValue(0.5, 1, 100, true), 10, EPS, "对数 t=0.5");
            near(LayoutMath.sliderValue(0.5, 0, 100, false), 50, EPS, "线性 t=0.5");
            for (double v : new double[] {1, 3, 17, 512, 4096}) {
                near(LayoutMath.sliderValue(LayoutMath.sliderFraction(v, 1, 4096, true), 1, 4096, true), v, 1e-6,
                        "对数往返 " + v);
            }
            near(LayoutMath.quantize(0.30000000000000004, 0.1, 0, 1), 0.3, 1e-12, "步长尾巴");
            near(LayoutMath.quantize(17, 5, 0, 100), 15, EPS, "按步长取整");
            near(LayoutMath.quantize(17, 5, 2, 100), 17, EPS, "以 min 为起点");
            near(LayoutMath.quantize(120, 0, 0, 100), 100, EPS, "夹进范围");
            double[] snaps = {0, 25, 50, 75, 100};
            check(LayoutMath.snapIndex(52, snaps, 0, 100, false, 200f, 6f) == 2, "6 像素内吸附");
            check(LayoutMath.snapIndex(54, snaps, 0, 100, false, 200f, 6f) == -1, "超过 6 像素不吸");
            check(LayoutMath.snapIndex(10, new double[0], 0, 100, false, 200f, 6f) == -1, "没有吸附点");
            check(LayoutMath.stepIndexAt(0f, 10f, 100f, 6) == 0, "最左一档");
            check(LayoutMath.stepIndexAt(58f, 10f, 100f, 6) == 2, "第三档");
            check(LayoutMath.stepIndexAt(500f, 10f, 100f, 6) == 5, "最右一档");
            check(LayoutMath.repeatIntervalMs(399) == -1, "400 ms 前不连发");
            check(LayoutMath.repeatIntervalMs(400) == 80, "开始连发 80 ms");
            check(LayoutMath.repeatIntervalMs(900) == 55, "半秒后 55 ms");
            check(LayoutMath.repeatIntervalMs(5000) == 30, "最快 30 ms");
        });
    }

    @GameTest(template = EMPTY)
    public static void scrollMath(GameTestHelper helper) {
        run(helper, () -> {
            near(LayoutMath.wheelStep(32f), 64f, EPS, "滚轮一格 = 2 行");
            near(LayoutMath.wheelStep(8f), 24f, EPS, "至少 24");
            near(LayoutMath.rubberBand(10f), 5f, EPS, "过界 ×0.5");
            near(LayoutMath.rubberBand(500f), 32f, EPS, "过界最多 32");
            near(LayoutMath.rubberBand(-3f), 0f, EPS, "没过界");
            near(LayoutMath.inertiaDecay(325f), Math.exp(-1), 1e-4, "惯性 325 ms 衰减到 1/e");
            int[] r = LayoutMath.visibleRows(100f, 64f, 32f, 50);
            check(r[0] == 2 && r[1] == 7,"可见行 [floor−1, ceil+1]：" + r[0] + ".." + r[1]);
            int[] none = LayoutMath.visibleRows(0f, 64f, 32f, 0);
            check(none[1] < none[0], "没有行");
            int[] clampTail = LayoutMath.visibleRows(1500f, 200f, 32f, 50);
            check(clampTail[1] == 49, "夹到最后一行");
            float[] tops = {0f, 16f, 46f, 76f, 92f};
            check(LayoutMath.rowAt(tops, 5, -3f) == 0, "第一行之上");
            check(LayoutMath.rowAt(tops, 5, 16f) == 1, "正好在顶边");
            check(LayoutMath.rowAt(tops, 5, 80f) == 3, "不等高行");
            check(LayoutMath.rowAt(tops, 5, 999f) == 4, "最后一行之下");
            near(LayoutMath.thumbSize(100f, 1000f), 16f, EPS, "滑块至少 16");
            near(LayoutMath.thumbSize(100f, 200f), 50f, EPS, "滑块按比例");
            near(LayoutMath.thumbSize(100f, 80f), 100f, EPS, "不用滚时占满");
            check(LayoutMath.toastDurationMs(false, false) == 4000L, "普通提示 4 s");
            check(LayoutMath.toastDurationMs(true, false) == 6000L, "带操作 6 s");
            check(LayoutMath.toastDurationMs(true, true) == 8000L, "出错 8 s");
        });
    }

    // ------------------------------------------------------------------ 配色

    @GameTest(template = EMPTY)
    public static void accentDerivation(GameTestHelper helper) {
        run(helper, () -> {
            int[] def = UiTheme.deriveAccent(UiTheme.DEFAULT_ACCENT_RGB);
            check(def[0] == UiTheme.ACCENT && def[1] == UiTheme.ACCENT_HOVER && def[2] == UiTheme.ACCENT_PRESSED
                    && def[3] == UiTheme.ACCENT_SOFT && def[4] == UiTheme.ACCENT_RING && def[5] == UiTheme.ON_ACCENT,
                    "默认铜色用设计稿调好的那组");
            check(UiTheme.ACCENT == 0xFFE08A4C && UiTheme.ON_ACCENT == 0xFF2B1608, "铜色和铜底上的字");
            int[] legacy = UiTheme.deriveAccent(0x2DD4BF);
            check(legacy[0] == UiTheme.ACCENT, "旧版默认值按没改过处理");
            int[] blue = UiTheme.deriveAccent(0x2040C0);
            check(blue[0] == 0xFF2040C0, "强调色本身不变");
            check((blue[3] >>> 24) == 0x29 && (blue[3] & 0xFFFFFF) == 0x2040C0, "柔和底 16%");
            check((blue[4] >>> 24) == 0x73, "焦点环 45%");
            check(blue[5] == 0xFFFFFFFF, "深色强调色上用白字");
            check(brightness(blue[1]) > brightness(blue[0]) && brightness(blue[2]) < brightness(blue[0]),
                    "悬停更亮、按下更暗");
            int[] light = UiTheme.deriveAccent(0xF2D060);
            check(light[5] == UiTheme.ON_ACCENT, "浅色强调色上用深字");
            check(UiTheme.RARITY.length == 6, "稀有度六档");
            check(UiTheme.withAlpha(0x80FFFFFF, 0.5f) == 0x40FFFFFF, "透明度减半");
            check(UiTheme.withAlpha(0x80FFFFFF, 4f) == 0xFFFFFFFF, "加深到不透明为止");
            check(UiTheme.lerp(0xFF000000, 0xFFFFFFFF, 0.5f) == 0xFF808080, "插值");
            check(UiTheme.over(0xFF000000, 0x80FFFFFF) == 0xFF808080, "叠一层半透明白");
        });
    }

    private static int brightness(int argb) {
        return ((argb >> 16) & 0xFF) + ((argb >> 8) & 0xFF) + (argb & 0xFF);
    }

    // ------------------------------------------------------------------ 语言

    /** ui-kit 自己的键（structworkshop.ui.*）中英文都有、占位符一致、没有空串。 */
    @GameTest(template = EMPTY)
    public static void uiKitLangKeys(GameTestHelper helper) {
        run(helper, () -> {
            JsonObject zh = lang("zh_cn");
            JsonObject en = lang("en_us");
            int n = 0;
            for (String k : zh.keySet()) {
                if (!k.startsWith("structworkshop.ui.")) {
                    continue;
                }
                n++;
                check(en.has(k), "en_us 缺 " + k);
                String a = zh.get(k).getAsString();
                String b = en.get(k).getAsString();
                check(!a.isBlank() && !b.isBlank(), k + " 不能是空串");
                check(count(a) == count(b), k + " 中英文占位符个数不同");
            }
            for (String k : en.keySet()) {
                if (k.startsWith("structworkshop.ui.")) {
                    check(zh.has(k), "zh_cn 缺 " + k);
                }
            }
            for (String k : new String[] {"structworkshop.ui.close", "structworkshop.ui.number.range",
                    "structworkshop.ui.range", "structworkshop.ui.search", "structworkshop.ui.no_match",
                    "structworkshop.ui.reset_default", "structworkshop.ui.add", "structworkshop.ui.gallery.title"}) {
                check(zh.has(k), "缺控件要用的键 " + k);
            }
            check(n > 100, "ui-kit 的键太少，碎片没并进去？" + n);
        });
    }

    private static int count(String s) {
        int c = 0;
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '%' && s.charAt(i + 1) != '%') {
                c++;
            }
        }
        return c;
    }

    private static JsonObject lang(String locale) throws Exception {
        String path = "/assets/" + SwIds.MODID + "/lang/" + locale + ".json";
        try (InputStream in = UiKitLogicTests.class.getResourceAsStream(path)) {
            check(in != null, "找不到 " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
