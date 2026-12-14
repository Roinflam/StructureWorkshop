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

// 筛选集合 Filter.categories 存的是分类键：空集合表示「全部」，空串是未分类
public final class CategoryModel {
    // 「全部」的哨兵键，不是合法的分类键（@ 后面至少要有一个字符），只在界面里用，不进筛选集合
    public static final String ALL = "@";

    public enum Kind { SYSTEM, PRESET, CUSTOM }

    // inTable 为假的自建分类是有结构在用、表里却没有的名字（表还没到、表满了、旧数据里不合规），界面不给上移、下移
    public record Category(String key, Kind kind, int count, boolean inTable) {
    }

    public record Rename(String from, String to) {
    }

    public enum NameProblem {
        EMPTY,
        TOO_LONG,
        INVALID,
        EXISTS_CUSTOM,
        EXISTS_PRESET,
        FULL
    }

    public record NameCheck(@Nullable NameProblem problem, String name, String key) {
        public boolean ok() {
            return problem == null;
        }
    }

    private CategoryModel() {
    }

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

    public static Map<String, Integer> counts(Collection<EntrySummary> all) {
        Map<String, Integer> m = new HashMap<>();
        for (EntrySummary s : all) {
            m.merge(CategoryKeys.shown(s.category()), 1, Integer::sum);
        }
        return m;
    }

    public static List<String> order(boolean presets, List<String> custom, Collection<EntrySummary> all) {
        List<String> out = new ArrayList<>();
        for (Category c : build(presets, custom, all)) {
            if (!ALL.equals(c.key())) {
                out.add(c.key());
            }
        }
        return out;
    }

    public static boolean selected(Set<String> sel, String key) {
        return ALL.equals(key) ? sel.isEmpty() : sel.contains(key);
    }

    public static Set<String> click(String key) {
        return ALL.equals(key) ? Set.of() : Set.of(key);
    }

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

    // ready 为假（表或列表还没收到这次打开以来的新一份）时不清「没有结构在用」的键，
    // 免得选着某个分类重开界面，表先到、列表还没到那一下被清掉；改名照样换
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

        public boolean valid(String key) {
            return key.isEmpty() || CategoryKeys.knownPreset(key) || custom.contains(key) || inUse.contains(key);
        }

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

        public String applyOne(String key) {
            String n = renamed(key);
            return !ready || valid(n) ? n : "";
        }
    }

    // 客户端先查一遍，服务端照样全查；except 是改名时的原键，只改自己的大小写不算撞名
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

    public static boolean categoryMatches(String key, String display, String token) {
        return key.toLowerCase(Locale.ROOT).contains(token) || display.toLowerCase(Locale.ROOT).contains(token);
    }
}
