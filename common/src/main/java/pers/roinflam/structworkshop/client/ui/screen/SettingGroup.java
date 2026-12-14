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

// 分组的外观只由主题决定，这里只放数据；只引用通用类，专用服的 GameTest 能直接测排序和筛选
// 「危险」分组不管写在表里哪里，都排到最后；折叠状态按 key 记住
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

    // 键在整张表里重复会共用折叠状态，所以直接抛 IllegalStateException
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
