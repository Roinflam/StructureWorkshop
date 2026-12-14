package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Kind;

public final class CategoryRows {
    private CategoryRows() {
    }

    public enum Type { ITEM, HEADER, SEPARATOR, NEW }

    public enum Group { PRESET, CUSTOM }

    public record Row(Type type, @Nullable Category category, @Nullable Group group, float y, float h) {
        public float bottom() {
            return y + h;
        }
    }

    public record Metrics(float itemH, float headerH, float separatorH, float gap) {
        public static final Metrics WORKSHOP = new Metrics(18f, 14f, 5f, 1f);
    }

    public enum Action { RENAME, MOVE_UP, MOVE_DOWN, DELETE }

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

    public static float height(List<Row> rows) {
        return rows.isEmpty() ? 0f : rows.get(rows.size() - 1).bottom();
    }

    public static int rowAt(List<Row> rows, float y) {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (y >= r.y() && y < r.bottom()) {
                return i;
            }
        }
        return -1;
    }

    public static int indexOf(List<Row> rows, String key) {
        for (int i = 0; i < rows.size(); i++) {
            Category c = rows.get(i).category();
            if (rows.get(i).type() == Type.ITEM && c != null && c.key().equals(key)) {
                return i;
            }
        }
        return -1;
    }

    // 表外在用的名字只给重命名、删除，服务端的 MOVE 只认表里的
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

    public static @Nullable String moveUpTarget(List<String> table, String key) {
        int i = table.indexOf(key);
        return i > 0 ? table.get(i - 1) : null;
    }

    // MOVE 参数是挪到谁前面：后面只剩一项时传空串，表示挪到最后
    public static @Nullable String moveDownTarget(List<String> table, String key) {
        int i = table.indexOf(key);
        if (i < 0 || i >= table.size() - 1) {
            return null;
        }
        return i + 2 < table.size() ? table.get(i + 2) : "";
    }

    public static @Nullable String dropdownKey(Set<String> sel) {
        if (sel.isEmpty()) {
            return CategoryModel.ALL;
        }
        return sel.size() == 1 ? sel.iterator().next() : null;
    }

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
