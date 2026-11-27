package pers.roinflam.structworkshop.client.ui.screen;

import pers.roinflam.structworkshop.client.ui.theme.Tone;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.data.EntryPaths;

/**
 * 对象列表字段的编辑器（固定坐标、远离结构集、替换规则、单独指定的战利品表）：
 * 每项一行控件 + 末尾删除键，底部「添加」和可选的附加按钮。值整份按 JSON 数组写回草稿，
 * 条数变了整列重建，否则只把值推回各行（正在输入的框不动）。
 */
final class ListEditor extends SwPanel {
    /** 一行：往 row 里放控件，set(key, value) 改这一项的一个字段；返回把当前值推回控件的同步函数。 */
    interface RowBuilder {
        Runnable build(HRow row, int index, Supplier<JsonObject> item, ItemSetter set);
    }

    interface ItemSetter {
        void set(String key, JsonElement value);
    }

    private final EditHost host;
    private final String path;
    private final RowBuilder builder;
    private final Supplier<JsonObject> newItem;
    private final int max;
    private final SwPanel rowsPanel;
    private final HRow footer;
    private final SwButton addButton;
    private final SwLabel empty;
    private final Component emptyText;
    private final List<Runnable> rowSyncs = new ArrayList<>();
    private int builtCount = -1;

    ListEditor(EditHost host, String path, int max, Supplier<JsonObject> newItem, RowBuilder builder,
               @Nullable Component emptyText) {
        this.host = host;
        this.path = path;
        this.builder = builder;
        this.newItem = newItem;
        this.max = max;
        this.emptyText = emptyText == null ? Names.t("pro.list_empty") : emptyText;
        boolean book = book();
        gap(book ? 0f : UiTheme.S2);
        empty = new SwLabel(this.emptyText).role(TextRole.CAPTION).color(Tone.HINT);
        if (book) {
            // 图册（原型「列表型参数」）：参数名那一行写空时的提示字和「添加」等可点文字，下面一项一行、高 14、缩进 6
            add(new BookHead());
            rowsPanel = add(new SwPanel().gap(0f).padding(0f));
        } else {
            add(empty);
            rowsPanel = add(new SwPanel().gap(UiTheme.S2));
        }
        footer = add(new HRow().gap(UiTheme.S2));
        addButton = new SwButton(Names.t("pro.add"), SwButton.Style.SECONDARY, this::addItem);
        if (book) {
            // 按钮只用来记启用状态，画和点都走 BookHead
            footer.visible = false;
            footer.add(addButton);
        } else {
            footer.add(addButton.icon(UiIcon.PLUS).size(SwButton.Size.SM));
        }
    }

    private static boolean book() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /** 图册的头一行：空时褪色提示字，后面隔 6 是「添加」和附加按钮的可点文字（彼此隔 6）；字顶下 3，整行 14 高。 */
    private final class BookHead extends pers.roinflam.structworkshop.client.ui.screen.widget.Paint {
        BookHead() {
            super(w -> BookPaper.OPT_H, null);
        }

        private List<float[]> spans() {
            List<float[]> out = new ArrayList<>();
            float x = (float) Math.floor(fx());
            if (empty.visible) {
                x += BookPaper.width(emptyText) + 6f;
            }
            for (var k : footer.kids()) {
                float w = BookPaper.width(k.getMessage());
                out.add(new float[] {x, w});
                x += w + 6f;
            }
            return out;
        }

        private int at(double mx, double my) {
            if (my < fy() || my >= fy() + BookPaper.OPT_H) {
                return -1;
            }
            List<float[]> sp = spans();
            for (int i = 0; i < sp.size(); i++) {
                if (mx >= sp.get(i)[0] && mx < sp.get(i)[0] + sp.get(i)[1]) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        protected boolean clickable() {
            return true;
        }

        @Override
        protected pers.roinflam.structworkshop.client.ui.kit.Cursor hoverCursor(float mx, float my) {
            int i = at(mx, my);
            return i >= 0 && footer.kids().get(i).active ? pers.roinflam.structworkshop.client.ui.kit.Cursor.HAND : null;
        }

        @Override
        public void onClick(double mx, double my) {
            int i = at(mx, my);
            if (i >= 0) {
                footer.kids().get(i).onClick(mx, my);
            }
        }

        @Override
        protected void draw(net.minecraft.client.gui.GuiGraphics g, float mx, float my, float pt) {
            float x = (float) Math.floor(fx());
            float ty = (float) Math.floor(fy()) + 3f;
            int hov = isHovered ? at(mx, my) : -1;
            try (var b = pers.roinflam.structworkshop.client.ui.kit.UiBatch.begin(g)) {
                if (empty.visible) {
                    b.text(emptyText, x, ty, TextRole.BODY, pers.roinflam.structworkshop.client.ui.theme.Ui.text(Tone.HINT));
                }
                List<float[]> sp = spans();
                for (int i = 0; i < sp.size(); i++) {
                    var k = footer.kids().get(i);
                    BookPaper.link(b, k.getMessage(), sp.get(i)[0], ty, hov == i, k.active, Tone.LINK);
                }
            }
        }
    }

    /** 底部额外的按钮（「填入我的位置」之类）。 */
    ListEditor extra(SwButton b) {
        footer.add(b);
        return this;
    }

    JsonArray array() {
        JsonElement e = EntryPaths.get(host.tree(), path);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    private void write(JsonArray a) {
        host.set(path, a);
    }

    void addItem() {
        addItem(newItem.get());
    }

    void addItem(JsonObject item) {
        JsonArray a = array().deepCopy();
        if (a.size() >= max) {
            return;
        }
        a.add(item);
        write(a);
    }

    void edit(Consumer<JsonArray> fn) {
        JsonArray a = array().deepCopy();
        fn.accept(a);
        write(a);
    }

    void sync() {
        JsonArray a = array();
        boolean can = host.canEdit();
        if (a.size() != builtCount) {
            rebuild(a.size());
        }
        for (Runnable r : rowSyncs) {
            r.run();
        }
        empty.visible = a.isEmpty();
        addButton.enabled(can && a.size() < max);
        for (var c : rowsPanel.children()) {
            if (c instanceof HRow r) {
                for (var k : r.kids()) {
                    k.readOnly(!can);
                }
            }
        }
        for (var k : footer.kids()) {
            k.enabled(can && (k != addButton || a.size() < max));
        }
    }

    private void rebuild(int n) {
        rowsPanel.clear();
        rowSyncs.clear();
        for (int i = 0; i < n; i++) {
            final int idx = i;
            HRow row = rowsPanel.add(book() ? new HRow().gap(4f).minHeight(BookPaper.OPT_H) : new HRow().gap(UiTheme.S2));
            if (book()) {
                // 缩进 6 = 这 2 + 行里的间距 4
                row.add(BookPaper.gap(0f), 2f);
            }
            Supplier<JsonObject> item = () -> {
                JsonArray a = array();
                return idx < a.size() && a.get(idx).isJsonObject() ? a.get(idx).getAsJsonObject() : new JsonObject();
            };
            rowSyncs.add(builder.build(row, idx, item, (key, value) -> edit(a -> {
                if (idx < a.size() && a.get(idx).isJsonObject()) {
                    a.get(idx).getAsJsonObject().add(key, value);
                }
            })));
            row.add(new SwIconButton(UiIcon.CLOSE, Names.t("pro.remove"), () -> edit(a -> {
                if (idx < a.size()) {
                    a.remove(idx);
                }
            })).size(SwButton.Size.SM));
        }
        builtCount = n;
    }
}
