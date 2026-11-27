package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 游戏内结构详情页的分组，照 {@link DetailTab#addGroups} 的四套画法：图册是纸上小标题、行间不留空，
 * 其余是带条的组标题后接行；进度主题的节框由外层内容区按 AdvancementSections 画。
 */
final class NativeGroups {
    /** key 只用来区分组（以后要记折叠时用），title 是组标题，rows 往传进来的面板里加行。 */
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
