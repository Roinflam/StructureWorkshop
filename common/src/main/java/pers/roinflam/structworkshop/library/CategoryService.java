package pers.roinflam.structworkshop.library;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 分类表的五种操作（设计 15.2「操作」），都在服务端主线程上一次做完，做完调一次 {@link LibraryStore#publish}，
 * 表和结构的变动由它一起推出去。不带版本号、不判冲突：操作都按键说话，重复做结果一样。
 *
 * <p>改名、删除、合并的 key 可以是表里的自建分类，也可以是有结构在用、却进不了表的名字（旧版本留下的
 * {@code @Home}、表满之后才出现的名字），这样它们也能一次改走。改结构走 {@link EntryOps#setCategory}：
 * 只读、正在挪文件、JSON 正在手修（语法错）的结构跳过、计入 failed，结果回 {@code PARTIAL}；
 * 没改成的结构还挂着旧名，下一次发布的对账会把旧名补回表尾。
 */
public final class CategoryService {
    /** 操作结果：key 是结果的键（{@code EXISTS} 时是撞上的那个），moved / failed 是改成了、没改成的结构个数。 */
    public record Outcome(CategoryStatus status, String key, int moved, int failed) {
        static Outcome of(CategoryStatus s, String key) {
            return new Outcome(s, key, 0, 0);
        }
    }

    /**
     * 自带分类的中英文显示名。服务端不知道玩家用哪种语言，命令建分类时两种都拦；
     * 和语言文件里 {@code category.preset.*} 的值保持一致（有测试比对）。
     */
    public static final Map<String, List<String>> PRESET_NAMES = presetNames();

    private static Map<String, List<String>> presetNames() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("@house", List.of("民居", "Houses"));
        m.put("@ruin", List.of("遗迹", "Ruins"));
        m.put("@dungeon", List.of("地牢", "Dungeons"));
        m.put("@tower", List.of("塔", "Towers"));
        m.put("@decor", List.of("装饰", "Decorations"));
        return Collections.unmodifiableMap(m);
    }

    private final LibraryStore store;
    private final CategoryTable table;
    private final EntryOps ops;

    CategoryService(LibraryStore store, CategoryTable table, EntryOps ops) {
        this.store = store;
        this.table = table;
        this.ops = ops;
    }

    public Outcome apply(CategoryOp op, String key, String arg, String by) {
        Outcome o = switch (op) {
            case CREATE -> create(arg);
            case RENAME -> rename(key, arg, by);
            case DELETE -> delete(key, by);
            case MERGE -> merge(key, arg, by);
            case MOVE -> move(key, arg);
        };
        // 只动了表、结构一个没变的也要发布，表靠它推出去
        store.publish();
        return o;
    }

    /** 有没有结构的分类正好是 key。 */
    public boolean inUse(String key) {
        for (LibraryStore.StoredItem it : store.items()) {
            StructureEntry e = it.entry();
            if (e != null && e.meta().category().equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** 改名 / 删除 / 合并能不能对 key 下手：不是未分类、不是认得的自带分类，在表里或有结构在用。 */
    private boolean operable(String key) {
        return !key.isEmpty() && !CategoryKeys.knownPreset(key) && (table.contains(key) || inUse(key));
    }

    /** 和 name 同名（不分大小写）的已有分类：先找表里的，再找结构在用、表里没有的；except 除外。 */
    private @Nullable String sameAnywhere(String name, String except) {
        String hit = table.findSame(name, except);
        if (hit != null) {
            return hit;
        }
        for (LibraryStore.StoredItem it : store.items()) {
            StructureEntry e = it.entry();
            if (e == null) {
                continue;
            }
            String k = e.meta().category();
            if (!k.equals(except) && CategoryKeys.isCustom(k) && CategoryKeys.same(k, name)) {
                return k;
            }
        }
        return null;
    }

    /**
     * 新名字的检查顺序（设计 15.2）：先看是不是认得的自带分类（是就回 {@code EXISTS} 带这个键，客户端选中它 /
     * 问要不要并进去）；其余 {@code @} 开头的、不合规的回 {@code INVALID}；和自带分类的显示名同名的也当作撞上那个
     * 自带分类回 {@code EXISTS}，不然列表里会出现两个一样的名字。返回 null 表示名字可用，name[0] 是去掉
     * 首尾空白后的名字。
     */
    private @Nullable Outcome checkName(String raw, String[] name) {
        String t = raw == null ? "" : raw.strip();
        if (CategoryKeys.knownPreset(t)) {
            return Outcome.of(CategoryStatus.EXISTS, t);
        }
        var n = CategoryKeys.normalize(t);
        if (n.isEmpty()) {
            return Outcome.of(CategoryStatus.INVALID, "");
        }
        String preset = presetNamed(n.get());
        if (preset != null) {
            return Outcome.of(CategoryStatus.EXISTS, preset);
        }
        name[0] = n.get();
        return null;
    }

    /** 名字和哪个自带分类的显示名同名（任一种语言）；都不撞时为 null。 */
    public static @Nullable String presetNamed(String name) {
        for (Map.Entry<String, List<String>> e : PRESET_NAMES.entrySet()) {
            for (String shown : e.getValue()) {
                if (CategoryKeys.same(shown, name)) {
                    return e.getKey();
                }
            }
        }
        return null;
    }

    private Outcome create(String arg) {
        String[] name = new String[1];
        Outcome bad = checkName(arg, name);
        if (bad != null) {
            return bad;
        }
        String n = name[0];
        String same = sameAnywhere(n, null);
        if (same != null) {
            return Outcome.of(CategoryStatus.EXISTS, same);
        }
        if (table.full()) {
            return Outcome.of(CategoryStatus.FULL, "");
        }
        table.add(n);
        return Outcome.of(CategoryStatus.OK, n);
    }

    private Outcome rename(String key, String arg, String by) {
        if (!operable(key)) {
            return Outcome.of(CategoryStatus.NOT_FOUND, "");
        }
        String[] name = new String[1];
        Outcome bad = checkName(arg, name);
        if (bad != null) {
            return bad;
        }
        String n = name[0];
        String same = sameAnywhere(n, key);
        if (same != null) {
            return Outcome.of(CategoryStatus.EXISTS, same);
        }
        if (n.equals(key)) {
            return Outcome.of(CategoryStatus.OK, n);
        }
        if (table.contains(key)) {
            table.replace(key, n);
        } else if (!table.full()) {
            table.add(n);
        }
        int[] r = moveStructures(key, n, by);
        noteRenamed(key, n, r);
        return new Outcome(r[1] > 0 ? CategoryStatus.PARTIAL : CategoryStatus.OK, n, r[0], r[1]);
    }

    private Outcome delete(String key, String by) {
        if (!operable(key)) {
            return Outcome.of(CategoryStatus.NOT_FOUND, "");
        }
        table.remove(key);
        int[] r = moveStructures(key, "", by);
        return new Outcome(r[1] > 0 ? CategoryStatus.PARTIAL : CategoryStatus.OK, key, r[0], r[1]);
    }

    private Outcome merge(String key, String arg, String by) {
        if (!operable(key)) {
            return Outcome.of(CategoryStatus.NOT_FOUND, "");
        }
        String to = arg == null ? "" : arg.strip();
        boolean target = to.isEmpty() || CategoryKeys.knownPreset(to) || table.contains(to)
                || (CategoryKeys.isCustom(to) && inUse(to));
        if (!target || to.equals(key)) {
            return Outcome.of(CategoryStatus.INVALID, "");
        }
        table.remove(key);
        int[] r = moveStructures(key, to, by);
        noteRenamed(key, to, r);
        return new Outcome(r[1] > 0 ? CategoryStatus.PARTIAL : CategoryStatus.OK, to, r[0], r[1]);
    }

    private Outcome move(String key, String before) {
        if (!table.contains(key)) {
            return Outcome.of(CategoryStatus.NOT_FOUND, "");
        }
        String b = before == null ? "" : before;
        table.move(key, table.contains(b) ? b : "");
        return Outcome.of(CategoryStatus.OK, key);
    }

    /**
     * 记改名，客户端据此把筛选里的旧键换成新键。用它的结构一个都没改成（全是只读、正在手修的）时不记：
     * 结构都还挂着旧名，客户端不该换键。没有结构用的空分类改名照记。
     */
    private void noteRenamed(String from, String to, int[] r) {
        if (r[0] > 0 || r[1] == 0) {
            table.noteRenamed(from, to);
        }
    }

    /** 把分类是 from 的结构逐个改成 to；返回 {改成了几个, 没改成几个}。 */
    private int[] moveStructures(String from, String to, String by) {
        List<String> ids = new ArrayList<>();
        int failed = 0;
        for (LibraryStore.StoredItem it : store.items()) {
            StructureEntry e = it.entry();
            if (e == null || !e.meta().category().equals(from)) {
                continue;
            }
            if (it.jsonLine() >= 0) {
                // JSON 有语法错（多半有人正在手修）：内存里是上次读成功的版本，写回去会盖掉手改的内容
                failed++;
            } else {
                ids.add(it.id);
            }
        }
        int moved = 0;
        for (String id : ids) {
            if (ops.setCategory(id, to, by).ok()) {
                moved++;
            } else {
                failed++;
            }
        }
        return new int[]{moved, failed};
    }
}
