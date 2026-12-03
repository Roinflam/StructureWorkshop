package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.PlacementKind;

/**
 * 结构详情的「分布」页：内容都属于结构集（一个结构在几个集里时上面选集）。按集的摆放方式分四种：
 * 网格（含自己另存间距的）、环形、别的摆放；不在集里的整页一句说明。
 */
final class NativeSpreadTab {
    private final NativeDetailPanel panel;
    private final NativeClientState st = NativeClientState.get();
    private final NativeStructureSummary s;

    NativeSpreadTab(NativeDetailPanel panel, NativeStructureSummary s) {
        this.panel = panel;
        this.s = s;
    }

    void build(SwPanel p) {
        if (s.sets().isEmpty()) {
            p.add(new SwLabel(Names.t("native.spread.no_set")).color(Tone.SECONDARY));
            return;
        }
        ResourceLocation set = panel.spreadSet();
        if (s.sets().size() > 1) {
            p.add(setPicker(set));
        }
        NativeParamRows rows = panel.rows(new Key(NativeKind.SET, set));
        NativeDetail d = rows.detail();
        if (d == null) {
            p.add(new SwLabel(Names.t("native.loading")).color(Tone.HINT));
            return;
        }
        header(p, set, d);
        if (d.takenOver()) {
            p.add(new SwLabel(Names.t("native.spread.taken_over")).tone(SwLabel.Tone.WARNING));
        }
        NativeSpreadRows r = new NativeSpreadRows(rows);
        PlacementKind kind = d.placement();
        List<NativeGroups.Group> groups = new ArrayList<>();
        switch (kind) {
            case RANDOM_SPREAD, RANDOM_SPREAD_OWN -> {
                boolean own = kind == PlacementKind.RANDOM_SPREAD_OWN;
                groups.add(new NativeGroups.Group("spread.spacing", Names.t("native.section.spacing"), g -> {
                    r.spacing(g, true);
                    r.separation(g, true);
                    r.scale(g);
                }));
                groups.add(new NativeGroups.Group("spread.chance", Names.t("native.section.chance"), g -> {
                    r.frequency(g);
                    r.spread(g);
                    r.salt(g);
                }));
                if (own) {
                    groups.add(new NativeGroups.Group("spread.placement", Names.t("native.section.placement"), g -> {
                        g.add(NativeSpreadRows.hint(Names.t("native.spread.own_hint")));
                        r.placementJson(g);
                    }));
                }
            }
            case RINGS -> {
                p.add(new SwLabel(Names.t("native.spread.rings_warn")).tone(SwLabel.Tone.WARNING));
                groups.add(new NativeGroups.Group("spread.rings", Names.t("native.section.rings"), g -> {
                    r.plainInt(g, "rings.distance", 0, 1023, Names.t("pro.unit.chunks"));
                    r.plainInt(g, "rings.count", 1, 4095, null);
                    r.plainInt(g, "rings.spread", 1, 1023, null);
                }));
                groups.add(new NativeGroups.Group("spread.chance", Names.t("native.section.chance"), g -> {
                    r.frequency(g);
                    r.salt(g);
                }));
            }
            default -> {
                boolean spacing = intField(d.placementJson(), "spacing") && intField(d.placementJson(), "separation");
                if (spacing) {
                    groups.add(new NativeGroups.Group("spread.spacing", Names.t("native.section.spacing"), g -> {
                        r.spacing(g, true);
                        r.separation(g, true);
                        r.scale(g);
                    }));
                }
                groups.add(new NativeGroups.Group("spread.chance", Names.t("native.section.chance"), g -> {
                    r.frequency(g);
                    r.salt(g);
                }));
                groups.add(new NativeGroups.Group("spread.placement", Names.t("native.section.placement"), g -> {
                    g.add(NativeSpreadRows.hint(Names.t("native.spread.other_hint", d.placementType())));
                    r.placementJson(g);
                }));
            }
        }
        NativeGroups.add(p, groups);
        NativeDetail.Exclusion ex = d.exclusion();
        if (ex != null) {
            p.add(new SwLabel(Names.t("native.spread.exclusion", ex.set().toString(), ex.chunks()))
                    .tone(SwLabel.Tone.INFO));
        }
    }

    private static boolean intField(JsonObject o, String key) {
        JsonElement e = o == null ? null : o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            return false;
        }
        double v = e.getAsDouble();
        return v == Math.rint(v);
    }

    private FieldRow setPicker(ResourceLocation current) {
        List<SwDropdown.Option<ResourceLocation>> opts = new ArrayList<>();
        for (ResourceLocation id : s.sets()) {
            opts.add(SwDropdown.Option.of(id, Component.literal(id.toString())));
        }
        SwDropdown<ResourceLocation> dd = new SwDropdown<>(opts, current, v -> {
            if (v != null) {
                panel.spreadSet(v);
            }
        });
        FieldRow fr = new FieldRow(Names.t("native.spread.set"), dd).showResetSlot(true).stackWhenPlain(true)
                .proColumns(ParamRows.adv());
        fr.compact(panel.libScreen().compactDensity());
        return fr;
    }

    /** 提示条写这些设置属于哪个集、几个结构共用；下面列同集的别的结构，点了跳过去。 */
    private void header(SwPanel p, ResourceLocation set, NativeDetail d) {
        int n = Math.max(1, d.members().size());
        p.add(new SwLabel(Names.t("native.spread.owner", set.toString(), n)).tone(SwLabel.Tone.INFO));
        List<SwChipGroup.Chip<ResourceLocation>> chips = new ArrayList<>();
        for (NativeDetail.Member m : d.members()) {
            if (!m.id().equals(s.id())) {
                chips.add(new SwChipGroup.Chip<>(m.id(), Component.literal(m.id().toString()),
                        SwChipGroup.ChipState.NORMAL, -1, false, false));
            }
        }
        if (chips.isEmpty()) {
            return;
        }
        SwChipGroup<ResourceLocation> group = new SwChipGroup<ResourceLocation>(id -> {
            if (st.structure(id) != null) {
                panel.view().select(NativeQuery.structureKey(id));
            }
        }, null, null).bars(ParamRows.adv());
        group.setChips(chips);
        p.add(group);
    }
}
