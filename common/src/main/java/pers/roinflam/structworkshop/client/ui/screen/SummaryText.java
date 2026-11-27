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

/**
 * 由参数拼出的大白话：生成摘要一句话、简易页的估算行、「可能被自家其它结构挤掉约 X%」。
 * 只用 Component，不碰客户端类，GameTest 里能直接测。
 */
public final class SummaryText {
    /** 启用条目超过这个数时加一句「结构很多时会互相挤占位置」。 */
    public static final int CROWDED = 30;

    private SummaryText() {
    }

    /** 生成摘要（例：在主世界的海滩、平原地表生成，普通（约每 512 格最多一个），自动垫平地基，会随机旋转。）。 */
    public static Component sentence(StructureEntry e) {
        if (!e.enabled()) {
            return Names.t("overview.disabled");
        }
        MutableComponent where = whereText(e);
        List<Component> parts = new ArrayList<>();
        parts.add(rarityText(e));
        // 多选时只要有一种是地表 / 水底就说贴合地形，和简易页一样按那几种合起来认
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

    /** 「在主世界的海滩、平原地表生成」这半句。 */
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
            // 「放在」多选：每种各自的说法连起来，「地表、水面」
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

    /** 「普通（约每 512 格最多一个）」「在 3 个固定坐标」「全世界 3 个，环形分布」。 */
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

    /** 一位小数（整数不带小数点）。 */
    public static String fmt1(double v) {
        double r = Math.round(v * 10.0) / 10.0;
        return r == Math.rint(r) ? Long.toString((long) r) : String.format(java.util.Locale.ROOT, "%.1f", r);
    }

    /** 有效间距（格）：spacing × 16 / √chance，取整。 */
    public static int effectiveBlocks(int spacing, float chance) {
        return (int) Math.round(spacing * 16.0 / Math.sqrt(Math.max(chance, 0.0001)));
    }

    /** 两个之间至少隔多少格：(separation + 1) × 16。 */
    public static int minGapBlocks(int separation) {
        return (separation + 1) * 16;
    }

    /** 每 1000×1000 格的网格候选数：3906.25 / spacing² × chance。 */
    public static double perMillion(int spacing, float chance) {
        return 3906.25 / ((double) spacing * spacing) * chance;
    }

    /** 估算一行：「大约每 S×S 格最多一个，两个至少隔 M 格（还要满足群系和地形，实际会更少）」。 */
    public static Component estimateLine(StructureEntry e) {
        StructureEntry.PlacementRules p = e.placement();
        int s = effectiveBlocks(p.spacing(), p.chance());
        return Names.t("simple.estimate", s, minGapBlocks(p.separation()));
    }

    /** 「约每 512 格最多一个」后面接「和沙漠神殿、雪屋差不多」（只有对得上原版参照的档才有）。 */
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

    /**
     * 「可能被自家其它结构挤掉约 X%」的 X（设计 5.5 的静态估计）：只算网格分布的、启用的、维度有交集的条目；
     * 摘要里没有优先级，一律按「优先级相同」估；r = ceil((W + 24) / 16) + 1，K = Σ (2r + 1)² × chanceB / spacingB²，
     * 胜出概率约 1 / (1 + K)。没算群系，实际通常更少。
     */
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
