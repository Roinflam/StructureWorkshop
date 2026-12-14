package pers.roinflam.structworkshop.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.data.StructureEntry.BlockRules;
import pers.roinflam.structworkshop.platform.PlatformBiomeTags;
import pers.roinflam.structworkshop.data.StructureEntry.Clear;
import pers.roinflam.structworkshop.data.StructureEntry.Foundation;
import pers.roinflam.structworkshop.data.StructureEntry.PlaceOption;
import pers.roinflam.structworkshop.data.StructureEntry.PlacementRules;
import pers.roinflam.structworkshop.data.StructureEntry.PositionRules;
import pers.roinflam.structworkshop.data.StructureEntry.TerrainRules;

// 客户端简易页和服务端保存共用这一份，档位才和文件里的值一致。
// with 之后 of 必须读得回来；手动改成别的值则返回 empty，界面显示「自定义」。
public final class SimpleMappings {
    private SimpleMappings() {
    }

    public record BiomeCard(String key, String tag) {
        // tag 是 Forge 的写法，别的加载器上通用标签不在 forge: 下，所以写进条目和比对都走这里
        public String ref() {
            return PlatformBiomeTags.get().cardTag(key).orElse(tag);
        }
    }

    // key 对应语言键 biome.card.<key>
    public static final List<BiomeCard> BIOME_CARDS = List.of(
            new BiomeCard("plains", "#forge:is_plains"),
            new BiomeCard("forest", "#minecraft:is_forest"),
            new BiomeCard("taiga", "#minecraft:is_taiga"),
            new BiomeCard("jungle", "#minecraft:is_jungle"),
            new BiomeCard("savanna", "#minecraft:is_savanna"),
            new BiomeCard("desert", "#forge:is_desert"),
            new BiomeCard("badlands", "#minecraft:is_badlands"),
            new BiomeCard("swamp", "#forge:is_swamp"),
            new BiomeCard("snowy", "#forge:is_snowy"),
            new BiomeCard("hill", "#minecraft:is_hill"),
            new BiomeCard("beach", "#minecraft:is_beach"),
            new BiomeCard("river", "#minecraft:is_river"),
            new BiomeCard("ocean", "#minecraft:is_ocean"),
            new BiomeCard("deep_ocean", "#minecraft:is_deep_ocean"),
            new BiomeCard("mushroom", "#forge:is_mushroom"),
            new BiomeCard("cave", "#forge:is_cave"),
            new BiomeCard("nether", "#minecraft:is_nether"),
            new BiomeCard("end", "#minecraft:is_end"),
            new BiomeCard("mountain", "#minecraft:is_mountain"));

    public static Optional<Rarity> rarityOf(StructureEntry e) {
        PlacementRules p = e.placement();
        if (p.mode() != PlacementMode.GRID) {
            return Optional.empty();
        }
        for (Rarity r : Rarity.values()) {
            if (r.spacing() == p.spacing() && r.separation() == p.separation()) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }

    public static StructureEntry withRarity(StructureEntry e, Rarity r) {
        PlacementRules p = e.placement();
        return e.withPlacement(new PlacementRules(PlacementMode.GRID, r.spacing(), r.separation(), p.spread(),
                p.chance(), p.salt(), p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(), p.avoid(),
                p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), p.scale()));
    }

    public static Optional<SimplePlace> placeOf(StructureEntry e) {
        PositionRules p = e.position();
        PlaceAir air = e.blocks().air();
        switch (p.heightMode()) {
            case SURFACE:
                if (p.water() == WaterRule.LAND_ONLY && air == PlaceAir.CLEAR) {
                    return Optional.of(SimplePlace.SURFACE);
                }
                if (p.water() == WaterRule.UNDERWATER && air == PlaceAir.KEEP_FLUIDS) {
                    return Optional.of(SimplePlace.SEABED);
                }
                return Optional.empty();
            case WATER_SURFACE:
                return air == PlaceAir.KEEP_FLUIDS ? Optional.of(SimplePlace.WATER_SURFACE) : Optional.empty();
            case SURFACE_OFFSET:
                return air == PlaceAir.CLEAR ? Optional.of(SimplePlace.SKY) : Optional.empty();
            case UNDERGROUND:
                return air == PlaceAir.CLEAR ? Optional.of(SimplePlace.UNDERGROUND) : Optional.empty();
            case CAVE_FLOOR:
                return air == PlaceAir.CLEAR ? Optional.of(SimplePlace.CAVE) : Optional.empty();
            default:
                return Optional.empty();
        }
    }

    // 地表 / 水底互相切换时保留当前的贴合地形；从别的放法切进来用这一档的默认
    public static StructureEntry withPlace(StructureEntry e, SimplePlace place) {
        Optional<SimplePlace> was = placeOf(e);
        boolean fitMeaningful = was.isPresent() && (was.get() == SimplePlace.SURFACE || was.get() == SimplePlace.SEABED);
        PositionRules p = e.position();
        BlockRules b = e.blocks();
        TerrainRules t = e.terrain();
        Clear noClear = new Clear(ClearMode.NONE, t.clear().height());
        Foundation noFoundation = new Foundation(FoundationMode.NONE, t.foundation().block(), t.foundation().maxDepth());
        switch (place) {
            case SURFACE -> {
                p = pos(p, HeightMode.SURFACE, WaterRule.LAND_ONLY, p.minY(), p.maxY(), p.autoRange(), p.minWaterDepth());
                b = air(b, PlaceAir.CLEAR);
                t = new TerrainRules(fitMeaningful ? t.adapt() : TerrainAdjustment.BEARD_THIN, t.stage(),
                        fitMeaningful ? t.foundation()
                                : new Foundation(FoundationMode.TERRAIN, t.foundation().block(), t.foundation().maxDepth()),
                        new Clear(ClearMode.VEGETATION, 24), t.fit());
            }
            case SEABED -> {
                p = pos(p, HeightMode.SURFACE, WaterRule.UNDERWATER, p.minY(), p.maxY(), p.autoRange(), 3);
                b = air(b, PlaceAir.KEEP_FLUIDS);
                t = new TerrainRules(fitMeaningful ? t.adapt() : TerrainAdjustment.NONE, t.stage(),
                        fitMeaningful ? t.foundation() : noFoundation, noClear, t.fit());
            }
            case WATER_SURFACE -> {
                p = pos(p, HeightMode.WATER_SURFACE, p.water(), p.minY(), p.maxY(), p.autoRange(), p.minWaterDepth());
                b = air(b, PlaceAir.KEEP_FLUIDS);
                t = new TerrainRules(TerrainAdjustment.NONE, t.stage(), noFoundation, noClear, t.fit());
            }
            case SKY -> {
                p = pos(p, HeightMode.SURFACE_OFFSET, p.water(), 20, 60, p.autoRange(), p.minWaterDepth());
                b = air(b, PlaceAir.CLEAR);
                t = new TerrainRules(TerrainAdjustment.NONE, t.stage(), noFoundation, noClear, t.fit());
            }
            case UNDERGROUND -> {
                p = pos(p, HeightMode.UNDERGROUND, p.water(), p.minY(), p.maxY(), true, p.minWaterDepth());
                b = air(b, PlaceAir.CLEAR);
                t = new TerrainRules(TerrainAdjustment.NONE, t.stage(), noFoundation, noClear, t.fit());
            }
            case CAVE -> {
                p = pos(p, HeightMode.CAVE_FLOOR, p.water(), p.minY(), p.maxY(), true, p.minWaterDepth());
                b = air(b, PlaceAir.CLEAR);
                t = new TerrainRules(TerrainAdjustment.NONE, t.stage(), noFoundation, noClear, t.fit());
            }
        }
        return e.withPosition(p).withBlocks(b).withTerrain(t);
    }

    public static Optional<List<SimplePlace>> placesOf(StructureEntry e) {
        List<SimplePlace> out = new ArrayList<>();
        for (int k = 0; k < e.placeCount(); k++) {
            Optional<SimplePlace> p = placeOf(e.onlyPlace(k));
            if (p.isEmpty()) {
                return Optional.empty();
            }
            out.add(p.get());
        }
        return Optional.of(out);
    }

    // 现有放法里有简易页表示不了的，点哪张就整个换成只放那一种，和单选一致
    public static StructureEntry togglePlace(StructureEntry e, SimplePlace place) {
        Optional<List<SimplePlace>> cur = placesOf(e);
        if (cur.isEmpty()) {
            return withPlace(e.withMorePlaces(List.of()), place);
        }
        List<PlaceOption> all = new ArrayList<>(e.places());
        int at = cur.get().indexOf(place);
        if (at >= 0) {
            if (all.size() <= 1) {
                return e;
            }
            all.remove(at);
            return e.withPlaces(all);
        }
        if (all.size() >= StructureEntry.MAX_PLACES) {
            return e;
        }
        all.add(withPlace(e.onlyPlace(0), place).primaryPlace());
        return e.withPlaces(all);
    }

    // fn 只能改跟放法走的字段，共用字段不要碰
    public static StructureEntry mapPlaces(StructureEntry e, Predicate<SimplePlace> which,
                                           UnaryOperator<StructureEntry> fn) {
        List<PlaceOption> all = new ArrayList<>(e.places());
        for (int k = 0; k < all.size(); k++) {
            StructureEntry view = e.onlyPlace(k);
            Optional<SimplePlace> p = placeOf(view);
            if (p.isPresent() && which.test(p.get())) {
                all.set(k, fn.apply(view).primaryPlace());
            }
        }
        return e.withPlaces(all);
    }

    public static Optional<StructureEntry> firstPlace(StructureEntry e, Predicate<SimplePlace> which) {
        for (int k = 0; k < e.placeCount(); k++) {
            StructureEntry view = e.onlyPlace(k);
            Optional<SimplePlace> p = placeOf(view);
            if (p.isPresent() && which.test(p.get())) {
                return Optional.of(view);
            }
        }
        return Optional.empty();
    }

    public static boolean fitApplies(SimplePlace p) {
        return p == SimplePlace.SURFACE || p == SimplePlace.SEABED;
    }

    public static Optional<SimpleFit> fitOfPlaces(StructureEntry e) {
        Optional<SimpleFit> out = Optional.empty();
        for (int k = 0; k < e.placeCount(); k++) {
            StructureEntry view = e.onlyPlace(k);
            Optional<SimplePlace> p = placeOf(view);
            if (p.isEmpty() || !fitApplies(p.get())) {
                continue;
            }
            Optional<SimpleFit> f = fitOf(view);
            if (f.isEmpty() || (out.isPresent() && out.get() != f.get())) {
                return Optional.empty();
            }
            out = f;
        }
        return out;
    }

    public static StructureEntry withFitPlaces(StructureEntry e, SimpleFit fit) {
        return mapPlaces(e, SimpleMappings::fitApplies, v -> withFit(v, fit));
    }

    public static Optional<GroundReq> groundOfPlaces(StructureEntry e) {
        Optional<GroundReq> out = Optional.empty();
        for (int k = 0; k < e.placeCount(); k++) {
            Optional<GroundReq> g = groundOf(e.onlyPlace(k));
            if (g.isEmpty() || (out.isPresent() && out.get() != g.get())) {
                return Optional.empty();
            }
            out = g;
        }
        return out;
    }

    public static StructureEntry withGroundPlaces(StructureEntry e, GroundReq g) {
        List<PlaceOption> all = new ArrayList<>(e.places());
        for (int k = 0; k < all.size(); k++) {
            all.set(k, withGround(e.onlyPlace(k), g).primaryPlace());
        }
        return e.withPlaces(all);
    }

    private static PositionRules pos(PositionRules p, HeightMode mode, WaterRule water, int minY, int maxY,
                                     boolean autoRange, int minWaterDepth) {
        return new PositionRules(mode, p.sample(), minY, maxY, autoRange, p.relativeToSeaLevel(), p.sink(),
                p.yOffset(), water, minWaterDepth, p.maxWaterDepth(), p.maxSlope(), p.minCover(), p.solidRatio(),
                p.needHeadroom());
    }

    private static BlockRules air(BlockRules b, PlaceAir air) {
        return new BlockRules(air, b.overwrite(), b.integrity(), b.integrityOnly(), b.protectBlockEntities(),
                b.aging(), b.waterlog(), b.ignore(), b.replace());
    }

    public static Optional<SimpleFit> fitOf(StructureEntry e) {
        TerrainAdjustment a = e.terrain().adapt();
        FoundationMode f = e.terrain().foundation().mode();
        if (a == TerrainAdjustment.BEARD_THIN && f == FoundationMode.TERRAIN) {
            return Optional.of(SimpleFit.AUTO);
        }
        if (a == TerrainAdjustment.BURY && f == FoundationMode.NONE) {
            return Optional.of(SimpleFit.BURY);
        }
        if (a == TerrainAdjustment.NONE && f == FoundationMode.NONE) {
            return Optional.of(SimpleFit.AS_IS);
        }
        return Optional.empty();
    }

    public static StructureEntry withFit(StructureEntry e, SimpleFit fit) {
        TerrainRules t = e.terrain();
        TerrainAdjustment adapt;
        FoundationMode mode;
        switch (fit) {
            case AUTO -> {
                adapt = TerrainAdjustment.BEARD_THIN;
                mode = FoundationMode.TERRAIN;
            }
            case BURY -> {
                adapt = TerrainAdjustment.BURY;
                mode = FoundationMode.NONE;
            }
            default -> {
                adapt = TerrainAdjustment.NONE;
                mode = FoundationMode.NONE;
            }
        }
        return e.withTerrain(new TerrainRules(adapt, t.stage(),
                new Foundation(mode, t.foundation().block(), t.foundation().maxDepth()), t.clear(), t.fit()));
    }

    public static Optional<GroundReq> groundOf(StructureEntry e) {
        return switch (e.position().maxSlope()) {
            case 3 -> Optional.of(GroundReq.FLAT);
            case 8 -> Optional.of(GroundReq.NORMAL);
            case -1 -> Optional.of(GroundReq.ANY);
            default -> Optional.empty();
        };
    }

    public static StructureEntry withGround(StructureEntry e, GroundReq g) {
        int slope = switch (g) {
            case FLAT -> 3;
            case NORMAL -> 8;
            case ANY -> -1;
        };
        PositionRules p = e.position();
        return e.withPosition(new PositionRules(p.heightMode(), p.sample(), p.minY(), p.maxY(), p.autoRange(),
                p.relativeToSeaLevel(), p.sink(), p.yOffset(), p.water(), p.minWaterDepth(), p.maxWaterDepth(), slope,
                p.minCover(), p.solidRatio(), p.needHeadroom()));
    }

    private static float[] tier(IntegrityTier t) {
        return switch (t) {
            case INTACT -> new float[]{1.0f, 0.0f};
            case WORN -> new float[]{0.97f, 0.15f};
            case WEATHERED -> new float[]{0.88f, 0.35f};
            case RUINED -> new float[]{0.65f, 0.6f};
        };
    }

    public static Optional<IntegrityTier> integrityOf(StructureEntry e) {
        BlockRules b = e.blocks();
        for (IntegrityTier t : IntegrityTier.values()) {
            float[] v = tier(t);
            if (Math.abs(b.integrity() - v[0]) < 1e-4f && Math.abs(b.aging() - v[1]) < 1e-4f) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    public static StructureEntry withIntegrity(StructureEntry e, IntegrityTier t) {
        float[] v = tier(t);
        BlockRules b = e.blocks();
        return e.withBlocks(new BlockRules(b.air(), b.overwrite(), v[0], b.integrityOnly(),
                b.protectBlockEntities(), v[1], b.waterlog(), b.ignore(), b.replace()));
    }

    public static boolean randomRotation(StructureEntry e) {
        return new HashSet<>(e.transform().rotations()).containsAll(StructureEntry.Transform.ALL_ROTATIONS);
    }

    public static StructureEntry withRandomRotation(StructureEntry e, boolean on) {
        List<Rotation> rotations = on ? StructureEntry.Transform.ALL_ROTATIONS : List.of(Rotation.NONE);
        List<Mirror> mirrors = e.transform().mirrors();
        return e.withTransform(new StructureEntry.Transform(rotations, mirrors));
    }

    // 抓取相关的选项（空气、实体、忽略方块等）不在条目里，由抓取流程自己读表单
    public static StructureEntry applySaveForm(StructureEntry defaults, SaveForm form) {
        StructureEntry e = defaults;
        StructureEntry.Meta m = e.meta();
        String name = form.name().isBlank() ? m.name() : form.name();
        e = e.withMeta(new StructureEntry.Meta(name, form.description(), form.category(), form.tags(), m.author(),
                m.notes(), m.created(), m.modified(), m.modifiedBy()));
        e = e.withEnabled(form.generate());
        e = withRarity(e, form.rarity());
        e = withPlace(e, form.place());
        PositionRules p = e.position();
        e = e.withPosition(new PositionRules(p.heightMode(), p.sample(), p.minY(), p.maxY(), p.autoRange(),
                p.relativeToSeaLevel(), form.sink(), p.yOffset(), p.water(), p.minWaterDepth(), p.maxWaterDepth(),
                p.maxSlope(), p.minCover(), p.solidRatio(), p.needHeadroom()));
        StructureEntry.Where w = e.where();
        List<ResourceLocation> dims = form.dims().isEmpty() ? w.dimensions() : form.dims();
        e = e.withWhere(new StructureEntry.Where(dims, w.excludeDimensions(), List.copyOf(form.biomes()),
                w.excludeBiomes(), w.biomeCheck()));
        return e;
    }
}
