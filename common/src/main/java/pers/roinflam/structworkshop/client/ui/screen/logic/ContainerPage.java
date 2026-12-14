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

public final class ContainerPage {
    private ContainerPage() {
    }

    public static final int SIMPLE_OVERVIEW = 0, SIMPLE_GEN = 1, SIMPLE_CONTAINERS = 2;
    public static final int PRO_OVERVIEW = 0, PRO_SPREAD = 1, PRO_POSITION = 2, PRO_PLACING = 3, PRO_CONTAINERS = 4,
            PRO_ADVANCED = 5;

    public static int toPro(int simpleTab) {
        return switch (simpleTab) {
            case SIMPLE_OVERVIEW -> PRO_OVERVIEW;
            case SIMPLE_CONTAINERS -> PRO_CONTAINERS;
            default -> PRO_SPREAD;
        };
    }

    public static int toSimple(int proTab) {
        return switch (proTab) {
            case PRO_OVERVIEW -> SIMPLE_OVERVIEW;
            case PRO_CONTAINERS -> SIMPLE_CONTAINERS;
            default -> SIMPLE_GEN;
        };
    }

    public record Card(Choice choice, boolean tableAllowed, boolean full, boolean showTable, String table,
                       boolean defaultTable) {
    }

    public static Card card(LootRules rules, Row row) {
        boolean own = row.override() != null && row.override().table() != null;
        String table = own ? row.override().table().toString() : rules.table().toString();
        return new Card(row.choice(), row.tableAllowed(), !ContainerModel.canSet(rules, row.info().pos()),
                row.choice() == Choice.TABLE, table, !own);
    }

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

    public record Line(String key, Object... args) {
    }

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
