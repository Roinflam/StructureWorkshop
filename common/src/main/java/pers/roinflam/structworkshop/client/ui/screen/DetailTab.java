package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 详情里的一个标签页：建一次控件，草稿变了就 {@link #sync()} 把值推回去；
 * 要显示哪些控件本身变了（分布方式、高度模式……）时 {@link #structureKey()} 跟着变，面板据此整页重建。
 */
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

    /** 决定「要显示哪些控件」的那几个值拼成的键；变了就整页重建。 */
    String structureKey(StructureEntry e) {
        return "";
    }

    /** 经典菜单下页内容顶上空多少：概览、生成两页自带上边距，容器和专业四页原型里离页区域顶 5。 */
    float classicTopInset() {
        return 5f;
    }

    /** 每个客户端 tick 调一次（等回包、倒计时之类）。 */
    void tick() {
    }

    /** 离开这一页 / 关界面：取消还在等的请求。 */
    void close() {
    }

    /** 这个字段路径的问题算不算在这一页上（标签页标题的红点）。 */
    abstract boolean owns(String path);

    /** 分组标题：两色小方块 + 后接图纸蓝虚线（SectionHeader 的样子由控件套件定）。 */
    static SectionHeader section(Component title) {
        return new SectionHeader(title, false, true, v -> {
        }).bar(true);
    }

    /** 可折叠的分组：折叠后把它后面属于这一组的控件藏起来。 */
    static SectionHeader collapsible(Component title, boolean expanded, java.util.function.Consumer<Boolean> onToggle) {
        return new SectionHeader(title, true, expanded, onToggle::accept).bar(true);
    }

    /**
     * 按分组表建这一页：不能折叠的组标题后面直接接参数行（和页面同一间距），能折叠的组把行收进自己的容器，
     * 折叠状态按组的键记住。
     */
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

    /** 图册：组标题是纸上的小标题，行和行之间不留空（参数行自己 14 高）；能折的标题前面一个蓝色小三角。 */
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
