package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Choice;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Row;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Stats;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.StructureEntry.LootRules;

/**
 * 容器页（规格 7.2）每一组怎么显示、页签下标怎么排：只用 {@link ContainerModel} 的结果算，不碰客户端类，GameTest 直接测。
 */
public final class ContainerPage {
    private ContainerPage() {
    }

    public static final int SIMPLE_OVERVIEW = 0, SIMPLE_GEN = 1, SIMPLE_CONTAINERS = 2;
    public static final int PRO_OVERVIEW = 0, PRO_SPREAD = 1, PRO_POSITION = 2, PRO_PLACING = 3, PRO_CONTAINERS = 4,
            PRO_ADVANCED = 5;

    /** 切到专业模式时停在哪一页：概览、容器各自对应，其余到「分布」。 */
    public static int toPro(int simpleTab) {
        return switch (simpleTab) {
            case SIMPLE_OVERVIEW -> PRO_OVERVIEW;
            case SIMPLE_CONTAINERS -> PRO_CONTAINERS;
            default -> PRO_SPREAD;
        };
    }

    /** 切回简易模式时停在哪一页。 */
    public static int toSimple(int proTab) {
        return switch (proTab) {
            case PRO_OVERVIEW -> SIMPLE_OVERVIEW;
            case PRO_CONTAINERS -> SIMPLE_CONTAINERS;
            default -> SIMPLE_GEN;
        };
    }

    /**
     * 一个容器那一组的显示状态。full：单设列表已满、这个容器又没单设过，除「跟随整体」外三项都禁用；
     * table / defaultTable：选了战利品表时表 ID 那一行写什么、是不是默认表。
     */
    public record Card(Choice choice, boolean tableAllowed, boolean full, boolean showTable, String table,
                       boolean defaultTable) {
    }

    public static Card card(LootRules rules, Row row) {
        boolean own = row.override() != null && row.override().table() != null;
        String table = own ? row.override().table().toString() : rules.table().toString();
        return new Card(row.choice(), row.tableAllowed(), !ContainerModel.canSet(rules, row.info().pos()),
                row.choice() == Choice.TABLE, table, !own);
    }

    /** 默认战利品表有没有人用：整体是战利品表，或者有单设成战利品表却没选表的容器。用不到时那一行禁用。 */
    public static boolean defaultTableUsed(LootRules rules, List<Row> rows) {
        if (rules.mode() == LootMode.TABLE) {
            return true;
        }
        for (Row r : rows) {
            if (r.choice() == Choice.TABLE && r.tableAllowed() && (r.override() == null || r.override().table() == null)) {
                return true;
            }
        }
        return false;
    }

    /** 清单里这个坐标是第几个；没列出来返回 -1。 */
    public static int indexOf(List<ContainerInfo> items, @Nullable BlockPos pos) {
        if (pos == null) {
            return -1;
        }
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).pos().equals(pos)) {
                return i;
            }
        }
        return -1;
    }

    /** 统计区的一行：语言键（screens 文件里 structworkshop. 之后的部分）和参数。 */
    public record Line(String key, Object... args) {
    }

    /** 页底统计：总数和用表、清空的个数，再按需加截断、单设已满、方块缺失三行。 */
    public static List<Line> footer(LootRules rules, Stats s, int listMax) {
        List<Line> out = new ArrayList<>();
        out.add(new Line("container.stats", s.total(), s.table(), s.empty()));
        if (s.truncated()) {
            out.add(new Line("container.truncated", listMax));
        }
        if (rules.overrides().size() >= LootRules.MAX_OVERRIDES) {
            out.add(new Line("container.full", LootRules.MAX_OVERRIDES));
        }
        if (s.missing() > 0) {
            out.add(new Line("container.missing", s.missing()));
        }
        return out;
    }
}
