package pers.roinflam.structworkshop.data;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 分类键的规矩（设计 15.2），纯函数，服务端和客户端共用。
 *
 * <p>{@code meta.category} 里放的是分类键：{@code ""} 是未分类；{@code @} 加小写字母、数字、下划线是自带分类，
 * 认得的只有 {@link #PRESETS} 五个；其余是自建分类，键就是名字本身。
 */
public final class CategoryKeys {
    /** 分类键最长的字符数（和 {@code meta.category} 的长度上限一致）。 */
    public static final int MAX_LEN = 32;
    /** 分类表里最多放这么多个自建分类。 */
    public static final int MAX_CUSTOM = 256;
    /** 自带分类，顺序就是显示顺序。 */
    public static final List<String> PRESETS = List.of("@house", "@ruin", "@dungeon", "@tower", "@decor");

    private static final Pattern PRESET = Pattern.compile("@[a-z0-9_]{1,31}");

    private CategoryKeys() {
    }

    /**
     * 自建分类名去掉首尾空白后的样子；不合规时为空。合规要求：1～32 个字符，不以 {@code @} 开头，
     * 不含英文双引号（命令里的 {@code category:"x y"} 没有转义）、{@code §}（会被当成格式码）、控制字符和看不见的格式字符（见 {@link #invisible}）。
     */
    public static Optional<String> normalize(String s) {
        if (s == null) {
            return Optional.empty();
        }
        String t = s.strip();
        if (t.isEmpty() || t.length() > MAX_LEN || t.startsWith("@")) {
            return Optional.empty();
        }
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '"' || c == '§' || Character.isISOControl(c) || invisible(c)) {
                return Optional.empty();
            }
        }
        return Optional.of(t);
    }

    /**
     * 看不见、却会改变显示的字符：零宽空格、方向控制符这类格式字符（Cf），以及行、段分隔符。
     * 名字里带了它们，看起来同名的两个分类判不出重名，方向控制符还会把界面上的字倒过来画。
     */
    private static boolean invisible(char c) {
        int t = Character.getType(c);
        return t == Character.FORMAT || t == Character.LINE_SEPARATOR || t == Character.PARAGRAPH_SEPARATOR;
    }

    /** 两个自建名算不算同名（新建、改名时判重用，不分大小写）。 */
    public static boolean same(String a, String b) {
        return a.equalsIgnoreCase(b);
    }

    /**
     * 是不是自带分类的键（{@code @} 加 1～31 个小写字母、数字、下划线），包括本版本不认识的。
     * 旧版本不限制分类名，像 {@code @Home} 这样不合这个写法的旧名字不算自带分类，按自建名处理。
     */
    public static boolean isPreset(String k) {
        return PRESET.matcher(k).matches();
    }

    /** 是不是本版本认得的五个自带分类之一。 */
    public static boolean knownPreset(String k) {
        return PRESETS.contains(k);
    }

    /** 合规的自建名：去掉首尾空白后不变，而且符合 {@link #normalize} 的要求。只有这种名字能进分类表。 */
    public static boolean isCustom(String k) {
        return normalize(k).filter(k::equals).isPresent();
    }

    /**
     * 界面上归到哪一类：本版本不认识的自带分类键归到未分类，其余原样。只影响显示、筛选、计数，
     * 文件里的值不动。
     */
    public static String shown(String k) {
        return isPreset(k) && !knownPreset(k) ? "" : k;
    }

    /**
     * 读文件时该不该警告：不是未分类、不是自带分类的键，又不是合规的自建名（旧版本写下的带首尾空格、
     * 带英文双引号或以 {@code @} 开头的旧名字）。
     */
    public static boolean storedLooksWrong(String k) {
        return !k.isEmpty() && !isPreset(k) && !isCustom(k);
    }

    /** 新写进结构的分类键是否可以接受：未分类、认得的自带分类，或合规的自建名。 */
    public static boolean acceptable(String k) {
        return k.isEmpty() || knownPreset(k) || isCustom(k);
    }

    /**
     * 把外面传进来的分类（移动到分类、保存表单、命令）换成要写进结构的键：只有空白算未分类，
     * 认得的自带分类原样，自建名去掉首尾空白；不合规时为空。
     */
    public static Optional<String> valueOf(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String t = raw.strip();
        if (t.isEmpty()) {
            return Optional.of("");
        }
        if (knownPreset(t)) {
            return Optional.of(t);
        }
        return normalize(t);
    }

    /** 自带分类显示名的语言键（不带模组前缀）。 */
    public static String presetLangKey(String k) {
        return "category.preset." + k.substring(1);
    }
}
