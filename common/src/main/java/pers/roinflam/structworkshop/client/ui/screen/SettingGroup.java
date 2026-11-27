package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 参数页上的一个分组：标题 + 一串参数行。每个参数页的内容是一张分组表，{@link DetailTab#addGroups} 按表建控件，
 * 以后加一组设置只往表里加一项，不碰主题、不碰别的组。
 *
 * <p>分组的外观只由主题的分组标题 / 分组内容决定（工坊是 {@code SectionHeader}），这里只放数据；高度按行数现算，
 * 不写死。折叠状态按 {@link #key} 记住，新加的分组默认展开。「危险」分组不管写在表里哪里，都排到最后。
 *
 * <p>这个类只引用通用类（建控件的代码在 {@link DetailTab} 里），专用服的 GameTest 能直接测排序和筛选。
 *
 * @param key 记折叠状态用的键，整张表里唯一，写成「页.组」
 * @param title 分组标题
 * @param collapsible 能不能点标题折叠
 * @param danger 危险操作的分组：排到最后
 * @param visibleWhen 建页时按当前结构判断这一组要不要出现（分布方式这类切换会重建整页）
 * @param rows 往分组里加参数行；不能折叠的组直接加在页面上，能折叠的加在组自己的容器里
 */
public record SettingGroup(String key, Component title, boolean collapsible, boolean danger,
                           Predicate<StructureEntry> visibleWhen, Consumer<SwPanel> rows) {

    public static SettingGroup of(String key, Component title, Consumer<SwPanel> rows) {
        return new SettingGroup(key, title, false, false, e -> true, rows);
    }

    public SettingGroup foldable() {
        return new SettingGroup(key, title, true, danger, visibleWhen, rows);
    }

    public SettingGroup dangerous() {
        return new SettingGroup(key, title, collapsible, true, visibleWhen, rows);
    }

    public SettingGroup when(Predicate<StructureEntry> p) {
        return new SettingGroup(key, title, collapsible, danger, p, rows);
    }

    /**
     * 这一页实际要建的组：去掉这次不出现的，危险组挪到最后，其余照表里的顺序。
     * 键在整张表里重复（会共用折叠状态）直接抛 {@link IllegalStateException}。
     */
    public static List<SettingGroup> shown(List<SettingGroup> table, @Nullable StructureEntry e) {
        List<SettingGroup> normal = new ArrayList<>();
        List<SettingGroup> danger = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (SettingGroup g : table) {
            if (!keys.add(g.key)) {
                throw new IllegalStateException("Duplicate setting group key: " + g.key);
            }
            if (!g.visibleWhen.test(e)) {
                continue;
            }
            (g.danger ? danger : normal).add(g);
        }
        normal.addAll(danger);
        return normal;
    }
}
