package pers.roinflam.structworkshop.data;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.core.SwIds;

// 嵌套记录不叫 Blocks / Entities / Position，免得和原版同名类撞名
public record StructureEntry(int format, String id, int revision, boolean enabled,
                             Meta meta, TemplateInfo template, PlacementRules placement, Where where,
                             PositionRules position, Transform transform, TerrainRules terrain,
                             BlockRules blocks, EntityRules entities, LootRules loot,
                             List<PlaceOption> morePlaces, Origin origin) {

    public record Origin(String kind, String id, Vec3i size) {
        public static final String KIND_TEMPLATE = "template";
        public static final String KIND_STRUCTURE = "structure";
        public static final Origin NONE = new Origin("", "", Vec3i.ZERO);

        public String wire() {
            return kind.isEmpty() ? "" : kind + ":" + id;
        }
    }

    public record Meta(String name, String description, String category, List<String> tags, String author,
                       String notes, Instant created, Instant modified, String modifiedBy) {
        public static final Meta DEFAULT = new Meta("", "", "", List.of(), "", "", Instant.EPOCH, Instant.EPOCH, "");

        public Meta {
            // 文件里只写到秒，内存里也统一到秒，写出再读回才会逐字段相等
            created = created.truncatedTo(ChronoUnit.SECONDS);
            modified = modified.truncatedTo(ChronoUnit.SECONDS);
        }
    }

    public record TemplateInfo(String hash, Vec3i size, int blocks, int blockEntities, int entities, CaptureAir airMode,
                               int groundLayer, List<BlockPos> containers, List<String> missingBlocks) {
        public static final TemplateInfo DEFAULT = new TemplateInfo("", Vec3i.ZERO, 0, 0, 0, CaptureAir.SMART, 0,
                List.of(), List.of());
    }

    public record PlacementRules(PlacementMode mode, int spacing, int separation, RandomSpreadType spread, float chance,
                                 int salt, int priority, int weight, int minSpawnDistance, int maxSpawnDistance,
                                 List<Avoid> avoid, int avoidAll, int avoidOwn, List<FixedPoint> fixed, Rings rings,
                                 float scale) {
        // 取这个值时跟随统一倍率，不写进文件
        public static final float FOLLOW = -1f;
        public static final PlacementRules DEFAULT = new PlacementRules(PlacementMode.GRID, 32, 8,
                RandomSpreadType.LINEAR, 1.0f, 0, 0, 10, 0, 0, List.of(), 0, 0, List.of(), new Rings(3, 8, 3), FOLLOW);
    }

    public record Avoid(ResourceLocation set, int chunks) {
    }

    public record FixedPoint(ResourceLocation dim, int x, int z) {
    }

    public record Rings(int count, int distance, int spread) {
    }

    public record Where(List<ResourceLocation> dimensions, List<ResourceLocation> excludeDimensions,
                        List<String> biomes, List<String> excludeBiomes, BiomeCheck biomeCheck) {
        public static final Where DEFAULT = new Where(List.of(), List.of(), List.of(), List.of(), BiomeCheck.CENTER);
    }

    public record PositionRules(HeightMode heightMode, SampleMode sample, int minY, int maxY, boolean autoRange,
                                boolean relativeToSeaLevel, int sink, int yOffset, WaterRule water, int minWaterDepth,
                                int maxWaterDepth, int maxSlope, int minCover, float solidRatio, boolean needHeadroom) {
        public static final PositionRules DEFAULT = new PositionRules(HeightMode.SURFACE, SampleMode.AVERAGE, 0, 0,
                true, false, -1, 0, WaterRule.LAND_ONLY, 1, 0, 8, 4, 0.6f, true);
    }

    public record Transform(List<Rotation> rotations, List<Mirror> mirrors) {
        public static final List<Rotation> ALL_ROTATIONS = List.of(Rotation.NONE, Rotation.CLOCKWISE_90,
                Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90);
        public static final Transform DEFAULT = new Transform(ALL_ROTATIONS, List.of(Mirror.NONE));
    }

    public record TerrainRules(TerrainAdjustment adapt, WorkshopStage stage, Foundation foundation, Clear clear,
                               TerrainFit fit) {
        public static final TerrainRules DEFAULT = new TerrainRules(TerrainAdjustment.BEARD_THIN, WorkshopStage.LATE,
                Foundation.DEFAULT, Clear.DEFAULT, TerrainFit.ON);
    }

    public record Foundation(FoundationMode mode, ResourceLocation block, int maxDepth) {
        public static final Foundation DEFAULT = new Foundation(FoundationMode.TERRAIN,
                ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 24);
    }

    public record Clear(ClearMode mode, int height) {
        public static final Clear DEFAULT = new Clear(ClearMode.VEGETATION, 24);
    }

    public record BlockRules(PlaceAir air, OverwriteMode overwrite, float integrity, List<String> integrityOnly,
                             boolean protectBlockEntities, float aging, WaterlogMode waterlog, List<String> ignore,
                             List<Replace> replace) {
        public static final BlockRules DEFAULT = new BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 1.0f, List.of(),
                true, 0.0f, WaterlogMode.AUTO, List.of(), List.of());
    }

    public record Replace(String from, ResourceLocation to, float chance) {
    }

    public record EntityRules(EntityMode mode, boolean persistent) {
        public static final EntityRules DEFAULT = new EntityRules(EntityMode.KEEP, true);
    }

    // 单设优先于整体；整体设置只管能用战利品表的容器，只有物品的容器要清空得单设
    public record LootRules(LootMode mode, ResourceLocation table, List<LootOverride> overrides) {
        public static final LootRules DEFAULT = new LootRules(LootMode.KEEP,
                ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon"), List.of());
        public static final int MAX_OVERRIDES = 256;

        public Map<BlockPos, LootOverride> byPos() {
            Map<BlockPos, LootOverride> m = new HashMap<>();
            for (LootOverride o : overrides) {
                m.put(o.pos(), o);
            }
            return m;
        }

        public LootMode modeFor(@Nullable LootOverride o) {
            return o != null ? o.mode() : mode;
        }

        public ResourceLocation tableFor(@Nullable LootOverride o) {
            return o != null && o.table() != null ? o.table() : table;
        }

        public LootRules pruned(Collection<BlockPos> containers) {
            Set<BlockPos> keep = containers instanceof Set<BlockPos> s ? s : new HashSet<>(containers);
            List<LootOverride> left = new ArrayList<>(overrides.size());
            for (LootOverride o : overrides) {
                if (keep.contains(o.pos())) {
                    left.add(o);
                }
            }
            return left.size() == overrides.size() ? this : new LootRules(mode, table, List.copyOf(left));
        }
    }

    // pos 是旋转、镜像之前的模板内坐标。
    // mode 不是 TABLE 时 table 也留着，切回战利品表时还记得原来选的表。
    public record LootOverride(BlockPos pos, LootMode mode, @Nullable ResourceLocation table) {
        // 旧写法 {pos, table}
        public LootOverride(BlockPos pos, ResourceLocation table) {
            this(pos, LootMode.TABLE, table);
        }
    }

    // 默认停用，保存对话框里由调用方再打开
    public static StructureEntry defaults(String id, TemplateInfo template, ResourceKey<Level> dim, String author,
                                          Instant now) {
        Meta meta = new Meta(id, "", "", List.of(), author, "", now, now, author);
        PlacementRules d = PlacementRules.DEFAULT;
        PlacementRules placement = new PlacementRules(d.mode(), d.spacing(), d.separation(), d.spread(), d.chance(),
                saltFor(id), d.priority(), d.weight(), d.minSpawnDistance(), d.maxSpawnDistance(), d.avoid(),
                d.avoidAll(), d.avoidOwn(), d.fixed(), d.rings(), d.scale());
        Where where = new Where(List.of(dim.location()), List.of(), List.of(), List.of(), BiomeCheck.CENTER);
        return new StructureEntry(SwIds.ENTRY_FORMAT, id, 1, false, meta, template, placement, where,
                PositionRules.DEFAULT, Transform.DEFAULT, TerrainRules.DEFAULT, BlockRules.DEFAULT,
                EntityRules.DEFAULT, LootRules.DEFAULT, List.of(), Origin.NONE);
    }

    // FNV-1a（UTF-8 字节）去掉符号位；算出来写进文件，之后改名也不变
    public static int saltFor(String id) {
        int h = 0x811C9DC5;
        for (byte b : id.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xff);
            h *= 0x01000193;
        }
        return h & 0x7fffffff;
    }

    public StructureEntry withId(String v) {
        return new StructureEntry(format, v, revision, enabled, meta, template, placement, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withEnabled(boolean v) {
        return new StructureEntry(format, id, revision, v, meta, template, placement, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withRevision(int v) {
        return new StructureEntry(format, id, v, enabled, meta, template, placement, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withMeta(Meta v) {
        return new StructureEntry(format, id, revision, enabled, v, template, placement, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withTemplate(TemplateInfo v) {
        return new StructureEntry(format, id, revision, enabled, meta, v, placement, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withPlacement(PlacementRules v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, v, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withWhere(Where v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, v, position, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withPosition(PositionRules v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, v, transform,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withTransform(Transform v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, v,
                terrain, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withTerrain(TerrainRules v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, transform,
                v, blocks, entities, loot, morePlaces, origin);
    }

    public StructureEntry withBlocks(BlockRules v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, transform,
                terrain, v, entities, loot, morePlaces, origin);
    }

    public StructureEntry withEntities(EntityRules v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, transform,
                terrain, blocks, v, loot, morePlaces, origin);
    }

    public StructureEntry withLoot(LootRules v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, transform,
                terrain, blocks, entities, v, morePlaces, origin);
    }

    public StructureEntry withMorePlaces(List<PlaceOption> v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, transform,
                terrain, blocks, entities, loot, List.copyOf(v), origin);
    }

    public StructureEntry withOrigin(Origin v) {
        return new StructureEntry(format, id, revision, enabled, meta, template, placement, where, position, transform,
                terrain, blocks, entities, loot, morePlaces, v);
    }

    public static final int MAX_PLACES = 6;

    // 主放法就是条目本身的 position / blocks.air / terrain 那几项；morePlaces 里每项各存一整份，互不共用
    public record PlaceOption(PositionRules position, PlaceAir air, TerrainAdjustment adapt, Foundation foundation,
                              Clear clear) {
        public static final PlaceOption DEFAULT = new PlaceOption(PositionRules.DEFAULT, BlockRules.DEFAULT.air(),
                TerrainRules.DEFAULT.adapt(), Foundation.DEFAULT, Clear.DEFAULT);
    }

    public PlaceOption primaryPlace() {
        return new PlaceOption(position, blocks.air(), terrain.adapt(), terrain.foundation(), terrain.clear());
    }

    public List<PlaceOption> places() {
        if (morePlaces.isEmpty()) {
            return List.of(primaryPlace());
        }
        List<PlaceOption> out = new java.util.ArrayList<>(morePlaces.size() + 1);
        out.add(primaryPlace());
        out.addAll(morePlaces);
        return out;
    }

    public int placeCount() {
        return 1 + morePlaces.size();
    }

    public StructureEntry withPrimaryPlace(PlaceOption o) {
        BlockRules b = blocks;
        TerrainRules t = terrain;
        return withPosition(o.position())
                .withBlocks(new BlockRules(o.air(), b.overwrite(), b.integrity(), b.integrityOnly(),
                        b.protectBlockEntities(), b.aging(), b.waterlog(), b.ignore(), b.replace()))
                .withTerrain(new TerrainRules(o.adapt(), t.stage(), o.foundation(), o.clear(), t.fit()));
    }

    // 生成判定、试放预览按单种放法算
    public StructureEntry onlyPlace(int k) {
        StructureEntry e = k == 0 ? this : withPrimaryPlace(morePlaces.get(k - 1));
        return e.morePlaces.isEmpty() ? e : e.withMorePlaces(List.of());
    }

    public StructureEntry withPlaces(List<PlaceOption> all) {
        return withPrimaryPlace(all.get(0)).withMorePlaces(all.subList(1, all.size()));
    }

    public boolean naturalAllowed() {
        return Math.max(template.size().getX(), template.size().getZ()) <= SwIds.NATURAL_MAX_HORIZONTAL;
    }

    public int effectiveSink() {
        return position.sink() < 0 ? template.groundLayer() : position.sink();
    }

    public int groundDelta() {
        return effectiveSink() - position.yOffset();
    }
}
