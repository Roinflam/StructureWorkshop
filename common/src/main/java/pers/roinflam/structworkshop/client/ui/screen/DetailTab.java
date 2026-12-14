package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.data.StructureEntry;

abstract class DetailTab {
    protected final EditHost host;
    protected final ParamRows rows;

    DetailTab(EditHost host) {
        this.host = host;
        this.rows = new ParamRows(host);
    }

    abstract void build(SwPanel panel, StructureEntry e);

    void sync() {
        rows.sync();
    }

    String structureKey(StructureEntry e) {
        return "";
    }

    float classicTopInset() {
        return 5f;
    }

    void tick() {
    }

    void close() {
    }

    abstract boolean owns(String path);

    static SectionHeader section(Component title) {
        return new SectionHeader(title, false, true, v -> {
        }).bar(true);
    }

    static SectionHeader collapsible(Component title, boolean expanded, java.util.function.Consumer<Boolean> onToggle) {
        return new SectionHeader(title, true, expanded, onToggle::accept).bar(true);
    }

    static void addGroups(SwPanel panel, StructureEntry e, List<SettingGroup> table) {
        if (pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin) {
            addBookGroups(panel, e, table);
            return;
        }
        for (SettingGroup g : SettingGroup.shown(table, e)) {
            if (!g.collapsible()) {
                panel.add(section(g.title()).danger(g.danger()));
                g.rows().accept(panel);
                continue;
            }
            boolean open = StructureLibraryScreen.groupOpen().getOrDefault(g.key(), true);
            SwPanel body = new SwPanel().gap(UiTheme.S2);
            panel.add(collapsible(g.title(), open, v -> {
                StructureLibraryScreen.groupOpen().put(g.key(), v);
                body.visible = v;
            }));
            panel.add(body);
            body.visible = open;
            g.rows().accept(body);
        }
    }

    private static void addBookGroups(SwPanel panel, StructureEntry e, List<SettingGroup> table) {
        SwPanel p = panel.add(new SwPanel().gap(0f).padding(0f));
        for (SettingGroup g : SettingGroup.shown(table, e)) {
            if (!g.collapsible()) {
                p.add(BookPaper.section(g.title()));
                g.rows().accept(p);
                continue;
            }
            boolean open = StructureLibraryScreen.groupOpen().getOrDefault(g.key(), true);
            SwPanel body = new SwPanel().gap(0f).padding(0f);
            p.add(BookPaper.foldSection(g.title(), () -> body.visible, v -> {
                StructureLibraryScreen.groupOpen().put(g.key(), v);
                body.visible = v;
            }));
            p.add(body);
            body.visible = open;
            g.rows().accept(body);
        }
    }
}
