package pers.roinflam.structworkshop.library;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import pers.roinflam.structworkshop.core.SwIds;

public final class Ids {
    public static final Pattern TRASH_KEY = Pattern.compile("(\\d{8}-\\d{6})_([a-z0-9_.-]{0,63}[a-z0-9_-])");
    public static final Pattern HASH = Pattern.compile("[0-9a-f]{16}");
    private static final Pattern NUMBERED = Pattern.compile("structure_(\\d+)");

    private Ids() {
    }

    public static boolean valid(String id) {
        return SwIds.validId(id);
    }

    // 中文名会变成一串下划线，所以全是下划线时退回 "structure"，调用方再加哈希去重
    public static String sanitize(String base) {
        String lower = base.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            sb.append(allowed(c) ? c : '_');
        }
        String s = sb.length() > 64 ? sb.substring(0, 64) : sb.toString();
        s = stripTrailingDots(avoidDevice(stripTrailingDots(s)));
        return s.isEmpty() || s.chars().allMatch(c -> c == '_') ? "structure" : s;
    }

    // 去完是空的返回空串，调用方改用递增编号（结构名几乎都是中文）
    public static String slug(String name) {
        StringBuilder sb = new StringBuilder();
        for (char c : name.trim().toCharArray()) {
            if (c >= 'A' && c <= 'Z') {
                sb.append((char) (c - 'A' + 'a'));
            } else if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
                sb.append(c);
            } else if (c == ' ') {
                sb.append('_');
            }
        }
        String s = sb.toString().replaceAll("_+", "_");
        while (s.startsWith("_")) {
            s = s.substring(1);
        }
        if (s.length() > 64) {
            s = s.substring(0, 64);
        }
        while (s.endsWith("_") || s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return stripTrailingDots(avoidDevice(s));
    }

    private static String avoidDevice(String s) {
        if (s.isEmpty() || !SwIds.windowsDevice(s)) {
            return s;
        }
        int dot = s.indexOf('.');
        String out = dot < 0 ? s + "_" : s.substring(0, dot) + "_" + s.substring(dot);
        return out.length() > 64 ? out.substring(0, 64) : out;
    }

    private static String stripTrailingDots(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '.') {
            end--;
        }
        return s.substring(0, end);
    }

    private static boolean allowed(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-';
    }

    public static String nameKey(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    public static String nextNumbered(Set<String> used) {
        for (int n = 1; ; n++) {
            String id = String.format(Locale.ROOT, "structure_%03d", n);
            if (!used.contains(id)) {
                return id;
            }
        }
    }

    public static String suggest(String taken, Set<String> used) {
        if (NUMBERED.matcher(taken).matches()) {
            return nextNumbered(used);
        }
        for (int n = 2; ; n++) {
            String suffix = "_" + n;
            String base = taken.length() + suffix.length() > 64 ? taken.substring(0, 64 - suffix.length()) : taken;
            String id = base + suffix;
            if (!used.contains(id)) {
                return id;
            }
        }
    }

    // 低 16 位的 FNV-1a
    public static String shortHash(String s) {
        int h = 0x811C9DC5;
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xff);
            h *= 0x01000193;
        }
        return String.format(Locale.ROOT, "%04x", h & 0xffff);
    }

    public static String trashKeyId(String key) {
        Matcher m = TRASH_KEY.matcher(key);
        return m.matches() ? m.group(2) : null;
    }
}
