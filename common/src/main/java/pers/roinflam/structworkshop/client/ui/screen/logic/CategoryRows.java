package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Kind;

/**
 * 分类栏和分类弹层的排版与操作判定（规格 7.1）。纯数据，不碰客户端类，GameTest 里能直接测。
 *
 * <p>一列从上往下：「全部」→ 组头「自带分类」→ 自带各项 → 组头「自建分类」→ 自建各项 → 分隔线 → 「未分类」，
 * 弹层末尾再接分隔线和「新建分类…」。组里一项都没有时组头不出。各行之间隔 {@link Metrics#gap}。
 */
public final class CategoryRows {
    private CategoryRows() {
    }

    public enum Type { ITEM, HEADER, SEPARATOR, NEW }

    /** 组头属于哪一组。 */
    public enum Group { PRESET, CUSTOM }

    /**
     * 一行：ITEM 带分类，HEADER 带组，SEPARATOR / NEW 两者都为空。y 是离列顶的距离（界面像素），h 是行高。
     */
    public record Row(Type type, @Nullable Category category, @Nullable Group group, float y, float h) {
        public float bottom() {
            return y + h;
        }
    }

    /** 排版用的几个量：分类行高、组头高、分隔线行高、行间距。工坊是 18 / 14 / 5 / 1。 */
    public record Metrics(float itemH, float headerH, float separatorH, float gap) {
        public static final Metrics WORKSHOP = new Metrics(18f, 14f, 5f, 1f);
    }

    /** 右键菜单里的操作。 */
    public enum Action { RENAME, MOVE_UP, MOVE_DOWN, DELETE }

    /**
     * 排出一列。includeAll 为假时不要「全部」（「移动到分类…」只在实际分类里选）；newRow 为真时末尾加
     * 分隔线和「新建分类…」（分类栏的新建入口在栏底，不进这一列）。
     */
    public static List<Row> layout(List<Category> cats, boolean includeAll, boolean newRow, Metrics m) {
        List<Row> out = new ArrayList<>();
        float[] y = {0f};
        Kind last = null;
        for (Category c : cats) {
            if (CategoryModel.ALL.equals(c.key())) {
                if (includeAll) {
                    add(out, y, Type.ITEM, c, null, m.itemH(), m.gap());
                }
                continue;
            }
            if (c.kind() == Kind.PRESET && last != Kind.PRESET) {
                add(out, y, Type.HEADER, null, Group.PRESET, m.headerH(), m.gap());
            } else if (c.kind() == Kind.CUSTOM && last != Kind.CUSTOM) {
                add(out, y, Type.HEADER, null, Group.CUSTOM, m.headerH(), m.gap());
            } else if (c.key().isEmpty()) {
                add(out, y, Type.SEPARATOR, null, null, m.separatorH(), m.gap());
            }
            last = c.kind();
            add(out, y, Type.ITEM, c, null, m.itemH(), m.gap());
        }
        if (newRow) {
            add(out, y, Type.SEPARATOR, null, null, m.separatorH(), m.gap());
            add(out, y, Type.NEW, null, null, m.itemH(), m.gap());
        }
        return out;
    }

    private static void add(List<Row> out, float[] y, Type t, @Nullable Category c, @Nullable Group g, float h,
                            float gap) {
        if (!out.isEmpty()) {
            y[0] += gap;
        }
        out.add(new Row(t, c, g, y[0], h));
        y[0] += h;
    }

    /** 整列的高（最后一行的底）。 */
    public static float height(List<Row> rows) {
        return rows.isEmpty() ? 0f : rows.get(rows.size() - 1).bottom();
    }

    /** y（离列顶）落在哪一行上；落在行间的缝里或列外时为 -1。 */
    public static int rowAt(List<Row> rows, float y) {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (y >= r.y() && y < r.bottom()) {
                return i;
            }
        }
        return -1;
    }

    /** 某个键所在的那一行（ITEM），没有时为 -1。 */
    public static int indexOf(List<Row> rows, String key) {
        for (int i = 0; i < rows.size(); i++) {
            Category c = rows.get(i).category();
            if (rows.get(i).type() == Type.ITEM && c != null && c.key().equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 右键菜单给哪些操作：自建分类才有菜单；表里的给重命名、上移、下移、删除（第一项没有上移、最后一项没有下移），
     * 表外在用的名字只给重命名、删除（服务端的 MOVE 只认表里的）。全部、未分类、自带分类返回空集合，不出菜单。
     */
    public static Set<Action> actions(Category c, List<String> table) {
        if (c.kind() != Kind.CUSTOM) {
            return EnumSet.noneOf(Action.class);
        }
        Set<Action> out = EnumSet.of(Action.RENAME, Action.DELETE);
        int i = table.indexOf(c.key());
        if (c.inTable() && i >= 0) {
            if (i > 0) {
                out.add(Action.MOVE_UP);
            }
            if (i < table.size() - 1) {
                out.add(Action.MOVE_DOWN);
            }
        }
        return out;
    }

    /** 上移发的 MOVE 参数（挪到谁前面）：表里前一项；已经在第一位或不在表里时为 null。 */
    public static @Nullable String moveUpTarget(List<String> table, String key) {
        int i = table.indexOf(key);
        return i > 0 ? table.get(i - 1) : null;
    }

    /**
     * 下移发的 MOVE 参数：挪到后面第二项前面，后面只剩一项时挪到最后（{@code ""}）；已经在最后一位或不在表里时为 null。
     */
    public static @Nullable String moveDownTarget(List<String> table, String key) {
        int i = table.indexOf(key);
        if (i < 0 || i >= table.size() - 1) {
            return null;
        }
        return i + 2 < table.size() ? table.get(i + 2) : "";
    }

    /**
     * 分类下拉框上显示什么：没选（全部）或只选了一项时就是那一项，返回它的键；选了多项时返回 null，
     * 由界面写「已选 N 个分类」。
     */
    public static @Nullable String dropdownKey(Set<String> sel) {
        if (sel.isEmpty()) {
            return CategoryModel.ALL;
        }
        return sel.size() == 1 ? sel.iterator().next() : null;
    }

    /**
     * 「移动到分类…」里画成选中的键：这几个结构的分类都一样时就是它（先过 {@code CategoryKeys.shown}，由调用方传进来），
     * 不一样时为 null，一项都不选中。
     */
    public static @Nullable String commonKey(List<String> shownKeys) {
        if (shownKeys.isEmpty()) {
            return null;
        }
        String first = shownKeys.get(0);
        for (String k : shownKeys) {
            if (!k.equals(first)) {
                return null;
            }
        }
        return first;
    }
}
