package pers.roinflam.structworkshop.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * 参数校验（设计 3.4）。错误不准保存，警告能保存。
 * 每条规则的文字键是 valid.&lt;规则名&gt;，中英文在基础语言文件里；args[0] 通常是字段路径。
 */
public final class EntryValidator {
    private EntryValidator() {
    }

    public static boolean hasErrors(List<FieldError> errors) {
        for (FieldError e : errors) {
            if (e.severity() == Severity.ERROR) {
                return true;
            }
        }
        return false;
    }

    public static List<FieldError> validate(StructureEntry e, ValidationContext ctx) {
        List<FieldError> out = new ArrayList<>();
        id(e, out);
        meta(e, out);
        placement(e, ctx, out);
        where(e, ctx, out);
        position(e, ctx, out);
        transform(e, out);
        terrain(e, ctx, out);
        blocks(e, ctx, out);
        loot(e, ctx, out);
        crossChecks(e, ctx, out);
        places(e, ctx, out);
        return out;
    }

    /** 跟放法走的字段（主放法用原路径，morePlaces 第 k 种的问题路径前面加 "morePlaces.k."，k 从 1 起）。 */
    public static boolean perPlacePath(String path) {
        return path.startsWith("position.") || path.equals("blocks.air") || path.equals("terrain.adapt")
                || path.startsWith("terrain.foundation.") || path.startsWith("terrain.clear.");
    }

    public static String placePath(int k, String path) {
        return k == 0 ? path : "morePlaces." + k + "." + path;
    }

    /** 「放在」多选（设计 3.3a）：种数上限、重复的放法；其余几种各按一个单放法条目查位置和地形。 */
    private static void places(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        List<StructureEntry.PlaceOption> all = e.places();
        if (all.size() > StructureEntry.MAX_PLACES) {
            out.add(FieldError.error("morePlaces", "valid.too_many", "morePlaces", s(StructureEntry.MAX_PLACES)));
        }
        for (int k = 1; k < all.size(); k++) {
            for (int j = 0; j < k; j++) {
                if (all.get(j).equals(all.get(k))) {
                    out.add(FieldError.warning("morePlaces", "valid.place_duplicate", s(k + 1), s(j + 1)));
                    break;
                }
            }
            StructureEntry view = e.onlyPlace(k);
            List<FieldError> sub = new ArrayList<>();
            position(view, ctx, sub);
            terrain(view, ctx, sub);
            for (FieldError fe : sub) {
                FieldError mapped = perPlacePath(fe.path())
                        ? new FieldError(placePath(k, fe.path()), fe.severity(), fe.key(), fe.args()) : fe;
                if (!out.contains(mapped)) {
                    out.add(mapped);
                }
            }
        }
    }

    // ---- 小工具 ----

    private static String s(Object o) {
        String t = String.valueOf(o);
        return t.length() > 256 ? t.substring(0, 256) : t;
    }

    private static void range(List<FieldError> out, String path, long v, long min, long max) {
        if (v < min || v > max) {
            out.add(FieldError.error(path, "valid.range", path, Long.toString(min), Long.toString(max)));
        }
    }

    private static void rangeF(List<FieldError> out, String path, float v, float min, float max) {
        if (Float.isNaN(v) || v < min || v > max) {
            out.add(FieldError.error(path, "valid.range", path, trim(min), trim(max)));
        }
    }

    private static String trim(float f) {
        return f == Math.rint(f) ? Integer.toString((int) f) : Float.toString(f);
    }

    private static void maxLen(List<FieldError> out, String path, String v, int max) {
        if (v.length() > max) {
            out.add(FieldError.error(path, "valid.too_long", path, Integer.toString(max)));
        }
    }

    private static void maxCount(List<FieldError> out, String path, int n, int max) {
        if (n > max) {
            out.add(FieldError.error(path, "valid.too_many", path, Integer.toString(max)));
        }
    }

    /** 「id」或「#标签」；语法不对返回 null。 */
    private static @Nullable ResourceLocation parseRef(String ref) {
        return ResourceLocation.tryParse(ref.startsWith("#") ? ref.substring(1) : ref);
    }

    /** 检查一个群系 / 方块引用：语法错是错误，注册表里没有只是警告（可能是别的整合包的模组）。 */
    private static void checkRef(List<FieldError> out, String path, String ref, boolean biome, ValidationContext ctx) {
        ResourceLocation rl = parseRef(ref);
        if (rl == null) {
            out.add(FieldError.error(path, "valid.bad_resource", s(ref)));
            return;
        }
        boolean tag = ref.startsWith("#");
        boolean known = biome ? (tag ? ctx.biomeTagKnown(rl) : ctx.biomeKnown(rl))
                : (tag ? ctx.blockTagKnown(rl) : ctx.blockKnown(rl));
        if (!known) {
            out.add(FieldError.warning(path, biome ? "valid.unknown_biome" : "valid.unknown_block", s(ref)));
        }
    }

    // ---- 各段 ----

    private static void id(StructureEntry e, List<FieldError> out) {
        if (!SwIds.validId(e.id())) {
            out.add(FieldError.error("id", "valid.bad_id", s(e.id())));
        }
    }

    private static void meta(StructureEntry e, List<FieldError> out) {
        StructureEntry.Meta m = e.meta();
        if (m.name().isBlank()) {
            out.add(FieldError.error("meta.name", "valid.required", "meta.name"));
        }
        maxLen(out, "meta.name", m.name(), 48);
        maxLen(out, "meta.description", m.description(), 256);
        maxLen(out, "meta.category", m.category(), 32);
        if (CategoryKeys.storedLooksWrong(m.category())) {
            // 只能是警告：旧版本不限制分类名，换 jar 不能让旧结构悄悄退出生成（设计 15.2）
            out.add(FieldError.warning("meta.category", "valid.bad_category", "meta.category"));
        }
        maxCount(out, "meta.tags", m.tags().size(), 8);
        for (String t : m.tags()) {
            if (t.length() > 16) {
                out.add(FieldError.error("meta.tags", "valid.too_long", "meta.tags", "16"));
                break;
            }
        }
        maxLen(out, "meta.author", m.author(), 32);
        maxLen(out, "meta.notes", m.notes(), 500);
    }

    private static void placement(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        StructureEntry.PlacementRules p = e.placement();
        range(out, "placement.spacing", p.spacing(), 2, 4096);
        range(out, "placement.separation", p.separation(), 0, 4095);
        if (p.spacing() <= p.separation()) {
            out.add(FieldError.error("placement.spacing", "valid.spacing_gt_separation"));
        }
        rangeF(out, "placement.chance", p.chance(), 0f, 1f);
        if (p.scale() != StructureEntry.PlacementRules.FOLLOW) {
            rangeF(out, "placement.scale", p.scale(), 0.25f, 8f);
        }
        range(out, "placement.salt", p.salt(), 0, Integer.MAX_VALUE);
        range(out, "placement.priority", p.priority(), -100, 100);
        range(out, "placement.weight", p.weight(), 1, 1000);
        range(out, "placement.minSpawnDistance", p.minSpawnDistance(), 0, 1000000);
        range(out, "placement.maxSpawnDistance", p.maxSpawnDistance(), 0, 1000000);
        if (p.maxSpawnDistance() != 0 && p.maxSpawnDistance() < p.minSpawnDistance()) {
            out.add(FieldError.error("placement.maxSpawnDistance", "valid.max_distance_lt_min"));
        }
        maxCount(out, "placement.avoid", p.avoid().size(), 16);
        for (StructureEntry.Avoid a : p.avoid()) {
            range(out, "placement.avoid", a.chunks(), 1, 16);
            if (!ctx.structureSetKnown(a.set())) {
                out.add(FieldError.warning("placement.avoid", "valid.unknown_set", a.set().toString()));
            }
        }
        range(out, "placement.avoidAll", p.avoidAll(), 0, 8);
        range(out, "placement.avoidOwn", p.avoidOwn(), 0, 16);
        maxCount(out, "placement.fixed", p.fixed().size(), 64);
        if (p.mode() == PlacementMode.FIXED && p.fixed().isEmpty()) {
            out.add(FieldError.error("placement.fixed", "valid.fixed_empty"));
        }
        for (StructureEntry.FixedPoint f : p.fixed()) {
            if (!ctx.dimensionKnown(f.dim())) {
                out.add(FieldError.warning("placement.fixed", "valid.unknown_dimension", f.dim().toString()));
            }
        }
        range(out, "placement.rings.count", p.rings().count(), 1, 128);
        range(out, "placement.rings.distance", p.rings().distance(), 1, 1024);
        range(out, "placement.rings.spread", p.rings().spread(), 1, 64);
    }

    private static void where(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        StructureEntry.Where w = e.where();
        maxCount(out, "where.dimensions", w.dimensions().size(), 32);
        maxCount(out, "where.excludeDimensions", w.excludeDimensions().size(), 32);
        maxCount(out, "where.biomes", w.biomes().size(), 64);
        maxCount(out, "where.excludeBiomes", w.excludeBiomes().size(), 64);
        for (ResourceLocation d : w.dimensions()) {
            if (!ctx.dimensionKnown(d)) {
                out.add(FieldError.warning("where.dimensions", "valid.unknown_dimension", d.toString()));
            }
        }
        for (ResourceLocation d : w.excludeDimensions()) {
            if (!ctx.dimensionKnown(d)) {
                out.add(FieldError.warning("where.excludeDimensions", "valid.unknown_dimension", d.toString()));
            }
        }
        for (String b : w.biomes()) {
            checkRef(out, "where.biomes", b, true, ctx);
        }
        for (String b : w.excludeBiomes()) {
            checkRef(out, "where.excludeBiomes", b, true, ctx);
        }
        if (ctx.biomeMatchCount(w) == 0) {
            out.add(FieldError.warning("where.biomes", "valid.no_biome_match"));
        }
    }

    private static void position(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        StructureEntry.PositionRules p = e.position();
        range(out, "position.minY", p.minY(), -2048, 2048);
        range(out, "position.maxY", p.maxY(), -2048, 2048);
        if (p.minY() > p.maxY()) {
            out.add(FieldError.error("position.maxY", "valid.min_le_max"));
        }
        range(out, "position.sink", p.sink(), -1, 64);
        range(out, "position.yOffset", p.yOffset(), -64, 64);
        range(out, "position.minWaterDepth", p.minWaterDepth(), 1, 256);
        range(out, "position.maxWaterDepth", p.maxWaterDepth(), 0, 256);
        if (p.maxWaterDepth() != 0 && p.maxWaterDepth() < p.minWaterDepth()) {
            out.add(FieldError.error("position.maxWaterDepth", "valid.min_le_max"));
        }
        range(out, "position.maxSlope", p.maxSlope(), -1, 64);
        range(out, "position.minCover", p.minCover(), 0, 64);
        rangeF(out, "position.solidRatio", p.solidRatio(), 0f, 1f);

        List<ResourceLocation> dims = e.where().dimensions();
        boolean manualRange = !p.autoRange() && !p.relativeToSeaLevel()
                && (p.heightMode() == HeightMode.UNDERGROUND || p.heightMode() == HeightMode.CAVE_FLOOR);
        for (ResourceLocation d : dims) {
            if (manualRange) {
                int lo = ctx.dimensionMinY(d), hi = ctx.dimensionMaxY(d);
                if ((lo != Integer.MIN_VALUE && p.minY() < lo) || (hi != Integer.MAX_VALUE && p.maxY() > hi)) {
                    out.add(FieldError.warning("position.minY", "valid.range_outside_dim", d.toString()));
                }
            }
            if (p.heightMode() == HeightMode.SURFACE && ctx.dimensionHasCeiling(d)) {
                out.add(FieldError.warning("position.heightMode", "valid.surface_in_ceiling", d.toString()));
            }
        }
    }

    private static void transform(StructureEntry e, List<FieldError> out) {
        if (e.transform().rotations().isEmpty()) {
            out.add(FieldError.error("transform.rotations", "valid.not_empty"));
        }
        if (e.transform().mirrors().isEmpty()) {
            out.add(FieldError.error("transform.mirrors", "valid.not_empty"));
        }
    }

    private static void terrain(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        StructureEntry.TerrainRules t = e.terrain();
        // 地基方块只在「用指定方块」时真正用到：这时找不到就放不了，算错误；
        // 别的地基方式下它只是个备用值，找不到（换了整合包）只提醒，不让整个结构停掉
        if (!ctx.blockKnown(t.foundation().block())) {
            String block = t.foundation().block().toString();
            out.add(t.foundation().mode() == FoundationMode.BLOCK
                    ? FieldError.error("terrain.foundation.block", "valid.unknown_block", block)
                    : FieldError.warning("terrain.foundation.block", "valid.unknown_block", block));
        }
        range(out, "terrain.foundation.maxDepth", t.foundation().maxDepth(), 1, 64);
        range(out, "terrain.clear.height", t.clear().height(), 0, 64);
        if (t.clear().mode() != ClearMode.NONE && t.stage() == WorkshopStage.NORMAL) {
            out.add(FieldError.warning("terrain.stage", "valid.clear_with_normal_stage"));
        }
        StructureEntry.PositionRules p = e.position();
        boolean inAir = p.heightMode() == HeightMode.SURFACE_OFFSET && p.maxY() > 0;
        boolean underground = p.heightMode() == HeightMode.UNDERGROUND || p.heightMode() == HeightMode.CAVE_FLOOR;
        if ((inAir || underground) && t.adapt() != TerrainAdjustment.NONE) {
            out.add(FieldError.warning("terrain.adapt", "valid.fit_in_air"));
        }
    }

    private static void blocks(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        StructureEntry.BlockRules b = e.blocks();
        rangeF(out, "blocks.integrity", b.integrity(), 0f, 1f);
        rangeF(out, "blocks.aging", b.aging(), 0f, 1f);
        maxCount(out, "blocks.integrityOnly", b.integrityOnly().size(), 32);
        maxCount(out, "blocks.ignore", b.ignore().size(), 64);
        maxCount(out, "blocks.replace", b.replace().size(), 32);
        for (String r : b.integrityOnly()) {
            checkRef(out, "blocks.integrityOnly", r, false, ctx);
        }
        for (String r : b.ignore()) {
            checkRef(out, "blocks.ignore", r, false, ctx);
        }
        for (StructureEntry.Replace r : b.replace()) {
            checkRef(out, "blocks.replace", r.from(), false, ctx);
            if (!ctx.blockKnown(r.to())) {
                out.add(FieldError.error("blocks.replace", "valid.unknown_block", r.to().toString()));
            } else if (ctx.blockForbidden(r.to())) {
                out.add(FieldError.error("blocks.replace", "valid.forbidden_block", r.to().toString()));
            }
            rangeF(out, "blocks.replace", r.chance(), 0f, 1f);
        }
    }

    private static void loot(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        StructureEntry.LootRules l = e.loot();
        if (l.mode() == LootMode.TABLE && !ctx.lootTableKnown(l.table())) {
            out.add(FieldError.warning("loot.table", "valid.unknown_loot", l.table().toString()));
        }
        maxCount(out, "loot.overrides", l.overrides().size(), StructureEntry.LootRules.MAX_OVERRIDES);
        // 坐标不是容器、同一坐标写了两条都只是警告：旧版本写得出这两种数据，错误级会让结构换了 jar 就不再生成（设计 15.3）
        Set<BlockPos> containers = new HashSet<>(e.template().containers());
        Set<BlockPos> seen = new HashSet<>();
        Set<BlockPos> dup = new HashSet<>();
        for (StructureEntry.LootOverride o : l.overrides()) {
            if (!containers.contains(o.pos())) {
                out.add(FieldError.warning("loot.overrides", "valid.stale_loot_pos", o.pos().toShortString()));
            }
            if (!seen.add(o.pos()) && dup.add(o.pos())) {
                out.add(FieldError.warning("loot.overrides", "valid.dup_loot_pos", o.pos().toShortString()));
            }
            if (o.mode() == LootMode.TABLE && o.table() != null && !ctx.lootTableKnown(o.table())) {
                out.add(FieldError.warning("loot.overrides", "valid.unknown_loot", o.table().toString()));
            }
        }
    }

    /** 和模板尺寸、和别的条目有关的警告。 */
    private static void crossChecks(StructureEntry e, ValidationContext ctx, List<FieldError> out) {
        int longest = Math.max(e.template().size().getX(), e.template().size().getZ());
        int limit = ctx.limits().naturalMaxHorizontal();
        if (longest > limit) {
            out.add(FieldError.warning("template.size", "valid.too_big_natural", Integer.toString(limit)));
        }
        if ((long) e.placement().spacing() * 16 < longest) {
            out.add(FieldError.warning("placement.spacing", "valid.spacing_lt_size", Integer.toString(longest)));
        }
        for (StructureEntry o : ctx.others()) {
            if (o.enabled() && !o.id().equals(e.id())
                    && o.placement().spacing() == e.placement().spacing()
                    && o.placement().separation() == e.placement().separation()
                    && o.placement().salt() == e.placement().salt()) {
                out.add(FieldError.warning("placement.salt", "valid.same_grid", s(o.id())));
                break;
            }
        }
    }
}
