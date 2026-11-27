package pers.roinflam.structworkshop.gametest.uikit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.network.chat.Component;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.SettingGroup;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;
import pers.roinflam.structworkshop.client.ui.theme.DialogStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.Look;
import pers.roinflam.structworkshop.client.ui.theme.NineSlice.Fill;
import pers.roinflam.structworkshop.client.ui.theme.Palette;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.TextStyle;
import pers.roinflam.structworkshop.client.ui.theme.Tiling;
import pers.roinflam.structworkshop.client.ui.theme.Tiling.Span;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopDialog;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopLayout;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopSkin;

/**
 * 界面主题骨架的纯逻辑：部件状态的优先级、平铺切块、工坊主题的取值、工坊版式和弹窗版式与换主题前的公式逐项相等、
 * 没做好的主题退回工坊。都不碰客户端类，专用服的 GameTest 里能直接跑。
 */
public final class ThemeLogicTests {
    private static final String EMPTY = "empty";

    private ThemeLogicTests() {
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

    private static void eq(int actual, int expected, String what) {
        check(actual == expected, what + "：期望 " + Integer.toHexString(expected) + "，实际 "
                + Integer.toHexString(actual));
    }

    // ------------------------------------------------------------------ PartState

    private static PartState st(boolean hovered, boolean pressed, boolean disabled) {
        return new PartState(hovered, pressed, disabled, false, false, false, false, false, false, false, 0f, 0f);
    }

    @GameTest(template = EMPTY)
    public static void partStateLookPriority(GameTestHelper helper) {
        run(helper, () -> {
            for (int bits = 0; bits < 8; bits++) {
                boolean h = (bits & 1) != 0;
                boolean p = (bits & 2) != 0;
                boolean d = (bits & 4) != 0;
                Look want = d ? Look.DISABLED : p ? Look.PRESSED : h ? Look.HOVER : Look.NORMAL;
                check(st(h, p, d).look() == want, "悬停=" + h + " 按下=" + p + " 禁用=" + d + " 应为 " + want);
            }
            // 别的标志不改基本外观态
            PartState all = new PartState(false, false, false, true, true, true, true, true, true, true, 1f, 1f);
            check(all.look() == Look.NORMAL, "焦点、选中、出错、展开、排除、停用、多选都不改外观态，过渡量也不算");
            PartState selDisabled = new PartState(true, true, true, false, true, false, false, false, false, false,
                    1f, 1f);
            check(selDisabled.look() == Look.DISABLED && selDisabled.selected(), "禁用但选中：外观态禁用，选中照留");
            check(PartState.NORMAL.look() == Look.NORMAL, "NORMAL 常量");
            // 过渡量以 0.5 为界
            check(PartState.of(0.49f, 0f, false, false, false).look() == Look.NORMAL, "悬停 0.49 算没悬停");
            check(PartState.of(0.5f, 0f, false, false, false).look() == Look.HOVER, "悬停 0.5 算悬停");
            check(PartState.of(1f, 0.5f, false, false, false).look() == Look.PRESSED, "按下 0.5 算按下");
            check(PartState.of(1f, 1f, true, false, false).look() == Look.DISABLED, "禁用压过一切");
            PartState of = PartState.of(0.3f, 0.7f, false, true, true);
            check(of.hoverT() == 0.3f && of.pressT() == 0.7f && of.focused() && of.selected(), "of 保留过渡量和标志");
            // 选中过渡量：没写时跟着 selected 取 0 / 1，withSelectT 以 0.5 为界折出 selected，回弹超出 1 照留
            check(of.selectT() == 1f && PartState.NORMAL.selectT() == 0f, "selectT 默认跟 selected");
            PartState knob = PartState.NORMAL.withSelectT(1.08f);
            check(knob.selected() && knob.selectT() == 1.08f, "withSelectT 留回弹量、折出选中");
            check(!PartState.NORMAL.withSelectT(0.49f).selected(), "selectT 0.49 算没选中");
            check(of.withSelected(false).selectT() == 0f && !of.withSelected(false).selected(), "withSelected 同时改过渡量");
            // with 方法只改自己那一项
            PartState flags = of.withError(true).withOpen(true).withExcluded(true).withInactive(true).withMulti(true);
            check(flags.error() && flags.open() && flags.excluded() && flags.inactive() && flags.multi()
                    && flags.hoverT() == 0.3f && flags.pressT() == 0.7f && flags.focused() && flags.selected()
                    && flags.selectT() == 1f && flags.look() == of.look(), "with 方法只改自己那一项");
        });
    }

    // ------------------------------------------------------------------ 平铺

    private static void spans(List<Span> got, float[][] want, String what) {
        check(got.size() == want.length, what + "：块数期望 " + want.length + "，实际 " + got.size() + " " + got);
        for (int i = 0; i < want.length; i++) {
            Span s = got.get(i);
            float[] w = want[i];
            check(Math.abs(s.pos() - w[0]) < 1e-3f && Math.abs(s.len() - w[1]) < 1e-3f
                    && Math.abs(s.t0() - w[2]) < 1e-3f && Math.abs(s.t1() - w[3]) < 1e-3f,
                    what + " 第 " + i + " 块：期望 [" + w[0] + ", " + w[1] + ", " + w[2] + "→" + w[3] + "]，实际 " + s);
        }
    }

    @GameTest(template = EMPTY)
    public static void tileMirrorUvSequence(GameTestHelper helper) {
        run(helper, () -> {
            // 92 像素一块的书页，铺 250：正、反、正（截到 66）
            spans(Tiling.spans(0f, 250f, 92, 0f, Fill.TILE_MIRROR),
                    new float[][] {{0, 92, 0, 92}, {92, 92, 92, 0}, {184, 66, 0, 66}}, "镜像 250");
            // 末块落在翻转块上：从 92 往回取 58
            spans(Tiling.spans(0f, 150f, 92, 0f, Fill.TILE_MIRROR),
                    new float[][] {{0, 92, 0, 92}, {92, 58, 92, 34}}, "镜像 150 末块翻转截断");
            // 正好整块：不出零长的第三块
            spans(Tiling.spans(0f, 184f, 92, 0f, Fill.TILE_MIRROR),
                    new float[][] {{0, 92, 0, 92}, {92, 92, 92, 0}}, "镜像整两块");
            // 起点不在块边界：第一块从块中间开始，奇偶按 origin 数
            spans(Tiling.spans(10f, 100f, 92, 0f, Fill.TILE_MIRROR),
                    new float[][] {{10, 82, 10, 92}, {92, 18, 92, 74}}, "镜像从 10 起");
            spans(Tiling.spans(100f, 100f, 92, 0f, Fill.TILE_MIRROR),
                    new float[][] {{100, 84, 84, 0}, {184, 16, 0, 16}}, "镜像起点落在翻转块里");
            // origin 在起点右边：起点在第 -1 块（奇数，翻转）
            spans(Tiling.spans(0f, 50f, 92, 50f, Fill.TILE_MIRROR),
                    new float[][] {{0, 50, 50, 0}}, "origin 在右边");
            spans(Tiling.spans(0f, 100f, 92, 50f, Fill.TILE_MIRROR),
                    new float[][] {{0, 50, 50, 0}, {50, 50, 0, 50}}, "origin 在右边，过界");
            // 不镜像：每块都正着，末块截断
            spans(Tiling.spans(0f, 200f, 92, 0f, Fill.TILE),
                    new float[][] {{0, 92, 0, 92}, {92, 92, 0, 92}, {184, 16, 0, 16}}, "平铺 200");
            spans(Tiling.spans(5f, 20f, 92, 0f, Fill.TILE), new float[][] {{5, 20, 5, 25}}, "比一块还短");
            // 拉伸：整段一块，贴图整块
            spans(Tiling.spans(3f, 250f, 92, 0f, Fill.STRETCH), new float[][] {{3, 250, 0, 92}}, "拉伸");
            // 空的
            check(Tiling.spans(0f, 0f, 92, 0f, Fill.TILE).isEmpty(), "长度 0 不出块");
            check(Tiling.spans(0f, 10f, 0, 0f, Fill.TILE).isEmpty(), "块大小 0 不出块");
            check(Tiling.spans(0f, Float.POSITIVE_INFINITY, 16, 0f, Fill.TILE).isEmpty(), "长度无穷大不出块");
            check(Tiling.spans(Float.NaN, 10f, 16, 0f, Fill.TILE_MIRROR).isEmpty(), "起点 NaN 不出块");
            check(Tiling.spans(0f, 1e9f, 1, 0f, Fill.TILE).isEmpty(), "块数离谱时整段不画");
            check(Tiling.spans(0f, 1920f, 1, 0f, Fill.TILE).size() == 1920, "一像素一块铺满 1920 照常");
            // 32 一格的泥土从屏幕左上角起铺：任意起点，块边界都在 32 的倍数上，长度加起来等于目标
            for (int x = 0; x < 70; x += 7) {
                List<Span> got = Tiling.spans(x, 101f, 32, 0f, Fill.TILE);
                float sum = 0f;
                for (int i = 0; i < got.size(); i++) {
                    Span s = got.get(i);
                    sum += s.len();
                    if (i > 0) {
                        check(Math.abs(s.pos() % 32f) < 1e-3f && s.t0() == 0f, "起点 " + x + " 第 " + i + " 块在边界上");
                    }
                    check(s.len() > 0f && s.len() <= 32f && Math.abs((s.t1() - s.t0()) - s.len()) < 1e-3f,
                            "起点 " + x + " 第 " + i + " 块长度和贴图截取一致");
                }
                check(Math.abs(sum - 101f) < 1e-3f, "起点 " + x + " 长度加起来 101");
            }
        });
    }

    // ------------------------------------------------------------------ 工坊取值

    @GameTest(template = EMPTY)
    public static void workshopPaletteMatchesUiTheme(GameTestHelper helper) {
        run(helper, () -> {
            Palette p = WorkshopSkin.INSTANCE.palette();
            eq(p.screenBg(), UiTheme.SCRIM, "screenBg");
            eq(p.window(), UiTheme.WINDOW_BG, "window");
            eq(p.surface1(), UiTheme.SURFACE_1, "surface1");
            eq(p.surface2(), UiTheme.SURFACE_2, "surface2");
            eq(p.surface3(), UiTheme.SURFACE_3, "surface3");
            eq(p.well(), UiTheme.SURFACE_WELL, "well");
            eq(p.scrim(), UiTheme.SCRIM, "scrim");
            eq(p.modalScrim(), UiTheme.MODAL_SCRIM, "modalScrim");
            eq(p.border(), UiTheme.BORDER_SUBTLE, "border");
            eq(p.borderStrong(), UiTheme.BORDER_STRONG, "borderStrong");
            eq(p.divider(), UiTheme.DIVIDER, "divider");
            // 强调色六个随 ui.accent 变：和 UiTheme 当前值相等；GameTest 里没有客户端配置，就是默认铜色
            eq(p.accent(), UiTheme.accent(), "accent");
            eq(p.accentHover(), UiTheme.accentHover(), "accentHover");
            eq(p.accentPressed(), UiTheme.accentPressed(), "accentPressed");
            eq(p.accentSoft(), UiTheme.accentSoft(), "accentSoft");
            eq(p.focus(), UiTheme.accentRing(), "focus");
            eq(UiTheme.accent(), UiTheme.ACCENT, "默认强调色");
            eq(p.accentHover(), UiTheme.ACCENT_HOVER, "默认 accentHover");
            eq(p.accentPressed(), UiTheme.ACCENT_PRESSED, "默认 accentPressed");
            eq(p.accentSoft(), UiTheme.ACCENT_SOFT, "默认 accentSoft");
            eq(p.focus(), UiTheme.ACCENT_RING, "默认 focus");
            eq(p.accentBorder(), UiTheme.ACCENT_BORDER, "accentBorder");
            eq(p.success(), UiTheme.SUCCESS, "success");
            eq(p.warning(), UiTheme.WARNING, "warning");
            eq(p.danger(), UiTheme.DANGER, "danger");
            eq(p.dangerSoft(), UiTheme.DANGER_SOFT, "dangerSoft");
            eq(p.info(), UiTheme.INFO, "info");
            check(p.rarity().size() == UiTheme.RARITY.length, "稀有度档数");
            for (int i = 0; i < UiTheme.RARITY.length; i++) {
                eq(p.rarity(i), UiTheme.RARITY[i], "rarity[" + i + "]");
            }
            boolean frozen;
            try {
                p.rarity().set(0, 0x12345678);
                frozen = false;
            } catch (UnsupportedOperationException e) {
                frozen = true;
            }
            check(frozen, "稀有度列表改不动，取到的不会改到缓存里那份配色");
            check(p.equals(WorkshopSkin.INSTANCE.palette()), "取值相同的两份配色相等");
            eq(p.issueWarn(), UiTheme.AMBER, "issueWarn");
            eq(p.issueMissing(), UiTheme.DANGER, "issueMissing");
            eq(p.previewBg(), UiTheme.BLUEPRINT, "previewBg");
            eq(p.previewGrid(), UiTheme.BLUEPRINT_GRID_MINOR, "previewGrid");
            eq(p.previewGridMajor(), UiTheme.BLUEPRINT_GRID_MAJOR, "previewGridMajor");
            eq(p.previewBorder(), UiTheme.BLUEPRINT_BORDER, "previewBorder");
            check(p.disabledAlpha() == 0.5f, "disabledAlpha 0.5");
            check(WorkshopSkin.INSTANCE.palette() == p, "强调色没变时不重建");

            // 字：全部不带阴影，颜色照 UiTheme
            for (Tone t : Tone.values()) {
                for (Surface s : Surface.values()) {
                    TextStyle ts = WorkshopSkin.INSTANCE.text(t, s);
                    check(!ts.shadow(), "工坊的字不带阴影：" + t + " / " + s);
                    check(ts.color() == WorkshopSkin.INSTANCE.text(t, Surface.BASE).color(), "工坊的字不看底：" + t);
                }
            }
            eq(WorkshopSkin.INSTANCE.text(Tone.PRIMARY, Surface.BASE).color(), UiTheme.TEXT_PRIMARY, "PRIMARY");
            eq(WorkshopSkin.INSTANCE.text(Tone.SECONDARY, Surface.BASE).color(), UiTheme.TEXT_SECONDARY, "SECONDARY");
            // 小字、禁用字比 UiTheme 的两档亮（在 SURFACE_3 上 3.5:1 / 2.1:1）
            eq(WorkshopSkin.INSTANCE.text(Tone.HINT, Surface.BASE).color(), 0xFF8F8273, "HINT");
            eq(WorkshopSkin.INSTANCE.footerText(), 0xFF8F8273, "footerText");
            eq(WorkshopSkin.INSTANCE.text(Tone.DISABLED, Surface.BASE).color(), 0xFF6A6056, "DISABLED");
            eq(WorkshopSkin.INSTANCE.text(Tone.SELECTED_DISABLED, Surface.BASE).color(), 0xFF6A6056,
                    "SELECTED_DISABLED 退回 DISABLED");
            eq(WorkshopSkin.INSTANCE.text(Tone.SELECTED, Surface.BASE).color(), UiTheme.ACCENT_TEXT, "SELECTED");
            eq(WorkshopSkin.INSTANCE.text(Tone.VALUE, Surface.BASE).color(), UiTheme.HIGHLIGHT, "VALUE");
            eq(WorkshopSkin.INSTANCE.text(Tone.DANGER, Surface.BASE).color(), UiTheme.DANGER, "DANGER");
            eq(WorkshopSkin.INSTANCE.text(Tone.DANGER_SOFT, Surface.POPUP).color(), UiTheme.DANGER_TEXT, "DANGER_SOFT");
            eq(WorkshopSkin.INSTANCE.text(Tone.ON_DANGER, Surface.BUTTON).color(), 0xFFFFEDE8, "ON_DANGER");

            // 字级倍数就是 LayoutMath 的
            for (int s = 1; s <= 6; s++) {
                for (TextRole r : TextRole.values()) {
                    check(WorkshopSkin.INSTANCE.textScale(r, s) == LayoutMath.textScale(r, s), "字级 " + r + " s=" + s);
                }
            }
            // 几项尺寸和动效
            check(WorkshopSkin.INSTANCE.metrics().buttonH() == UiTheme.H_MD
                    && WorkshopSkin.INSTANCE.metrics().buttonSmallH() == UiTheme.H_SM
                    && WorkshopSkin.INSTANCE.metrics().buttonLargeH() == UiTheme.H_LG, "按钮高");
            check(WorkshopSkin.INSTANCE.metrics().applyBarH() == (int) LibraryLayout.APPLY_H, "应用条高");
            check(WorkshopSkin.INSTANCE.metrics().radius() == UiTheme.R_MD, "圆角");
            check(WorkshopSkin.INSTANCE.motion().animate() && WorkshopSkin.INSTANCE.motion().fast() == UiTheme.FAST
                    && WorkshopSkin.INSTANCE.motion().page() == UiTheme.PAGE
                    && WorkshopSkin.INSTANCE.motion().caretBlinkMs() == 500, "动效");
        });
    }

    @GameTest(template = EMPTY)
    public static void unimplementedThemesFallBackToWorkshop(GameTestHelper helper) {
        run(helper, () -> {
            UiThemeId before = Skins.requested();
            int[] notified = {0};
            Runnable l = () -> notified[0]++;
            Skins.addListener(l);
            try {
                int changes = 0;
                for (UiThemeId id : UiThemeId.values()) {
                    pers.roinflam.structworkshop.client.ui.theme.UiSkin s = Skins.of(id);
                    check(s.id() == id || s == WorkshopSkin.INSTANCE, id + " 要么是自己那套、要么退回工坊");
                    check(Skins.implemented(id) == (s.id() == id), id + " 做好了没有");
                    pers.roinflam.structworkshop.client.ui.theme.UiSkin prev = Skins.current();
                    Skins.apply(id);
                    check(Skins.requested() == id, "记下配置要的 " + id);
                    check(Skins.current() == s, "实际在用的是 of(" + id + ")");
                    if (Skins.current() != prev) {
                        changes++;
                    }
                }
                check(notified[0] == changes, "实际主题变了才通知：" + notified[0] + " / " + changes);
                Skins.apply(null);
                check(Skins.requested() == UiThemeId.WORKSHOP, "null 当默认（工坊）");
                // 没有客户端配置：按默认值工坊
                Skins.reloadFromConfig();
                check(Skins.requested() == UiThemeId.WORKSHOP && Skins.current() == WorkshopSkin.INSTANCE,
                        "没配置时默认工坊");
                check(Skins.implemented(UiThemeId.BOOK) && Skins.implemented(UiThemeId.WORKSHOP), "图册、工坊都做好了");
                check(UiThemeId.BOOK.nameKey().equals("structworkshop.ui.theme.book")
                        && UiThemeId.WORKSHOP.prototype().equals("warm"), "名字键和原型目录");
            } finally {
                Skins.removeListener(l);
                Skins.apply(before);
            }
        });
    }

    /**
     * 参数页的分组表（规格第 8 节）：照表里的顺序建，这次不出现的去掉，危险组不管写在哪都排到最后；
     * 加一组只往表里加一项。
     */
    @GameTest(template = EMPTY)
    public static void settingGroupsKeepOrderDangerLast(GameTestHelper helper) {
        run(helper, () -> {
            // 行用不着建（建控件要客户端），只看表本身
            java.util.function.Consumer<pers.roinflam.structworkshop.client.ui.kit.SwPanel> none = null;
            List<SettingGroup> table = List.of(
                    SettingGroup.of("t.a", Component.literal("a"), none),
                    SettingGroup.of("t.danger", Component.literal("d"), none).dangerous(),
                    SettingGroup.of("t.b", Component.literal("b"), none).foldable(),
                    SettingGroup.of("t.hidden", Component.literal("h"), none).when(e -> false),
                    SettingGroup.of("t.c", Component.literal("c"), none));
            check(keys(SettingGroup.shown(table, null)).equals(List.of("t.a", "t.b", "t.c", "t.danger")),
                    "照表的顺序、去掉不出现的、危险组最后：" + keys(SettingGroup.shown(table, null)));
            SettingGroup b = table.get(2);
            check(b.collapsible() && !b.danger() && b.key().equals("t.b"), "foldable 只改能不能折叠");
            SettingGroup d = table.get(1);
            check(d.danger() && !d.collapsible(), "dangerous 只改危险标记");
            List<SettingGroup> more = new ArrayList<>(table);
            more.add(SettingGroup.of("t.terrain_fit", Component.literal("f"), none).foldable());
            check(keys(SettingGroup.shown(more, null)).equals(List.of("t.a", "t.b", "t.c", "t.terrain_fit",
                    "t.danger")), "新加的组排在危险组前");
            check(SettingGroup.shown(List.of(), null).isEmpty(), "空表");
            boolean threw = false;
            try {
                SettingGroup.shown(List.of(SettingGroup.of("t.a", Component.literal("a"), none),
                        SettingGroup.of("t.a", Component.literal("a2"), none).when(e -> false)), null);
            } catch (IllegalStateException ex) {
                threw = true;
            }
            check(threw, "键重复（连不出现的组也算）要报错");
        });
    }

    private static List<String> keys(List<SettingGroup> gs) {
        List<String> out = new ArrayList<>();
        for (SettingGroup g : gs) {
            out.add(g.key());
        }
        return out;
    }

    /**
     * 配置热改在有弹窗时延后（规格 6.4 第 7 步）：开着弹窗只记成待换，弹窗关了的那一帧再换；
     * 和配置要的相同不换；自己写配置引起的那次热重载什么都不做；对话框里选定（apply）清掉待换的。
     */
    @GameTest(template = EMPTY)
    public static void configThemeChangeWaitsForModals(GameTestHelper helper) {
        run(helper, () -> {
            UiThemeId before = Skins.requested();
            try {
                Skins.apply(UiThemeId.WORKSHOP);
                check(!Skins.offerFromConfig(UiThemeId.WORKSHOP, false) && Skins.pending() == null, "相同不换");
                check(!Skins.offerFromConfig(UiThemeId.CLASSIC, true), "开着弹窗不当场换");
                check(Skins.pending() == UiThemeId.CLASSIC && Skins.requested() == UiThemeId.WORKSHOP, "记成待换");
                check(!Skins.applyPending(true) && Skins.pending() == UiThemeId.CLASSIC, "弹窗还开着，继续等");
                check(Skins.applyPending(false), "弹窗关了换上、要重建");
                check(Skins.requested() == UiThemeId.CLASSIC && Skins.pending() == null, "换上了");
                check(!Skins.applyPending(false), "没有待换的");
                // 待换期间玩家又把配置改回去：清掉待换的
                Skins.offerFromConfig(UiThemeId.BOOK, true);
                check(Skins.pending() == UiThemeId.BOOK, "又记成待换");
                Skins.offerFromConfig(UiThemeId.CLASSIC, true);
                check(Skins.pending() == null && Skins.requested() == UiThemeId.CLASSIC, "改回当前的就不用换了");
                // 待换期间在对话框里选定了别的：以选定的为准
                Skins.offerFromConfig(UiThemeId.BOOK, true);
                check(Skins.apply(UiThemeId.WORKSHOP) && Skins.pending() == null, "选定的清掉待换");
                check(!Skins.offerFromConfig(UiThemeId.WORKSHOP, true), "自己写配置的那次热重载不动");
                check(Skins.offerFromConfig(UiThemeId.BOOK, false) && Skins.requested() == UiThemeId.BOOK,
                        "没弹窗当场换、要重建");
                check(Skins.requested() == UiThemeId.BOOK && Skins.current() == Skins.of(UiThemeId.BOOK), "换上图册");
            } finally {
                Skins.apply(before);
            }
        });
    }

    // ------------------------------------------------------------------ 工坊版式

    private static List<Float> widths() {
        List<Float> out = new ArrayList<>();
        for (int w = 427; w < 1920; w += 50) {
            out.add((float) w);
        }
        out.add(1920f);
        return out;
    }

    private static List<Float> heights() {
        List<Float> out = new ArrayList<>();
        for (int h = 240; h < 1080; h += 50) {
            out.add((float) h);
        }
        out.add(1080f);
        return out;
    }

    private static void sameAll(float w, float h, String what) {
        for (int flags = 0; flags < 16; flags++) {
            boolean detail = (flags & 1) != 0;
            boolean collapse = (flags & 2) != 0;
            boolean expanded = (flags & 4) != 0;
            boolean pro = (flags & 8) != 0;
            LibraryLayout want = oldCompute(w, h, detail, collapse, expanded);
            LibraryLayout got = WorkshopLayout.INSTANCE.compute(
                    new LayoutStrategy.Input(w, h, detail, collapse, expanded, pro));
            if (!want.equals(got)) {
                throw new GameTestAssertException(what + " " + w + "×" + h + " 详情=" + detail + " 折叠=" + collapse
                        + " 展开过=" + expanded + " 专业=" + pro + "：\n旧 " + want + "\n新 " + got);
            }
        }
    }

    /**
     * 工坊顶栏落点表：各槽宽高都大于 0、不互相压、不出顶栏；XS 没有新建 / 模式 / 排序；不传顶栏量时不排；
     * 导入一直在顶栏（带字的按钮或 16 的图标钮）；单栏详情时「返回列表」在详情头最左、名称从它右边 8 起。
     * 中文和英文两种字宽、筛选有没有条件都量；界面宽 320～427 之间（原版自动倍数下界面最窄 320）也扫，
     * 那里搜索和筛选可以让位。
     */
    @GameTest(template = EMPTY)
    public static void workshopTopBarSlots(GameTestHelper helper) {
        run(helper, () -> {
            List<Float> ws = new ArrayList<>(List.of(320f, 340f, 360f, 380f, 400f, 413.5f, 455f, 463.5f, 464f));
            ws.addAll(widths());
            // 有筛选条件时导入缩图标前后那一段（中文标题下约 476～488）逐个界面像素扫
            for (float w = 466f; w <= 500f; w += 0.5f) {
                ws.add(w);
            }
            for (LayoutStrategy.TopBar bar : List.of(new LayoutStrategy.TopBar(36f, 52f, 70f, 48f, 18f, 66f),
                    new LayoutStrategy.TopBar(36f, 52f, 70f, 48f, 36f, 66f),
                    new LayoutStrategy.TopBar(100f, 52f, 110f, 62f, 18f, 90f))) {
                for (float w : ws) {
                    for (float h : heights()) {
                        for (int flags = 0; flags < 2; flags++) {
                            boolean detail = flags == 1;
                            topBarCase(WorkshopLayout.INSTANCE.compute(
                                    new LayoutStrategy.Input(w, h, detail, false, false, false, bar)),
                                    WorkshopLayout.INSTANCE.compute(
                                    new LayoutStrategy.Input(w, h, detail, false, false, false)),
                                    bar, w >= 427f, detail, w + "×" + h + " 详情=" + detail + " 标题宽=" + bar.titleW() + "：");
                        }
                    }
                }
            }
            // 427×240、倍数 2 的实际字宽（标题 54、新建 48、模式 74、导入 48）：导入收成图标钮，在窗口内 x = 351（规格 1.4）
            LayoutStrategy.TopBar zh = new LayoutStrategy.TopBar(54f, 48f, 74f, 48f, 18f, 66f);
            LibraryLayout l427 = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(427f, 240f, false, false,
                    false, false, zh));
            Rect imp = l427.slot(Slot.IMPORT);
            check(imp.w() == 16f && imp.x() - l427.win().x() == 351f, "427×240 导入应是图标钮、窗口内 x 351：" + imp);
            // 960×540 地方够：导入是带字的按钮，排序也在顶栏
            LibraryLayout l960 = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(960f, 540f, false, false,
                    false, false, zh));
            check(l960.slot(Slot.IMPORT).w() == 48f && l960.has(Slot.SORT), "960×540 导入带字、排序在顶栏：" + l960.slots());
            LibraryLayout l960en = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(960f, 540f, false, false,
                    false, false, new LayoutStrategy.TopBar(100f, 52f, 110f, 62f, 36f, 90f)));
            check(l960en.slot(Slot.IMPORT).w() == 62f && l960en.has(Slot.SORT),
                    "960×540 英文导入按字宽 62、排序在顶栏：" + l960en.slots());
        });
    }

    private static void topBarCase(LibraryLayout l, LibraryLayout bare, LayoutStrategy.TopBar bar, boolean wide, boolean detail, String at) {
        if (!bare.slots().isEmpty()) {
            throw new GameTestAssertException(at + "不传顶栏量也排了顶栏");
        }
        boolean xs = l.bp() == Breakpoint.XS;
        Slot[] must = wide
                ? new Slot[]{Slot.CLOSE, Slot.MORE, Slot.IMPORT, Slot.TITLE, Slot.SEARCH, Slot.FILTER}
                : new Slot[]{Slot.CLOSE, Slot.MORE, Slot.IMPORT, Slot.TITLE};
        for (Slot s : must) {
            if (!l.has(s)) {
                throw new GameTestAssertException(at + "缺 " + s);
            }
        }
        if (xs == l.has(Slot.NEW) || xs == l.has(Slot.MODE) || xs && l.has(Slot.SORT)) {
            throw new GameTestAssertException(at + "新建 / 模式 / 排序的有无不对：" + l.slots());
        }
        boolean back = l.singleColumn() && detail;
        if (l.has(Slot.SORT) != l.has(Slot.SORT_DIR) || l.has(Slot.BACK) != back) {
            throw new GameTestAssertException(at + "排序方向 / 返回的有无不对：" + l.slots());
        }
        Rect imp = l.slot(Slot.IMPORT);
        boolean impIcon = imp.w() == 16f && imp.h() == 16f;
        if (!impIcon && (imp.w() < 48f || imp.h() != UiTheme.H_MD)) {
            throw new GameTestAssertException(at + "导入既不是图标钮也不是按钮：" + imp);
        }
        // 让位顺序：排序进菜单 → 筛选缩图标 → 导入缩图标 → 缩标题。后一步出现时前面几步都已做完
        boolean filterIcon = l.has(Slot.FILTER) && l.slot(Slot.FILTER).w() < WorkshopLayout.FILTER_W - 0.01f;
        if (l.has(Slot.SORT) && filterIcon) {
            throw new GameTestAssertException(at + "排序还在顶栏，筛选却缩成了图标：" + l.slots());
        }
        if (impIcon && (l.has(Slot.SORT) || l.has(Slot.FILTER) && !filterIcon)) {
            throw new GameTestAssertException(at + "导入缩成图标时排序 / 筛选没先让位：" + l.slots());
        }
        if (!xs && l.slot(Slot.TITLE).w() < WorkshopLayout.TITLE_LOGO_W + bar.titleW() + WorkshopLayout.TITLE_TAIL_W - 0.01f && !impIcon) {
            throw new GameTestAssertException(at + "导入还带字，标题却缩了：" + l.slots());
        }
        float gapMore = l.slot(Slot.MORE).x() - imp.right();
        if (Math.abs(gapMore - WorkshopLayout.BAR_GAP) > 0.01f) {
            throw new GameTestAssertException(at + "导入离「…」" + gapMore);
        }
        if (l.has(Slot.NEW) && Math.abs(imp.x() - l.slot(Slot.NEW).right()
                - WorkshopLayout.BAR_GAP) > 0.01f) {
            throw new GameTestAssertException(at + "导入离新建不对：" + l.slots());
        }
        if (back) {
            Rect bk = l.slot(Slot.BACK);
            Rect hd = l.header();
            boolean ok = bk.x() == l.detail().x() && bk.y() >= hd.y() && bk.bottom() <= hd.bottom() + 0.01f
                    && Math.abs(hd.x() - bk.right() - UiTheme.S4) < 0.01f
                    && Math.abs(hd.right() - l.detail().right()) < 0.01f
                    // 上下居中，往上取整
                    && bk.y() - hd.y() == (float) Math.floor((hd.h() - bk.h()) / 2f);
            if (!ok) {
                throw new GameTestAssertException(at + "返回列表 / 详情头不对：" + bk + " / " + hd);
            }
        } else if (!l.header().equals(bare.header())) {
            throw new GameTestAssertException(at + "没有返回列表时详情头不该动");
        }
        // 分类栏的两个落点不在顶栏：有分类栏时「新建分类」在栏底，没有时列表顶上是分类下拉（二者只有一个）
        Rect cat = l.categories();
        if (!cat.isEmpty()) {
            Rect nc = l.slot(Slot.NEW_CATEGORY);
            boolean ok = l.has(Slot.NEW_CATEGORY) && !l.has(Slot.CATEGORY_DROPDOWN) && nc.x() == cat.x() + 2f
                    && nc.bottom() == cat.bottom() - 2f && nc.h() == UiTheme.H_SM && nc.right() == cat.right() - 2f;
            if (!ok || l.list().x() != cat.right() + 8f) {
                throw new GameTestAssertException(at + "分类栏 / 新建分类不对：" + cat + " / " + nc + " / " + l.list());
            }
        } else if (l.listVisible()) {
            Rect dd = l.slot(Slot.CATEGORY_DROPDOWN);
            Rect li = l.list();
            boolean ok = !l.has(Slot.NEW_CATEGORY) && dd.x() == li.x() + 4f && dd.y() == li.y() + 4f
                    && dd.right() == li.right() - 4f && dd.h() == 18f;
            if (!ok) {
                throw new GameTestAssertException(at + "分类下拉不对：" + dd + " / " + li);
            }
        } else if (l.has(Slot.CATEGORY_DROPDOWN) || l.has(Slot.NEW_CATEGORY)) {
            throw new GameTestAssertException(at + "列表看不见时不该有分类落点：" + l.slots());
        }
        Rect tb = l.topBar();
        List<Slot> keys = new ArrayList<>(l.slots().keySet());
        keys.remove(Slot.BACK);
        keys.remove(Slot.CATEGORY_DROPDOWN);
        keys.remove(Slot.NEW_CATEGORY);
        for (int i = 0; i < keys.size(); i++) {
            Rect a = l.slot(keys.get(i));
            if (a.w() <= 0f || a.h() <= 0f) {
                throw new GameTestAssertException(at + keys.get(i) + " 宽高不大于 0：" + a);
            }
            if (a.x() < tb.x() - 0.01f || a.right() > tb.right() + 0.01f) {
                throw new GameTestAssertException(at + keys.get(i) + " 出了顶栏 " + a + " / " + tb);
            }
            for (int j = i + 1; j < keys.size(); j++) {
                Rect c = l.slot(keys.get(j));
                if (a.x() < c.right() - 0.01f && c.x() < a.right() - 0.01f) {
                    throw new GameTestAssertException(at + keys.get(i) + " 和 " + keys.get(j)
                            + " 横向重叠：" + a + " / " + c);
                }
            }
        }
    }

    /** 矮界面下弹窗（一排按钮）整框留在屏内：顶边不小于 0、底边不超过界面高，正文高不小于 0。 */
    @GameTest(template = EMPTY)
    public static void workshopDialogStaysOnScreen(GameTestHelper helper) {
        run(helper, () -> {
            for (float uiH = 100f; uiH <= 300f; uiH += 0.5f) {
                for (int s = 1; s <= 4; s++) {
                    for (float body : new float[]{0f, 40f, 400f}) {
                        DialogStrategy.Box b = WorkshopDialog.INSTANCE.compute(new DialogStrategy.Input(
                                427f, uiH, 460f, new float[]{60f, 60f}, iw -> body, s));
                        Rect p = b.panel();
                        if (p.y() < 0f || p.bottom() > uiH + 0.01f || b.body().h() < 0f) {
                            throw new GameTestAssertException("弹窗出屏 界面高=" + uiH + " s=" + s + " 正文=" + body
                                    + "：" + p + " 正文区 " + b.body());
                        }
                    }
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void workshopLayoutMatchesOldFormula(GameTestHelper helper) {
        run(helper, () -> {
            // 规定的网格：427×240 到 1920×1080 每 50 一档
            for (float w : widths()) {
                for (float h : heights()) {
                    sameAll(w, h, "网格");
                }
            }
            // 断点、边距、上限附近逐半像素扫（界面大小 = 帧缓冲 ÷ 倍数，会有 .5）
            float[] fixedH = {200f, 240f, 256f, 270f, 300f, 336f, 340f, 352f, 353f, 360f, 432f, 433f, 540f, 700f,
                    720f, 1080f, 1440f};
            for (float w = 300f; w <= 1300f; w += 0.5f) {
                for (float h : fixedH) {
                    sameAll(w, h, "宽度扫");
                }
            }
            float[] fixedW = {360f, 400f, 427f, 455f, 480f, 600f, 640f, 720f, 854f, 920f, 960f, 1124f, 1280f, 1920f,
                    2560f};
            for (float h = 150f; h <= 900f; h += 0.5f) {
                for (float w : fixedW) {
                    sameAll(w, h, "高度扫");
                }
            }
            // 极端尺寸
            float[][] odd = {{1f, 1f}, {50f, 30f}, {3000f, 2000f}, {3840f, 2160f}, {360f, 640f}, {640f, 1600f}};
            for (float[] s : odd) {
                sameAll(s[0], s[1], "极端");
            }
        });
    }

    /** 窗口左上落在整数界面像素上（奇数界面尺寸居中时往左上偏），倍数 1 时不落半个物理像素。 */
    @GameTest(template = EMPTY)
    public static void workshopWindowOnWholePixels(GameTestHelper helper) {
        run(helper, () -> {
            for (float w = 300f; w <= 2000f; w += 0.5f) {
                for (float h : new float[]{240f, 241f, 270.5f, 767f, 1080f}) {
                    Rect win = WorkshopLayout.compute(w, h, false, false, false).win();
                    check(win.x() == Math.floor(win.x()) && win.y() == Math.floor(win.y()),
                            "窗口左上不是整数 " + w + "×" + h + " → " + win);
                    check(win.x() >= 0f && win.y() >= 0f, "窗口出界 " + w + "×" + h);
                }
            }
            Rect odd = WorkshopLayout.compute(1365f, 767f, false, false, false).win();
            check(odd.x() == 132f && odd.y() == 43f, "1365×767 应在 (132, 43)：" + odd);
        });
    }

    // 换主题前 LibraryLayout.compute 的原样拷贝，工坊版式要和它在所有尺寸上逐项相等；
    // 以后有意改工坊版式（比如窄窗口断点）时，这份跟着改，并在提交里写明改了哪里。
    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static LibraryLayout oldCompute(float uiW, float uiH, boolean xsDetail, boolean collapsePreview,
                                            boolean userExpanded) {
        float margin = uiW < 480 ? 4 : uiW < 720 ? 8 : 12;
        float ww = Math.min(uiW - 2 * margin, 1100f);
        float wh = Math.min(uiH - 2 * margin, 680f);
        // 窗口左上取整（奇数界面尺寸居中落半像素），旧公式跟着改
        Rect win = new Rect((float) Math.floor((uiW - ww) / 2f), (float) Math.floor((uiH - wh) / 2f), ww, wh);
        float pad0 = 8f;
        Rect probe = new Rect(win.x() + pad0, win.y() + pad0, ww - 2 * pad0, wh - 2 * pad0);
        // 单栏断点从 XS（内宽 < 380）提到按 8 内缩的内宽 < 440（规格 11.1 第 6 条），旧公式跟着改
        boolean single = probe.w() < 440f;
        Breakpoint bp = LayoutMath.breakpoint(probe.w(), probe.h());
        float pad = bp == Breakpoint.XS ? 6f : 8f;
        Rect inner = new Rect(win.x() + pad, win.y() + pad, ww - 2 * pad, wh - 2 * pad);
        bp = LayoutMath.breakpoint(inner.w(), inner.h());
        boolean compact = LayoutMath.compact(inner.h(), bp);
        float barH = compact ? 22f : 28f;
        Rect topBar = new Rect(inner.x(), win.y(), inner.w(), barH + (inner.y() - win.y()));
        float bodyY = win.y() + barH + pad;
        Rect body = new Rect(inner.x(), bodyY, inner.w(), inner.bottom() - bodyY);
        float gap = 8f;
        // 分类栏：LG 在列表左边单开 112 的分类栏（内宽 >= 1000 时 128，列表 200 → 240），旧公式跟着改
        boolean wide = inner.w() >= 1000f;
        float catW = !single && bp == Breakpoint.LG ? (wide ? 128f : 112f) : 0f;
        float listW = single ? body.w() : switch (bp) {
            case XS -> body.w();
            case SM -> clamp((float) Math.floor(0.40f * inner.w()), 150, 190);
            case MD -> clamp((float) Math.floor(0.32f * inner.w()), 190, 240);
            case LG -> wide ? 240f : 200f;
        };
        boolean listVisible = !single || !xsDetail;
        boolean detailVisible = !single || xsDetail;
        Rect categories = catW > 0f ? new Rect(body.x(), body.y(), catW, body.h()) : Rect.EMPTY;
        float listX = body.x() + (catW > 0f ? catW + gap : 0f);
        Rect list = listVisible ? new Rect(listX, body.y(), listW, body.h()) : Rect.EMPTY;
        float detailX = listX + listW + gap;
        Rect detail = single ? (xsDetail ? body : Rect.EMPTY)
                : new Rect(detailX, body.y(), body.right() - detailX, body.h());
        float headerH = compact ? 26f : 32f;
        Rect header = new Rect(detail.x(), detail.y() + 4f, detail.w(), headerH);
        float contentY = header.bottom() + 4f;
        float contentH = detail.bottom() - contentY;
        Rect preview;
        Rect summary = Rect.EMPTY;
        Rect params;
        Rect apply;
        boolean side = bp == Breakpoint.LG;
        boolean collapsed = false;
        if (side) {
            // 有了分类栏以后参数栏宽取整（预览和参数的分界落在整界面像素），旧公式跟着改
            float paramsW = clamp((float) Math.floor(0.34f * inner.w()), 300, 380);
            float previewW = detail.w() - paramsW - gap;
            float previewH = contentH - 50f - gap;
            preview = new Rect(detail.x(), contentY, previewW, previewH);
            summary = new Rect(detail.x(), preview.bottom() + gap, previewW, 50f);
            params = new Rect(preview.right() + gap, contentY, paramsW, contentH - 24f);
            apply = new Rect(params.x(), params.bottom(), paramsW, 24f);
        } else {
            float ph;
            if (bp == Breakpoint.XS) {
                ph = clamp(0.38f * uiH, 80, 160);
            } else {
                ph = clamp(0.42f * contentH, 96, 280);
                boolean autoCollapse = (bp == Breakpoint.MD || bp == Breakpoint.SM) && detail.h() < 260
                        && !userExpanded;
                collapsed = collapsePreview || autoCollapse;
            }
            if (collapsed) {
                ph = 22f;
            }
            preview = new Rect(detail.x(), contentY, detail.w(), ph);
            float py = preview.bottom() + 6f;
            params = new Rect(detail.x(), py, detail.w(), detail.bottom() - py - 24f);
            apply = new Rect(detail.x(), params.bottom(), detail.w(), 24f);
        }
        return LibraryLayout.builder().win(win).inner(inner).bp(bp).compact(compact).topBar(topBar).body(body)
                .categories(categories).list(list).detail(detail).header(header).preview(preview).summary(summary).params(params)
                .applyBar(apply).sideBySide(side).previewCollapsed(collapsed).listVisible(listVisible)
                .detailVisible(detailVisible).singleColumn(single).build();
    }

    // ================================================================ 弹窗版式

    @GameTest(template = EMPTY)
    public static void workshopDialogMatchesOldFormula(GameTestHelper helper) {
        run(helper, () -> {
            float[][] buttonSets = {{}, {30f}, {60f, 80f}, {20f, 20f}, {70f, 90f, 110f}, {120f, 140f, 160f, 180f},
                    {300f, 300f}, {48f, 47.5f, 48.5f}};
            float[] prefs = {200f, 240f, 260f, 300f, 360f, 420f};
            float[] bodies = {0f, 14f, 60f, 180f, 400f, 2000f};
            float[][] sizes = {{427f, 240f}, {426.5f, 239.5f}, {480f, 270f}, {640f, 360f}, {854f, 480f},
                    {960f, 540f}, {1920f, 1080f}, {200f, 150f}, {100f, 80f}, {284.5f, 160f}};
            int count = 0;
            for (float[] sz : sizes) {
                for (int s = 1; s <= 4; s++) {
                    for (float[] bs : buttonSets) {
                        for (float pref : prefs) {
                            for (float body : bodies) {
                                // 正文高随内容宽变：宽越窄字折得越多
                                float base = body;
                                DialogStrategy.Box got = WorkshopDialog.INSTANCE.compute(new DialogStrategy.Input(
                                        sz[0], sz[1], pref, bs, iw -> base + (base > 0 ? 6000.0 / Math.max(1.0, iw) : 0),
                                        s));
                                DialogStrategy.Box want = oldDialog(sz[0], sz[1], pref, bs,
                                        iw -> base + (base > 0 ? 6000.0 / Math.max(1.0, iw) : 0), s);
                                if (!got.equals(want)) {
                                    throw new GameTestAssertException("弹窗版式和旧公式不一致 " + sz[0] + "×" + sz[1]
                                            + " s=" + s + " 按钮=" + java.util.Arrays.toString(bs) + " 想要宽=" + pref
                                            + " 正文=" + body + "；新 " + got + "；旧 " + want);
                                }
                                count++;
                            }
                        }
                    }
                }
            }
            check(count > 1000, "弹窗版式对照的组合太少：" + count);
        });
    }

    // 换主题前 SwModal.layout 的拷贝（工坊取值写成字面量：内边距 S5 / S4、标题栏 28、底栏 34、按钮高 H_MD、
    // 按钮至少 48 宽、关闭钮 16 离右边 4、标题右边留 28、滚动区多 4）。
    // 有意改过一处：矮界面下正文不再保底 24、外框顶边不低于 0（原来会把标题栏和按钮顶出屏幕），只影响界面高
    // 不够放下标题栏 + 底栏 + 内边距 + 24 的情况。
    private static DialogStrategy.Box oldDialog(float uiW, float uiH, float preferredWidth, float[] wants,
                                                java.util.function.DoubleUnaryOperator bodyOf, int s) {
        float padX = UiTheme.S5;
        float padY = UiTheme.S4;
        float headerH = 28f;
        float btnH = UiTheme.H_MD;
        int n = wants.length;
        float total = 0f;
        for (float bw : wants) {
            total += Math.max(48f, bw);
        }
        total += UiTheme.S3 * Math.max(0, n - 1);
        float w = Math.min(Math.max(preferredWidth, total + 2f * padX), uiW - 16f);
        float innerW = w - 2f * padX;
        boolean stacked = n > 0 && total > innerW;
        float footer = n == 0 ? 0f
                : stacked ? n * (btnH + UiTheme.S2) - UiTheme.S2 + 2f * UiTheme.S3 : 34f;
        float bodyH = (float) bodyOf.applyAsDouble(innerW);
        float maxBody = Math.max(0f, uiH - 16f - headerH - footer - 2f * padY);
        float shownBody = Math.min(bodyH, maxBody);
        float h = headerH + 2f * padY + shownBody + footer;
        float pw = w;
        float ph = h;
        float px = LayoutMath.snap((uiW - w) / 2f, s);
        float py = Math.max(0f, LayoutMath.snap((uiH - h) / 2f, s));
        Rect close = new Rect(px + pw - 4f - 16f, py + (headerH - 16f) / 2f, 16f, 16f);
        Rect scroll = new Rect(px + padX, py + headerH + padY, innerW + 4f, shownBody);
        Rect[] bounds = new Rect[n];
        if (stacked) {
            float by = py + ph - footer + UiTheme.S3;
            for (int i = n - 1; i >= 0; i--) {
                bounds[i] = new Rect(px + padX, by, innerW, btnH);
                by += btnH + UiTheme.S2;
            }
        } else {
            float bx = px + pw - padX;
            float by = py + ph - footer + (footer - btnH) / 2f;
            for (int i = n - 1; i >= 0; i--) {
                float bw = Math.max(48f, wants[i]);
                bx -= bw;
                bounds[i] = new Rect(bx, by, bw, btnH);
                bx -= UiTheme.S3;
            }
        }
        // 旧画法：外框 (px, py, pw, ph)；底栏从 ph − footer 起（有按钮才画）；标题栏 (px, py, pw, 28)；
        // 标题字从 px + padX 起、可用宽 pw − padX − 28，在标题栏里竖直居中
        return new DialogStrategy.Box(new Rect(px, py, pw, ph), new Rect(px, py, pw, headerH),
                new Rect(px + padX, py, pw - padX - 28f, headerH), false, scroll,
                n == 0 ? Rect.EMPTY : new Rect(px, py + ph - footer, pw, footer), close, List.of(bounds));
    }
}
