package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.EntrySummary;

/**
 * 保存框里的 ID 推算和重名检查（设计 6.3）。客户端先按列表摘要算一遍给人看，最终以服务端为准。
 */
public final class SaveIds {
    public static final Pattern ID = Pattern.compile("[a-z0-9_.-]{0,63}[a-z0-9_-]");

    private SaveIds() {
    }

    /** 名称转 slug：ASCII 字母数字转小写，空格变 _，其它字符去掉。 */
    public static String slug(String name) {
        StringBuilder sb = new StringBuilder();
        for (char c : name.trim().toCharArray()) {
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                sb.append(Character.toLowerCase(c));
            } else if (c == ' ' || c == '_' || c == '-') {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '_') {
                    sb.append('_');
                }
            }
            if (sb.length() >= 56) {
                break;
            }
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '_') {
            sb.setLength(sb.length() - 1);
        }
        return sb.toString();
    }

    /** 由名称推一个没被占用的 ID；纯中文名去完是空的，用 structure_001 这样的递增编号。 */
    public static String suggest(String name, Collection<String> taken) {
        Set<String> used = new HashSet<>(taken);
        String base = slug(name);
        if (base.isEmpty()) {
            for (int i = 1; i < 100000; i++) {
                String id = String.format(Locale.ROOT, "structure_%03d", i);
                if (!used.contains(id)) {
                    return id;
                }
            }
            return "structure_" + System.currentTimeMillis();
        }
        if (!used.contains(base)) {
            return base;
        }
        for (int i = 2; i < 100000; i++) {
            String id = base + "_" + i;
            if (!used.contains(id)) {
                return id;
            }
        }
        return base + "_" + System.currentTimeMillis();
    }

    public static boolean validId(String id) {
        return ID.matcher(id).matches();
    }

    /**
     * 「另存为新的」时服务端给名字加的「 (2)」「 (3)」……，规则同服务端 EntryOps.freeName：
     * 名字没人用就原样，否则从 2 起找第一个没人用的，超过 64 字时截掉原名尾巴。
     */
    public static String freeName(String name, Collection<EntrySummary> all) {
        Set<String> used = new HashSet<>();
        for (EntrySummary s : all) {
            used.add(s.name().trim().toLowerCase(Locale.ROOT));
        }
        if (!used.contains(name.trim().toLowerCase(Locale.ROOT))) {
            return name;
        }
        for (int n = 2; ; n++) {
            String suffix = " (" + n + ")";
            String candidate = name + suffix;
            if (candidate.length() > 64) {
                candidate = name.substring(0, Math.max(0, 64 - suffix.length())) + suffix;
            }
            if (!used.contains(candidate.trim().toLowerCase(Locale.ROOT))) {
                return candidate;
            }
        }
    }

    /** 名称同名的已有结构：去掉首尾空白、忽略大小写比较；没有返回 null。 */
    @Nullable
    public static EntrySummary sameName(String name, Collection<EntrySummary> all) {
        String n = name.trim();
        if (n.isEmpty()) {
            return null;
        }
        for (EntrySummary s : all) {
            if (s.name().trim().equalsIgnoreCase(n)) {
                return s;
            }
        }
        return null;
    }
}
