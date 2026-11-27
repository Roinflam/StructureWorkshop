package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.TextStyle;

/**
 * 文字绘制与度量（设计 10.4 字级）。坐标和宽度都是界面像素。
 *
 * <p>MC 字体是 NEAREST 采样的位图，只有「一个字体像素正好是整数个物理像素」时才不发虚。字级决定这个整数 k
 * （由当前主题定，工坊是 {@link LayoutMath#textScale}），画的时候 pose 再缩放 k / s，起点按当前 pose 的 m30 / m31
 * 对齐到物理像素。默认不加阴影，要阴影用带 {@link TextStyle} 的重载（阴影偏移 1 个字体像素，画出来右边、下边
 * 各多占 1 个字体像素，{@link #width} 不算它，和原版一样）；alpha 低于 4 的字直接跳过（原版 Font 会把这种颜色当成不透明）。
 */
public final class UiText {
    private UiText() {
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    /** 一个字体像素合多少界面像素：k / s。 */
    private static float unit(TextRole role) {
        int s = UiCanvas.current().s();
        return Skins.current().textScale(role, s) / (float) s;
    }

    /** 一个字体像素合多少界面像素（输入框按鼠标位置找字符时用）。 */
    static float fontUnit(TextRole role) {
        return unit(role);
    }

    /** 宽度 fontPx 个字体像素里能放下 text 的前几个字符（按字符边界，不拆补充平面字符）。 */
    static int indexAtWidth(String text, float widthUi, TextRole role) {
        float u = unit(role);
        // 落在一个字的右半边就算到它后面
        String s = text;
        int best = 0;
        float acc = 0f;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int n = Character.charCount(cp);
            float cw = font().width(s.substring(i, i + n)) * u;
            if (acc + cw / 2f > widthUi) {
                return best;
            }
            acc += cw;
            i += n;
            best = i;
        }
        return best;
    }

    public static void draw(GuiGraphics g, Component text, float x, float y, TextRole role, int argb) {
        draw(g, text.getVisualOrderText(), x, y, role, argb);
    }

    /** 画一行已经排好版的字（{@link #wrap} / {@link #ellipsize} 的结果）。 */
    public static void draw(GuiGraphics g, FormattedCharSequence text, float x, float y, TextRole role, int argb) {
        drawRaw(g, text, x, y, role, Opacity.apply(argb), false);
    }

    /** 按主题给的字样画（颜色 + 阴影开关）。 */
    public static void draw(GuiGraphics g, Component text, float x, float y, TextRole role, TextStyle style) {
        draw(g, text.getVisualOrderText(), x, y, role, style);
    }

    public static void draw(GuiGraphics g, FormattedCharSequence text, float x, float y, TextRole role,
                            TextStyle style) {
        drawRaw(g, text, x, y, role, Opacity.apply(style.color()), style.shadow());
    }

    public static void drawCentered(GuiGraphics g, Component text, float cx, float y, TextRole role, int argb) {
        FormattedCharSequence seq = text.getVisualOrderText();
        draw(g, seq, cx - width(seq, role) / 2f, y, role, argb);
    }

    /** 超出 maxWidth 时用省略号截断；返回实际占用的宽度。 */
    public static float drawEllipsized(GuiGraphics g, Component text, float x, float y, float maxWidth, TextRole role,
                                       int argb) {
        FormattedCharSequence seq = ellipsize(text, maxWidth, role);
        draw(g, seq, x, y, role, argb);
        return width(seq, role);
    }

    /** 放得下就原样返回，放不下截到能放下为止并接上省略号；连省略号都放不下时返回空行。 */
    public static FormattedCharSequence ellipsize(Component text, float maxWidth, TextRole role) {
        float u = unit(role);
        Font font = font();
        int avail = (int) Math.floor(Math.max(0f, maxWidth) / u + 1e-3f);
        if (font.width(text) <= avail) {
            return text.getVisualOrderText();
        }
        int dots = font.width(CommonComponents.ELLIPSIS);
        if (avail < dots) {
            return FormattedCharSequence.EMPTY;
        }
        FormattedText cut = font.substrByWidth(text, avail - dots);
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, CommonComponents.ELLIPSIS));
    }

    public static float width(Component text, TextRole role) {
        return font().width(text) * unit(role);
    }

    public static float width(FormattedCharSequence text, TextRole role) {
        return font().width(text) * unit(role);
    }

    /** 纯文本的宽度。 */
    public static float width(String text, TextRole role) {
        return font().width(text) * unit(role);
    }

    public static float lineHeight(TextRole role) {
        return font().lineHeight * unit(role);
    }

    /**
     * 字形本身的高度（不含行距，约 8 个字体像素）；把一行字竖直居中放进高 h 的框里：
     * {@code y = top + (h - glyphHeight) / 2}。
     */
    public static float glyphHeight(TextRole role) {
        return 8f * unit(role);
    }

    /** 一行字在 [top, top + h] 里竖直居中时的 y（对齐到物理像素）。 */
    public static float centerY(float top, float h, TextRole role) {
        return LayoutMath.snap(top + (h - glyphHeight(role)) / 2f, UiCanvas.current().s());
    }

    public static List<FormattedCharSequence> wrap(Component text, float maxWidth, TextRole role) {
        int fontPx = Math.max(1, (int) (maxWidth / unit(role)));
        return wrapCjk(font(), text, fontPx);
    }

    private static final Map<String, List<FormattedCharSequence>> BALANCED = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<FormattedCharSequence>> eldest) {
            return size() > 64;
        }
    };

    /** 换主题时清掉折行缓存（键里没有主题，字级换了会对不上）。 */
    public static void clearCaches() {
        BALANCED.clear();
    }

    /**
     * 均衡折行（同 CSS text-wrap: balance）：行数和普通折行一样，但取能保持这个行数的最窄宽度，
     * 各行差不多长，最后一行不会只剩一两个字。一段提示文字每帧都画，结果按（文字、字号、宽度）缓存。
     */
    public static List<FormattedCharSequence> wrapBalanced(Component text, float maxWidth, TextRole role) {
        int fontPx = Math.max(1, (int) (maxWidth / unit(role)));
        String key = role.ordinal() + "|" + fontPx + "|" + text.getString();
        List<FormattedCharSequence> hit = BALANCED.get(key);
        if (hit != null) {
            return hit;
        }
        Font f = font();
        int px = LayoutMath.balancedWidth(fontPx, w -> wrapCjk(f, text, w).size());
        List<FormattedCharSequence> out = wrapCjk(f, text, px);
        BALANCED.put(key, out);
        return out;
    }

    /**
     * 按字体像素宽度折行。原版 {@code Font.split} 只在空格处断行，一句中文里夹着「512 格」这种空格时，
     * 会在空格那里早早断开、行尾空出一大截。这里中文字之间、中文和数字 / 字母之间都可以断，
     * 连续的字母数字（英文单词、数字）不拆开，行首不放逗号句号右括号这类标点（挤回上一行）。
     */
    static List<FormattedCharSequence> wrapCjk(Font font, FormattedText text, int maxPx) {
        List<String> parts = new ArrayList<>();
        List<Style> styles = new ArrayList<>();
        text.visit((style, str) -> {
            if (!str.isEmpty()) {
                parts.add(str);
                styles.add(style);
            }
            return Optional.empty();
        }, Style.EMPTY);
        StringBuilder all = new StringBuilder();
        List<Integer> runStart = new ArrayList<>();
        for (String p : parts) {
            runStart.add(all.length());
            all.append(p);
        }
        String str = all.toString();
        int n = str.length();
        float[] w = new float[n];
        for (int i = 0, r = 0; i < n; i++) {
            while (r + 1 < runStart.size() && runStart.get(r + 1) <= i) {
                r++;
            }
            char c = str.charAt(i);
            if (Character.isLowSurrogate(c) && i > 0) {
                continue;
            }
            int cp = str.codePointAt(i);
            w[i] = font.getSplitter().stringWidth(FormattedText.of(new String(Character.toChars(cp)), styles.get(r)));
        }
        List<int[]> ranges = new ArrayList<>();
        int start = 0;
        while (start < n) {
            float acc = 0f;
            int lastBreak = -1;
            int i = start;
            int end = n;
            int next = n;
            while (i < n) {
                char c = str.charAt(i);
                if (c == '\n') {
                    end = i;
                    next = i + 1;
                    break;
                }
                if (i > start && canBreakBefore(str, i)) {
                    lastBreak = i;
                }
                if (acc + w[i] > maxPx && i > start) {
                    int at = lastBreak > start ? lastBreak : i;
                    // 行首不放收尾标点：把它挤回这一行
                    while (at < n && closing(str.charAt(at))) {
                        at++;
                    }
                    end = at;
                    next = at;
                    break;
                }
                acc += w[i];
                i++;
            }
            int e = end;
            while (e > start && str.charAt(e - 1) == ' ') {
                e--;
            }
            ranges.add(new int[]{start, e, next == end ? 1 : 0});
            start = next;
            while (start < n && str.charAt(start) == ' ') {
                start++;
            }
            if (next == n && end == n) {
                break;
            }
        }
        avoidOrphan(str, ranges);
        List<FormattedCharSequence> out = new ArrayList<>();
        for (int[] r : ranges) {
            out.add(slice(str, runStart, styles, r[0], r[1]));
        }
        if (out.isEmpty()) {
            out.add(FormattedCharSequence.EMPTY);
        }
        return out;
    }

    private static FormattedCharSequence slice(String str, List<Integer> runStart, List<Style> styles, int from, int to) {
        List<FormattedText> pieces = new ArrayList<>();
        for (int r = 0; r < runStart.size(); r++) {
            int rs = runStart.get(r);
            int re = r + 1 < runStart.size() ? runStart.get(r + 1) : str.length();
            int a = Math.max(rs, from);
            int b = Math.min(re, to);
            if (a < b) {
                pieces.add(FormattedText.of(str.substring(a, b), styles.get(r)));
            }
        }
        return Language.getInstance().getVisualOrder(FormattedText.composite(pieces));
    }

    /**
     * 最后一行只剩一个汉字（后面可带收尾标点）时，从上一行末尾挪一个字下来，避免「复。」这种孤字。
     * 上一行是遇到换行符断开的、或挪完只剩一个字的不动；挪下来的字必须能放在行首。
     */
    private static void avoidOrphan(String str, List<int[]> ranges) {
        if (ranges.size() < 2) {
            return;
        }
        int[] last = ranges.get(ranges.size() - 1);
        int[] prev = ranges.get(ranges.size() - 2);
        int core = last[1];
        while (core > last[0] && closing(str.charAt(core - 1))) {
            core--;
        }
        int at = prev[1] - 1;
        if (core - last[0] != 1 || !wide(str.charAt(last[0])) || prev[2] == 0 || last[0] != prev[1]
                || at - prev[0] < 2 || !canBreakBefore(str, at)) {
            return;
        }
        prev[1] = at;
        last[0] = at;
    }

    /** 第 i 个字符前面能不能断行。 */
    private static boolean canBreakBefore(String s, int i) {
        char prev = s.charAt(i - 1);
        char cur = s.charAt(i);
        if (Character.isLowSurrogate(cur)) {
            return false;
        }
        if (cur == ' ' || prev == ' ') {
            return true;
        }
        if (closing(cur) || opening(prev)) {
            return false;
        }
        return wide(prev) || wide(cur);
    }

    private static boolean wide(char c) {
        Character.UnicodeBlock b = Character.UnicodeBlock.of(c);
        return b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || b == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                || b == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || b == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || b == Character.UnicodeBlock.HIRAGANA
                || b == Character.UnicodeBlock.KATAKANA
                || b == Character.UnicodeBlock.HANGUL_SYLLABLES
                || b == Character.UnicodeBlock.GENERAL_PUNCTUATION;
    }

    private static boolean closing(char c) {
        return "，。、；：！？）」』】》〉…·％,.;:!?)%".indexOf(c) >= 0;
    }

    private static boolean opening(char c) {
        return "（「『【《〈(".indexOf(c) >= 0;
    }

    public static void drawLines(GuiGraphics g, List<FormattedCharSequence> lines, float x, float y, TextRole role,
                                 int argb) {
        float lh = lineHeight(role);
        for (int i = 0; i < lines.size(); i++) {
            draw(g, lines.get(i), x, y + i * lh, role, argb);
        }
    }

    /** 颜色已经乘过整体不透明度时用（UiBatch 回放登记的字走这里）。 */
    static void drawRaw(GuiGraphics g, FormattedCharSequence text, float x, float y, TextRole role, int argb,
                        boolean shadow) {
        if ((argb >>> 24) < 4) {
            return;
        }
        UiCanvas cv = UiCanvas.current();
        float u = unit(role);
        PoseStack pose = g.pose();
        Matrix4f m = pose.last().pose();
        double gs = cv.guiScale();
        float sx = snapAbs(x, m.m00(), m.m30(), gs);
        float sy = snapAbs(y, m.m11(), m.m31(), gs);
        pose.pushPose();
        pose.translate(sx, sy, 0f);
        pose.scale(u, u, 1f);
        // 坐标已经平移进 pose，用整数重载：浮点重载是 Forge 补的
        g.drawString(font(), text, 0, 0, argb, shadow);
        pose.popPose();
    }

    /** 按 pose 的缩放和平移把界面坐标 v 换成物理像素、取整，再换回来。 */
    private static float snapAbs(float v, float scale, float translate, double guiScale) {
        if (Math.abs(scale) < 1e-6f) {
            return v;
        }
        double phys = (scale * v + translate) * guiScale;
        double r = Math.round(phys);
        return (float) ((r / guiScale - translate) / scale);
    }
}
