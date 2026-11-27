package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.EntrySummary;

/**
 * 客户端的分类数据层（设计 15.2「客户端」）：把服务端发来的分类表和列表摘要拼成界面要的分类列表，
 * 外加筛选集合的增减、失效键的清理、改名换键、新名字的本地检查。纯数据，不碰客户端类，能进 GameTest；
 * 显示名由调用方按当前语言传进来（{@code CategoryNames}）。
 *
 * <p>筛选集合 {@code Filter.categories} 存的是分类键：空集合表示「全部」；{@code ""} 是未分类。
 */
public final class CategoryModel {
    /** 「全部」的哨兵键。不是合法的分类键（{@code @} 后面至少要有一个字符），只在界面里用，不进筛选集合。 */
    public static final String ALL = "@";

    public enum Kind { SYSTEM, PRESET, CUSTOM }

    /**
     * 一个分类。count 是摘要里归到它的结构数（不认识的 {@code @} 键归进未分类）；inTable 为假的自建分类是
     * 「有结构在用、表里却没有」的名字（表还没到、表满了、旧数据里不合规的名字），界面上不给上移、下移。
     */
    public record Category(String key, Kind kind, int count, boolean inTable) {
    }

    /** 服务端推来的一条改名：旧键换成新键，{@code to} 为 {@code ""} 是并进了未分类。 */
    public record Rename(String from, String to) {
    }

    /** 本地检查新名字的结果。 */
    public enum NameProblem {
        /** 去掉首尾空白后为空。 */
        EMPTY,
        /** 超过 {@link CategoryKeys#MAX_LEN} 个字符。 */
        TOO_LONG,
        /** 以 {@code @} 开头、含英文双引号、{@code §}、控制字符或看不见的格式字符。 */
        INVALID,
        /** 和一个已有的自建分类同名（不分大小写）。 */
        EXISTS_CUSTOM,
        /** 和某个自带分类在当前语言下的显示名相同。 */
        EXISTS_PRESET,
        /** 自建分类已达上限。 */
        FULL
    }

    /** 检查结果：problem 为 null 表示可以发包，name 是去掉首尾空白后的名字；撞名时 key 是撞上的那个键。 */
    public record NameCheck(@Nullable NameProblem problem, String name, String key) {
        public boolean ok() {
            return problem == null;
        }
    }

    private CategoryModel() {
    }

    // ================================================================ 分类列表

    /**
     * 界面上的分类列表，顺序：全部 → 自带五个（presets 为假时只留有结构的）→ 自建（表的顺序；后面跟有结构在用、
     * 表里没有的名字，按字符串顺序）→ 未分类。「全部」和「未分类」一直都在。
     */
    public static List<Category> build(boolean presets, List<String> custom, Collection<EntrySummary> all) {
        Map<String, Integer> counts = counts(all);
        List<Category> out = new ArrayList<>();
        out.add(new Category(ALL, Kind.SYSTEM, all.size(), false));
        for (String k : CategoryKeys.PRESETS) {
            int n = counts.getOrDefault(k, 0);
            if (presets || n > 0) {
                out.add(new Category(k, Kind.PRESET, n, false));
            }
        }
        Set<String> table = new HashSet<>();
        for (String k : custom) {
            if (table.add(k)) {
                out.add(new Category(k, Kind.CUSTOM, counts.getOrDefault(k, 0), true));
            }
        }
        Set<String> extra = new TreeSet<>();
        for (String k : counts.keySet()) {
            if (!k.isEmpty() && !CategoryKeys.knownPreset(k) && !table.contains(k)) {
                extra.add(k);
            }
        }
        for (String k : extra) {
            out.add(new Category(k, Kind.CUSTOM, counts.get(k), false));
        }
        out.add(new Category("", Kind.SYSTEM, counts.getOrDefault("", 0), false));
        return out;
    }

    /** 每个分类键（先过 {@link CategoryKeys#shown}）有几个结构。 */
    public static Map<String, Integer> counts(Collection<EntrySummary> all) {
        Map<String, Integer> m = new HashMap<>();
        for (EntrySummary s : all) {
            m.merge(CategoryKeys.shown(s.category()), 1, Integer::sum);
        }
        return m;
    }

    /** 分组标题、下拉框用的键顺序：{@link #build} 去掉「全部」后的键。 */
    public static List<String> order(boolean presets, List<String> custom, Collection<EntrySummary> all) {
        List<String> out = new ArrayList<>();
        for (Category c : build(presets, custom, all)) {
            if (!ALL.equals(c.key())) {
                out.add(c.key());
            }
        }
        return out;
    }

    // ================================================================ 筛选集合

    /** 分类栏上这一项画不画成选中：空集合时「全部」选中，否则集合里的每一项都选中。 */
    public static boolean selected(Set<String> sel, String key) {
        return ALL.equals(key) ? sel.isEmpty() : sel.contains(key);
    }

    /** 点一项：集合换成只有它；点「全部」清空。 */
    public static Set<String> click(String key) {
        return ALL.equals(key) ? Set.of() : Set.of(key);
    }

    /** 按住 Ctrl 点一项：增减这一项；Ctrl 点「全部」同样清空。筛选弹层里的分类多选也走这里。 */
    public static Set<String> toggle(Set<String> sel, String key) {
        if (ALL.equals(key)) {
            return Set.of();
        }
        Set<String> s = new LinkedHashSet<>(sel);
        if (!s.remove(key)) {
            s.add(key);
        }
        return Set.copyOf(s);
    }

    // ================================================================ 清理、改名

    /**
     * 一次清理要用的东西。ready 为假（表或列表还没收到这次打开以来的新一份）时不清「没有结构在用」的键，
     * 免得选着某个分类重开界面，表先到、列表还没到的那一下被清掉；改名照样换。
     */
    public record Fix(List<Rename> renames, Set<String> custom, Set<String> inUse, boolean ready) {
        public static Fix of(List<Rename> renames, List<String> custom, Collection<EntrySummary> all,
                             boolean ready) {
            Set<String> used = new HashSet<>();
            for (EntrySummary s : all) {
                used.add(s.category());
                used.add(CategoryKeys.shown(s.category()));
            }
            return new Fix(List.copyOf(renames), Set.copyOf(custom), used, ready);
        }

        /** 有效键：未分类、认得的五个自带分类、表里的自建分类、摘要里在用的键。 */
        public boolean valid(String key) {
            return key.isEmpty() || CategoryKeys.knownPreset(key) || custom.contains(key) || inUse.contains(key);
        }

        /** 按改名记录换掉一个键（连着改了几次的跟到最后）。 */
        public String renamed(String key) {
            String k = key;
            for (int guard = 0; guard <= renames.size(); guard++) {
                String next = null;
                for (Rename r : renames) {
                    if (r.from().equals(k)) {
                        next = r.to();
                    }
                }
                if (next == null || next.equals(k)) {
                    return k;
                }
                k = next;
            }
            return k;
        }

        /** 筛选集合：先换改名的键，再去掉失效的（ready 时）。 */
        public Set<String> apply(Set<String> sel) {
            Set<String> out = new LinkedHashSet<>();
            for (String k : sel) {
                String n = renamed(k);
                if (!ready || valid(n)) {
                    out.add(n);
                }
            }
            return out.equals(sel) ? sel : Set.copyOf(out);
        }

        /** 保存框记着的「上次用的分类」：换改名的键；失效时回到未分类（自带和 {@code ""} 一直有效）。 */
        public String applyOne(String key) {
            String n = renamed(key);
            return !ready || valid(n) ? n : "";
        }
    }

    // ================================================================ 新名字

    /**
     * 新建、改名前在客户端先查一遍（服务端照样全查）。presetName 按当前语言给出自带分类的显示名；
     * except 是改名时的原键（只改自己的大小写不算撞名），新建时传 null。
     */
    public static NameCheck checkName(String raw, List<String> custom, Collection<EntrySummary> all,
                                      Function<String, String> presetName, @Nullable String except) {
        String t = raw == null ? "" : raw.strip();
        if (t.isEmpty()) {
            return new NameCheck(NameProblem.EMPTY, t, "");
        }
        if (t.length() > CategoryKeys.MAX_LEN) {
            return new NameCheck(NameProblem.TOO_LONG, t, "");
        }
        if (CategoryKeys.normalize(t).isEmpty()) {
            return new NameCheck(NameProblem.INVALID, t, "");
        }
        for (String p : CategoryKeys.PRESETS) {
            if (presetName.apply(p).strip().equalsIgnoreCase(t)) {
                return new NameCheck(NameProblem.EXISTS_PRESET, t, p);
            }
        }
        Set<String> known = new LinkedHashSet<>(custom);
        for (EntrySummary s : all) {
            if (CategoryKeys.isCustom(s.category())) {
                known.add(s.category());
            }
        }
        for (String k : known) {
            if (CategoryKeys.same(k, t) && !k.equals(except)) {
                return new NameCheck(NameProblem.EXISTS_CUSTOM, t, k);
            }
        }
        if (except == null && custom.size() >= CategoryKeys.MAX_CUSTOM) {
            return new NameCheck(NameProblem.FULL, t, "");
        }
        return new NameCheck(null, t, "");
    }

    /**
     * 「移动到分类…」输入框里的文字换成分类键：和某个自带分类的显示名相同（不分大小写）就是那个自带分类，
     * 和一个已有的自建分类同名就是那一个，其余原样（去掉首尾空白，交给服务端查）。
     */
    public static String keyForInput(String raw, List<String> custom, Collection<EntrySummary> all,
                                     Function<String, String> presetName) {
        String t = raw == null ? "" : raw.strip();
        if (t.isEmpty() || CategoryKeys.knownPreset(t)) {
            return t;
        }
        for (String p : CategoryKeys.PRESETS) {
            if (presetName.apply(p).strip().equalsIgnoreCase(t)) {
                return p;
            }
        }
        for (String k : custom) {
            if (k.equals(t)) {
                return k;
            }
        }
        for (String k : custom) {
            if (CategoryKeys.same(k, t)) {
                return k;
            }
        }
        for (EntrySummary s : all) {
            if (CategoryKeys.same(s.category(), t)) {
                return s.category();
            }
        }
        return t;
    }

    /** 搜索时分类能不能匹配上：键或显示名里含有这个（已转小写的）关键词。 */
    public static boolean categoryMatches(String key, String display, String token) {
        return key.toLowerCase(Locale.ROOT).contains(token) || display.toLowerCase(Locale.ROOT).contains(token);
    }
}
