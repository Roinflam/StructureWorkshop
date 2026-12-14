package pers.roinflam.structworkshop.data;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

// 纯函数，服务端和客户端共用。
// meta.category 里放的是分类键：""是未分类，@ 加小写字母、数字、下划线是自带分类（认得的只有 PRESETS 五个），其余是自建分类，键就是名字本身。
public final class CategoryKeys {
    public static final int MAX_LEN = 32;
    public static final int MAX_CUSTOM = 256;
    public static final List<String> PRESETS = List.of("@house", "@ruin", "@dungeon", "@tower", "@decor");

    private static final Pattern PRESET = Pattern.compile("@[a-z0-9_]{1,31}");

    private CategoryKeys() {
    }

    // 不含英文双引号（命令里的 category:"x y" 没有转义）、§（会被当成格式码）、控制字符和看不见的格式字符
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

    // 名字里带了零宽空格、方向控制符这类格式字符，看起来同名的两个分类判不出重名，方向控制符还会把界面上的字倒过来画
    private static boolean invisible(char c) {
        int t = Character.getType(c);
        return t == Character.FORMAT || t == Character.LINE_SEPARATOR || t == Character.PARAGRAPH_SEPARATOR;
    }

    public static boolean same(String a, String b) {
        return a.equalsIgnoreCase(b);
    }

    // 旧版本不限制分类名，像 @Home 这样不合这个写法的旧名字不算自带分类，按自建名处理
    public static boolean isPreset(String k) {
        return PRESET.matcher(k).matches();
    }

    public static boolean knownPreset(String k) {
        return PRESETS.contains(k);
    }

    public static boolean isCustom(String k) {
        return normalize(k).filter(k::equals).isPresent();
    }

    // 只影响显示、筛选、计数，文件里的值不动
    public static String shown(String k) {
        return isPreset(k) && !knownPreset(k) ? "" : k;
    }

    // 旧版本写下的带首尾空格、带英文双引号或以 @ 开头的旧名字要警告
    public static boolean storedLooksWrong(String k) {
        return !k.isEmpty() && !isPreset(k) && !isCustom(k);
    }

    public static boolean acceptable(String k) {
        return k.isEmpty() || knownPreset(k) || isCustom(k);
    }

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

    public static String presetLangKey(String k) {
        return "category.preset." + k.substring(1);
    }
}
