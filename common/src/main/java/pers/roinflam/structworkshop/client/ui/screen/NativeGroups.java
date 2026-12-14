package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

final class NativeGroups {
    record Group(String key, Component title, Consumer<SwPanel> rows) {
    }

    private NativeGroups() {
    }

    static void add(SwPanel panel, List<Group> groups) {
        if (Ui.skin() instanceof BookSkin) {
            SwPanel p = panel.add(new SwPanel().gap(0f).padding(0f));
            for (Group g : groups) {
                p.add(BookPaper.section(g.title()));
                g.rows().accept(p);
            }
            return;
        }
        for (Group g : groups) {
            panel.add(DetailTab.section(g.title()));
            g.rows().accept(panel);
        }
    }

    static void add(SwPanel panel, Group... groups) {
        add(panel, List.of(groups));
    }
}
