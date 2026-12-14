package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.StructureEntry.LootOverride;
import pers.roinflam.structworkshop.data.StructureEntry.LootRules;

// 放置时的规则和 Placer.loadBlockEntity 一致：有单设看单设、没有跟整体；
// 整体设置只管能用战利品表的容器，只有物品的容器只认单设的「清空」，单设成「战利品表」也照原样放
public final class ContainerModel {
    private ContainerModel() {
    }

    public enum Choice { FOLLOW, KEEP, TABLE, EMPTY }

    public enum NowKind {
        STORED_TABLE,
        ITEMS,
        EMPTY,
        TABLE,
        UNTOUCHED
    }

    public record Now(NowKind kind, String table, int items) {
    }

    public record Row(ContainerInfo info, @Nullable LootOverride override, Choice choice, LootMode effect, Now now) {
        public boolean tableAllowed() {
            return info.lootable();
        }
    }

    public record Stats(int listed, int total, int table, int empty, int keep, int custom, int missing) {
        public boolean truncated() {
            return total > listed;
        }
    }

    public static Choice choiceOf(@Nullable LootOverride o) {
        if (o == null) {
            return Choice.FOLLOW;
        }
        return switch (o.mode()) {
            case KEEP -> Choice.KEEP;
            case TABLE -> Choice.TABLE;
            case EMPTY -> Choice.EMPTY;
        };
    }

    public static LootMode effect(LootRules rules, ContainerInfo c, @Nullable LootOverride o) {
        if (c.lootable()) {
            return rules.modeFor(o);
        }
        return o != null && o.mode() == LootMode.EMPTY ? LootMode.EMPTY : LootMode.KEEP;
    }

    public static Now now(LootRules rules, ContainerInfo c, @Nullable LootOverride o) {
        LootMode e = effect(rules, c, o);
        if (e == LootMode.TABLE) {
            return new Now(NowKind.TABLE, rules.tableFor(o).toString(), 0);
        }
        if (e == LootMode.EMPTY) {
            return new Now(NowKind.EMPTY, "", 0);
        }
        if (!c.lootable() && o == null && rules.mode() != LootMode.KEEP) {
            return new Now(NowKind.UNTOUCHED, "", 0);
        }
        if (!c.table().isEmpty()) {
            return new Now(NowKind.STORED_TABLE, c.table(), 0);
        }
        if (c.stacks() > 0) {
            return new Now(NowKind.ITEMS, "", c.count());
        }
        return new Now(NowKind.EMPTY, "", 0);
    }

    public static List<Row> rows(LootRules rules, List<ContainerInfo> list) {
        Map<BlockPos, LootOverride> by = rules.byPos();
        List<Row> out = new ArrayList<>(list.size());
        for (ContainerInfo c : list) {
            LootOverride o = by.get(c.pos());
            out.add(new Row(c, o, choiceOf(o), effect(rules, c, o), now(rules, c, o)));
        }
        return out;
    }

    public static Stats stats(LootRules rules, List<ContainerInfo> list, int total, int templateContainers) {
        int table = 0, empty = 0, keep = 0, custom = 0;
        for (Row r : rows(rules, list)) {
            switch (r.effect()) {
                case TABLE -> table++;
                case EMPTY -> empty++;
                default -> keep++;
            }
            if (r.override() != null) {
                custom++;
            }
        }
        return new Stats(list.size(), total, table, empty, keep, custom, Math.max(0, templateContainers - total));
    }

    public static boolean canSet(LootRules rules, BlockPos pos) {
        return rules.overrides().size() < LootRules.MAX_OVERRIDES || rules.byPos().containsKey(pos);
    }

    // 改成别的模式时原来带的表留着，切回「战利品表」还记得；一个坐标只留一条
    public static @Nullable LootRules choose(LootRules rules, BlockPos pos, Choice c) {
        if (c == Choice.FOLLOW) {
            return replace(rules, pos, null, true);
        }
        LootMode mode = switch (c) {
            case KEEP -> LootMode.KEEP;
            case TABLE -> LootMode.TABLE;
            default -> LootMode.EMPTY;
        };
        return replace(rules, pos, mode, false);
    }

    public static @Nullable LootRules pickTable(LootRules rules, BlockPos pos, ResourceLocation table) {
        LootRules r = replace(rules, pos, LootMode.TABLE, false);
        if (r == null) {
            return null;
        }
        List<LootOverride> list = new ArrayList<>(r.overrides());
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).pos().equals(pos)) {
                list.set(i, new LootOverride(pos, LootMode.TABLE, table));
            }
        }
        return new LootRules(r.mode(), r.table(), List.copyOf(list));
    }

    private static @Nullable LootRules replace(LootRules rules, BlockPos pos, @Nullable LootMode mode,
                                               boolean remove) {
        LootOverride last = rules.byPos().get(pos);
        List<LootOverride> out = new ArrayList<>(rules.overrides().size() + 1);
        boolean placed = false;
        for (LootOverride o : rules.overrides()) {
            if (!o.pos().equals(pos)) {
                out.add(o);
            } else if (!remove && !placed) {
                out.add(new LootOverride(pos, mode, last.table()));
                placed = true;
            }
        }
        if (!remove && !placed) {
            if (rules.overrides().size() >= LootRules.MAX_OVERRIDES) {
                return null;
            }
            out.add(new LootOverride(pos, mode, null));
        }
        return new LootRules(rules.mode(), rules.table(), List.copyOf(out));
    }

    public static Component nowText(Now n) {
        return switch (n.kind()) {
            case STORED_TABLE -> Component.translatable("structworkshop.container.now.stored_table", n.table());
            case ITEMS -> Component.translatable("structworkshop.container.now.items", n.items());
            case EMPTY -> Component.translatable("structworkshop.container.now.empty");
            case TABLE -> Component.translatable("structworkshop.container.now.table", n.table());
            case UNTOUCHED -> Component.translatable("structworkshop.container.now.untouched");
        };
    }
}
