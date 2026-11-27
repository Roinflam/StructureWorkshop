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

/**
 * 容器页背后的数据（设计 15.3「容器清单」）：每个容器现在会怎样、四选一对应哪一项、改了以后单设列表长什么样、
 * 底下的统计。只用清单和 loot.* 字段算，不碰客户端类，GameTest 直接测。
 *
 * <p>放置时的规则和 {@code Placer.loadBlockEntity} 一致：有单设看单设、没有跟整体；整体设置只管能用战利品表的容器，
 * 只有物品的容器只认单设的「清空」，单设成「战利品表」也照原样放。
 */
public final class ContainerModel {
    private ContainerModel() {
    }

    /** 容器页上的四选一。FOLLOW = 单设列表里没有这个坐标。 */
    public enum Choice { FOLLOW, KEEP, TABLE, EMPTY }

    /** 「现在：…」那一行是哪一种。 */
    public enum NowKind {
        /** 原样，模板里自带一张战利品表（存下时就有）。 */
        STORED_TABLE,
        /** 原样，里面有物品。 */
        ITEMS,
        /** 空的（原样且没有东西，或被清空）。 */
        EMPTY,
        /** 用战利品表（每次生成重新抽）。 */
        TABLE,
        /** 跟随整体、整体是战利品表或清空，可这个容器只有物品，整体设置管不到它，照原样放。 */
        UNTOUCHED
    }

    /** table 只在 STORED_TABLE / TABLE 时有值；items 是 ITEMS 时的物品件数。 */
    public record Now(NowKind kind, String table, int items) {
    }

    /** 清单里的一个容器。effect 是放下时的实际效果（只有物品的容器不会是 TABLE）。 */
    public record Row(ContainerInfo info, @Nullable LootOverride override, Choice choice, LootMode effect, Now now) {
        /** 「战利品表」这一项能不能选：只有能用战利品表的容器可以。 */
        public boolean tableAllowed() {
            return info.lootable();
        }
    }

    /**
     * 统计行。listed 是清单里列出的个数，total 是模板里实际的容器数（不含方块缺失的），
     * table / empty / keep 按实际效果数（跟随整体却不受整体管的算进 keep），custom 是列出的容器里单设过的个数，
     * missing 是方块缺失、放置时整格跳过的容器个数。
     */
    public record Stats(int listed, int total, int table, int empty, int keep, int custom, int missing) {
        /** 容器多于清单上限、后面的没列出来（界面写「只列出前 N 个，其余跟随整体」）。 */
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

    /** 放下时的实际效果。 */
    public static LootMode effect(LootRules rules, ContainerInfo c, @Nullable LootOverride o) {
        if (c.lootable()) {
            return rules.modeFor(o);
        }
        return o != null && o.mode() == LootMode.EMPTY ? LootMode.EMPTY : LootMode.KEEP;
    }

    /** 「现在：…」。 */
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

    /**
     * @param templateContainers 详情里 template.containers 的个数（含方块缺失的格），用来算 missing
     */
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

    /** 这个坐标还能不能新加单设：已经单设过的随便改；没设过的要看列表满没满。 */
    public static boolean canSet(LootRules rules, BlockPos pos) {
        return rules.overrides().size() < LootRules.MAX_OVERRIDES || rules.byPos().containsKey(pos);
    }

    /**
     * 四选一写回：FOLLOW 删掉这个坐标的所有项；别的改成对应模式，原来带的表留着（切回「战利品表」还记得），
     * 没设过的加在末尾、不带表。一个坐标只留一条。列表已满又是新坐标时返回 null（加不进去）。
     */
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

    /** 「选表…」选好了：这个容器改成「战利品表」并带上这张表。列表已满又是新坐标时返回 null。 */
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
                // 放在原来第一条的位置上，模式换掉、表沿用最后生效的那条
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

    /** 「现在：…」的文字。 */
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
