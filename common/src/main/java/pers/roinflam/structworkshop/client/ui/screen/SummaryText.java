package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.SimpleFit;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;

public final class SummaryText {
    public static final int CROWDED = 30;

    private SummaryText() {
    }

    public static Component sentence(StructureEntry e) {
        if (!e.enabled()) {
            return Names.t("overview.disabled");
        }
        MutableComponent where = whereText(e);
        List<Component> parts = new ArrayList<>();
        parts.add(rarityText(e));
        boolean fitMatters = SimpleMappings.firstPlace(e, SimpleMappings::fitApplies).isPresent();
        if (fitMatters) {
            Optional<SimpleFit> fit = SimpleMappings.fitOfPlaces(e);
            parts.add(fit.map(f -> Names.t("overview.summary.fit." + f.getSerializedName()))
                    .orElse(Names.t("overview.summary.fit.custom")));
        }
        parts.add(SimpleMappings.randomRotation(e) ? Names.t("overview.summary.rotate")
                : Names.t("overview.summary.no_rotate"));
        MutableComponent out = Component.empty().append(where);
        for (Component p : parts) {
            out.append(Names.t("overview.summary.sep")).append(p);
        }
        return out.append(Names.t("overview.summary.end"));
    }

    public static MutableComponent whereText(StructureEntry e) {
        List<Component> dims = new ArrayList<>();
        for (ResourceLocation d : e.where().dimensions()) {
            dims.add(Names.dim(d));
        }
        Component dimText = dims.isEmpty() ? Names.t("overview.summary.all_dims") : Names.joined(dims, 3);
        Component place = placeText(e);
        List<Component> biomes = new ArrayList<>();
        for (String b : e.where().biomes()) {
            biomes.add(Names.biome(b));
        }
        MutableComponent where;
        if (biomes.isEmpty()) {
            where = Names.t("overview.summary.where", dimText, place);
        } else {
            where = Names.t("overview.summary.where_biomes", dimText, Names.joined(biomes, 4), place);
        }
        if (!e.where().excludeBiomes().isEmpty()) {
            List<Component> ex = new ArrayList<>();
            for (String b : e.where().excludeBiomes()) {
                ex.add(Names.biome(b));
            }
            where.append(Names.t("overview.summary.except", Names.joined(ex, 3)));
        }
        return where;
    }

    private static Component placeText(StructureEntry e) {
        if (e.placeCount() > 1) {
            List<Component> parts = new ArrayList<>();
            for (int k = 0; k < e.placeCount(); k++) {
                parts.add(placeText(e.onlyPlace(k)));
            }
            return Names.joined(parts, StructureEntry.MAX_PLACES);
        }
        Optional<SimplePlace> p = SimpleMappings.placeOf(e);
        if (p.isPresent()) {
            return Names.t("overview.summary.place." + p.get().getSerializedName());
        }
        HeightMode m = e.position().heightMode();
        return Names.t("overview.summary.height." + m.getSerializedName());
    }

    public static Component rarityText(StructureEntry e) {
        StructureEntry.PlacementRules p = e.placement();
        if (p.mode() == PlacementMode.FIXED) {
            return Names.t("overview.summary.fixed", p.fixed().size());
        }
        if (p.mode() == PlacementMode.RINGS) {
            return Names.t("overview.summary.rings", p.rings().count());
        }
        Optional<Rarity> r = SimpleMappings.rarityOf(e);
        Component name = r.isPresent() ? Component.translatable(r.get().langKey())
                : Component.translatable(RarityBadge.of(p.mode(), p.spacing(), p.chance(), 0).rarity().langKey());
        return Names.t("overview.summary.rarity", name, effectiveBlocks(p.spacing(), p.chance()));
    }

    public static String fmt1(double v) {
        double r = Math.round(v * 10.0) / 10.0;
        return r == Math.rint(r) ? Long.toString((long) r) : String.format(java.util.Locale.ROOT, "%.1f", r);
    }

    public static int effectiveBlocks(int spacing, float chance) {
        return (int) Math.round(spacing * 16.0 / Math.sqrt(Math.max(chance, 0.0001)));
    }

    public static int minGapBlocks(int separation) {
        return (separation + 1) * 16;
    }

    // 3906.25 = (1000 / 16)²，spacing 以区块计
    public static double perMillion(int spacing, float chance) {
        return 3906.25 / ((double) spacing * spacing) * chance;
    }

    public static Component estimateLine(StructureEntry e) {
        StructureEntry.PlacementRules p = e.placement();
        int s = effectiveBlocks(p.spacing(), p.chance());
        return Names.t("simple.estimate", s, minGapBlocks(p.separation()));
    }

    public static Component densityLine(StructureEntry e) {
        StructureEntry.PlacementRules p = e.placement();
        MutableComponent out = Names.t("simple.density", effectiveBlocks(p.spacing(), p.chance()));
        Optional<Rarity> r = SimpleMappings.rarityOf(e);
        if (r.isPresent() && (r.get() == Rarity.COMMON || r.get() == Rarity.NORMAL || r.get() == Rarity.RARE)) {
            out.append(Names.t("overview.summary.sep"))
                    .append(Names.t("simple.like", Names.t("simple.like." + r.get().getSerializedName())));
        }
        return out;
    }

    // 只算网格分布、启用、维度有交集的条目；摘要里没有优先级，一律按优先级相同估，没算群系，实际通常更少
    public static int squeezePercent(StructureEntry self, Collection<EntrySummary> all) {
        if (self.placement().mode() != PlacementMode.GRID) {
            return 0;
        }
        int w = Math.max(self.template().size().getX(), self.template().size().getZ());
        int r = (int) Math.ceil((w + 24) / 16.0) + 1;
        double window = (2.0 * r + 1) * (2.0 * r + 1);
        double k = 0;
        for (EntrySummary s : all) {
            if (s.id().equals(self.id()) || !s.enabled() || s.mode() != PlacementMode.GRID || s.spacing() <= 0) {
                continue;
            }
            if (!dimsOverlap(self.where().dimensions(), s.dims())) {
                continue;
            }
            k += window * s.chance() / ((double) s.spacing() * s.spacing());
        }
        double lose = 1.0 - 1.0 / (1.0 + k);
        return (int) Math.round(lose * 100.0);
    }

    private static boolean dimsOverlap(List<ResourceLocation> a, List<ResourceLocation> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return true;
        }
        for (ResourceLocation x : a) {
            if (b.contains(x)) {
                return true;
            }
        }
        return false;
    }

    public static int enabledCount(Collection<EntrySummary> all) {
        int n = 0;
        for (EntrySummary s : all) {
            if (s.enabled()) {
                n++;
            }
        }
        return n;
    }
}
