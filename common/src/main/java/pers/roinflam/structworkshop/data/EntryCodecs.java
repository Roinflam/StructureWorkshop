package pers.roinflam.structworkshop.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.StructureEntry.Avoid;
import pers.roinflam.structworkshop.data.StructureEntry.BlockRules;
import pers.roinflam.structworkshop.data.StructureEntry.Clear;
import pers.roinflam.structworkshop.data.StructureEntry.EntityRules;
import pers.roinflam.structworkshop.data.StructureEntry.FixedPoint;
import pers.roinflam.structworkshop.data.StructureEntry.Foundation;
import pers.roinflam.structworkshop.data.StructureEntry.LootOverride;
import pers.roinflam.structworkshop.data.StructureEntry.LootRules;
import pers.roinflam.structworkshop.data.StructureEntry.Meta;
import pers.roinflam.structworkshop.data.StructureEntry.Origin;
import pers.roinflam.structworkshop.data.StructureEntry.PlacementRules;
import pers.roinflam.structworkshop.data.StructureEntry.PositionRules;
import pers.roinflam.structworkshop.data.StructureEntry.Replace;
import pers.roinflam.structworkshop.data.StructureEntry.Rings;
import pers.roinflam.structworkshop.data.StructureEntry.TemplateInfo;
import pers.roinflam.structworkshop.data.StructureEntry.TerrainRules;
import pers.roinflam.structworkshop.data.StructureEntry.Transform;
import pers.roinflam.structworkshop.data.StructureEntry.Where;

/**
 * StructureEntry 的 JSON / NBT 编解码，以及参数文件的排版（设计 4.2）。
 *
 * <p>除 format 外每个字段都用 {@link #opt}：缺了取默认值，值的类型不对也悄悄取默认值（DFU 自带的
 * optionalFieldOf 会在值等于默认值时省略不写，这里要每个字段都写出来，所以自己实现）。
 * 被悄悄换掉的字段由 {@link #readJson} 解析完再编码、和原文比对找出来，记成警告。
 */
public final class EntryCodecs {
    private static final Pattern LINE_IN_MESSAGE = Pattern.compile("line (\\d+)");

    private EntryCodecs() {
    }

    /** 总是写出字段的可选字段：缺失或解析失败取 def。 */
    static <A> MapCodec<A> opt(Codec<A> codec, String name, A def) {
        return new MapCodec<A>() {
            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return Stream.of(ops.createString(name));
            }

            @Override
            public <T> DataResult<A> decode(DynamicOps<T> ops, MapLike<T> input) {
                T v = input.get(name);
                if (v == null) {
                    return DataResult.success(def);
                }
                try {
                    return DataResult.success(codec.parse(ops, v).result().orElse(def));
                } catch (RuntimeException e) {
                    return DataResult.success(def);
                }
            }

            @Override
            public <T> RecordBuilder<T> encode(A input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
                return prefix.add(name, codec.encodeStart(ops, input));
            }

            @Override
            public String toString() {
                return "Opt[" + name + "]";
            }
        };
    }

    /** ISO-8601，写到秒（例如 2026-10-31T14:30:00Z）。 */
    private static final Codec<Instant> INSTANT = Codec.STRING.comapFlatMap(s -> {
        try {
            return DataResult.success(Instant.parse(s));
        } catch (DateTimeParseException e) {
            return DataResult.error(() -> "bad time: " + s);
        }
    }, i -> i.truncatedTo(ChronoUnit.SECONDS).toString());

    private static final Codec<List<String>> STRINGS = Codec.STRING.listOf();
    private static final Codec<List<ResourceLocation>> RLS = ResourceLocation.CODEC.listOf();

    // ---- 各段 ----

    public static final Codec<Meta> META = RecordCodecBuilder.create(i -> i.group(
            opt(Codec.STRING, "name", Meta.DEFAULT.name()).forGetter(Meta::name),
            opt(Codec.STRING, "description", Meta.DEFAULT.description()).forGetter(Meta::description),
            opt(Codec.STRING, "category", Meta.DEFAULT.category()).forGetter(Meta::category),
            opt(STRINGS, "tags", Meta.DEFAULT.tags()).forGetter(Meta::tags),
            opt(Codec.STRING, "author", Meta.DEFAULT.author()).forGetter(Meta::author),
            opt(Codec.STRING, "notes", Meta.DEFAULT.notes()).forGetter(Meta::notes),
            opt(INSTANT, "created", Meta.DEFAULT.created()).forGetter(Meta::created),
            opt(INSTANT, "modified", Meta.DEFAULT.modified()).forGetter(Meta::modified),
            opt(Codec.STRING, "modifiedBy", Meta.DEFAULT.modifiedBy()).forGetter(Meta::modifiedBy)
    ).apply(i, Meta::new));

    public static final Codec<TemplateInfo> TEMPLATE = RecordCodecBuilder.create(i -> i.group(
            opt(Codec.STRING, "hash", TemplateInfo.DEFAULT.hash()).forGetter(TemplateInfo::hash),
            opt(Vec3i.CODEC, "size", TemplateInfo.DEFAULT.size()).forGetter(TemplateInfo::size),
            opt(Codec.INT, "blocks", 0).forGetter(TemplateInfo::blocks),
            opt(Codec.INT, "blockEntities", 0).forGetter(TemplateInfo::blockEntities),
            opt(Codec.INT, "entities", 0).forGetter(TemplateInfo::entities),
            opt(CaptureAir.CODEC, "airMode", CaptureAir.SMART).forGetter(TemplateInfo::airMode),
            opt(Codec.INT, "groundLayer", 0).forGetter(TemplateInfo::groundLayer),
            opt(BlockPos.CODEC.listOf(), "containers", List.<BlockPos>of()).forGetter(TemplateInfo::containers),
            opt(STRINGS, "missingBlocks", List.<String>of()).forGetter(TemplateInfo::missingBlocks)
    ).apply(i, TemplateInfo::new));

    private static final Codec<Avoid> AVOID = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("set").forGetter(Avoid::set),
            Codec.INT.fieldOf("chunks").forGetter(Avoid::chunks)
    ).apply(i, Avoid::new));

    private static final Codec<FixedPoint> FIXED_POINT = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("dim").forGetter(FixedPoint::dim),
            Codec.INT.fieldOf("x").forGetter(FixedPoint::x),
            Codec.INT.fieldOf("z").forGetter(FixedPoint::z)
    ).apply(i, FixedPoint::new));

    private static final Codec<Rings> RINGS = RecordCodecBuilder.create(i -> i.group(
            opt(Codec.INT, "count", PlacementRules.DEFAULT.rings().count()).forGetter(Rings::count),
            opt(Codec.INT, "distance", PlacementRules.DEFAULT.rings().distance()).forGetter(Rings::distance),
            opt(Codec.INT, "spread", PlacementRules.DEFAULT.rings().spread()).forGetter(Rings::spread)
    ).apply(i, Rings::new));

    public static final Codec<PlacementRules> PLACEMENT = RecordCodecBuilder.create(i -> {
        PlacementRules d = PlacementRules.DEFAULT;
        return i.group(
                opt(PlacementMode.CODEC, "mode", d.mode()).forGetter(PlacementRules::mode),
                opt(Codec.INT, "spacing", d.spacing()).forGetter(PlacementRules::spacing),
                opt(Codec.INT, "separation", d.separation()).forGetter(PlacementRules::separation),
                opt(RandomSpreadType.CODEC, "spread", d.spread()).forGetter(PlacementRules::spread),
                opt(Codec.FLOAT, "chance", d.chance()).forGetter(PlacementRules::chance),
                opt(Codec.INT, "salt", d.salt()).forGetter(PlacementRules::salt),
                opt(Codec.INT, "priority", d.priority()).forGetter(PlacementRules::priority),
                opt(Codec.INT, "weight", d.weight()).forGetter(PlacementRules::weight),
                opt(Codec.INT, "minSpawnDistance", d.minSpawnDistance()).forGetter(PlacementRules::minSpawnDistance),
                opt(Codec.INT, "maxSpawnDistance", d.maxSpawnDistance()).forGetter(PlacementRules::maxSpawnDistance),
                opt(AVOID.listOf(), "avoid", List.<Avoid>of()).forGetter(PlacementRules::avoid),
                opt(Codec.INT, "avoidAll", d.avoidAll()).forGetter(PlacementRules::avoidAll),
                opt(Codec.INT, "avoidOwn", d.avoidOwn()).forGetter(PlacementRules::avoidOwn),
                opt(FIXED_POINT.listOf(), "fixed", List.<FixedPoint>of()).forGetter(PlacementRules::fixed),
                opt(RINGS, "rings", d.rings()).forGetter(PlacementRules::rings),
                opt(Codec.FLOAT, "scale", d.scale()).forGetter(PlacementRules::scale)
        ).apply(i, PlacementRules::new);
    });

    public static final Codec<Where> WHERE = RecordCodecBuilder.create(i -> i.group(
            opt(RLS, "dimensions", List.<ResourceLocation>of()).forGetter(Where::dimensions),
            opt(RLS, "excludeDimensions", List.<ResourceLocation>of()).forGetter(Where::excludeDimensions),
            opt(STRINGS, "biomes", List.<String>of()).forGetter(Where::biomes),
            opt(STRINGS, "excludeBiomes", List.<String>of()).forGetter(Where::excludeBiomes),
            opt(BiomeCheck.CODEC, "biomeCheck", BiomeCheck.CENTER).forGetter(Where::biomeCheck)
    ).apply(i, Where::new));

    public static final Codec<PositionRules> POSITION = RecordCodecBuilder.create(i -> {
        PositionRules d = PositionRules.DEFAULT;
        return i.group(
                opt(HeightMode.CODEC, "heightMode", d.heightMode()).forGetter(PositionRules::heightMode),
                opt(SampleMode.CODEC, "sample", d.sample()).forGetter(PositionRules::sample),
                opt(Codec.INT, "minY", d.minY()).forGetter(PositionRules::minY),
                opt(Codec.INT, "maxY", d.maxY()).forGetter(PositionRules::maxY),
                opt(Codec.BOOL, "autoRange", d.autoRange()).forGetter(PositionRules::autoRange),
                opt(Codec.BOOL, "relativeToSeaLevel", d.relativeToSeaLevel()).forGetter(PositionRules::relativeToSeaLevel),
                opt(Codec.INT, "sink", d.sink()).forGetter(PositionRules::sink),
                opt(Codec.INT, "yOffset", d.yOffset()).forGetter(PositionRules::yOffset),
                opt(WaterRule.CODEC, "water", d.water()).forGetter(PositionRules::water),
                opt(Codec.INT, "minWaterDepth", d.minWaterDepth()).forGetter(PositionRules::minWaterDepth),
                opt(Codec.INT, "maxWaterDepth", d.maxWaterDepth()).forGetter(PositionRules::maxWaterDepth),
                opt(Codec.INT, "maxSlope", d.maxSlope()).forGetter(PositionRules::maxSlope),
                opt(Codec.INT, "minCover", d.minCover()).forGetter(PositionRules::minCover),
                opt(Codec.FLOAT, "solidRatio", d.solidRatio()).forGetter(PositionRules::solidRatio),
                opt(Codec.BOOL, "needHeadroom", d.needHeadroom()).forGetter(PositionRules::needHeadroom)
        ).apply(i, PositionRules::new);
    });

    public static final Codec<Transform> TRANSFORM = RecordCodecBuilder.create(i -> i.group(
            opt(Rotation.CODEC.listOf(), "rotations", Transform.DEFAULT.rotations()).forGetter(Transform::rotations),
            opt(Mirror.CODEC.listOf(), "mirrors", Transform.DEFAULT.mirrors()).forGetter(Transform::mirrors)
    ).apply(i, Transform::new));

    private static final Codec<Foundation> FOUNDATION = RecordCodecBuilder.create(i -> i.group(
            opt(FoundationMode.CODEC, "mode", Foundation.DEFAULT.mode()).forGetter(Foundation::mode),
            opt(ResourceLocation.CODEC, "block", Foundation.DEFAULT.block()).forGetter(Foundation::block),
            opt(Codec.INT, "maxDepth", Foundation.DEFAULT.maxDepth()).forGetter(Foundation::maxDepth)
    ).apply(i, Foundation::new));

    private static final Codec<Clear> CLEAR = RecordCodecBuilder.create(i -> i.group(
            opt(ClearMode.CODEC, "mode", Clear.DEFAULT.mode()).forGetter(Clear::mode),
            opt(Codec.INT, "height", Clear.DEFAULT.height()).forGetter(Clear::height)
    ).apply(i, Clear::new));

    public static final Codec<TerrainRules> TERRAIN = RecordCodecBuilder.create(i -> i.group(
            opt(TerrainAdjustment.CODEC, "adapt", TerrainRules.DEFAULT.adapt()).forGetter(TerrainRules::adapt),
            opt(WorkshopStage.CODEC, "stage", TerrainRules.DEFAULT.stage()).forGetter(TerrainRules::stage),
            opt(FOUNDATION, "foundation", Foundation.DEFAULT).forGetter(TerrainRules::foundation),
            opt(CLEAR, "clear", Clear.DEFAULT).forGetter(TerrainRules::clear),
            opt(TerrainFit.CODEC, "fit", TerrainFit.ON).forGetter(TerrainRules::fit)
    ).apply(i, TerrainRules::new));

    private static final Codec<Replace> REPLACE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("from").forGetter(Replace::from),
            ResourceLocation.CODEC.fieldOf("to").forGetter(Replace::to),
            opt(Codec.FLOAT, "chance", 1.0f).forGetter(Replace::chance)
    ).apply(i, Replace::new));

    public static final Codec<BlockRules> BLOCKS = RecordCodecBuilder.create(i -> {
        BlockRules d = BlockRules.DEFAULT;
        return i.group(
                opt(PlaceAir.CODEC, "air", d.air()).forGetter(BlockRules::air),
                opt(OverwriteMode.CODEC, "overwrite", d.overwrite()).forGetter(BlockRules::overwrite),
                opt(Codec.FLOAT, "integrity", d.integrity()).forGetter(BlockRules::integrity),
                opt(STRINGS, "integrityOnly", List.<String>of()).forGetter(BlockRules::integrityOnly),
                opt(Codec.BOOL, "protectBlockEntities", d.protectBlockEntities()).forGetter(BlockRules::protectBlockEntities),
                opt(Codec.FLOAT, "aging", d.aging()).forGetter(BlockRules::aging),
                opt(WaterlogMode.CODEC, "waterlog", d.waterlog()).forGetter(BlockRules::waterlog),
                opt(STRINGS, "ignore", List.<String>of()).forGetter(BlockRules::ignore),
                opt(REPLACE.listOf(), "replace", List.<Replace>of()).forGetter(BlockRules::replace)
        ).apply(i, BlockRules::new);
    });

    /** morePlaces 的一项（设计 3.3a）：缺的字段取主放法那几项的出厂默认。 */
    public static final Codec<StructureEntry.PlaceOption> PLACE_OPTION = RecordCodecBuilder.create(i -> {
        StructureEntry.PlaceOption d = StructureEntry.PlaceOption.DEFAULT;
        return i.group(
                opt(POSITION, "position", d.position()).forGetter(StructureEntry.PlaceOption::position),
                opt(PlaceAir.CODEC, "air", d.air()).forGetter(StructureEntry.PlaceOption::air),
                opt(TerrainAdjustment.CODEC, "adapt", d.adapt()).forGetter(StructureEntry.PlaceOption::adapt),
                opt(FOUNDATION, "foundation", d.foundation()).forGetter(StructureEntry.PlaceOption::foundation),
                opt(CLEAR, "clear", d.clear()).forGetter(StructureEntry.PlaceOption::clear)
        ).apply(i, StructureEntry.PlaceOption::new);
    });

    public static final Codec<EntityRules> ENTITIES = RecordCodecBuilder.create(i -> i.group(
            opt(EntityMode.CODEC, "mode", EntityRules.DEFAULT.mode()).forGetter(EntityRules::mode),
            opt(Codec.BOOL, "persistent", EntityRules.DEFAULT.persistent()).forGetter(EntityRules::persistent)
    ).apply(i, EntityRules::new));

    /**
     * 单设一项（设计 15.3）：pos 必填；mode 缺了取 table（旧写法 {pos, table}），写了却认不出就整项无效；
     * table 可以不写。写出时 mode 总是写，table 有值就写、不看 mode——读文件和应用补丁时会把原文和
     * 重新编码的结果逐键比对，按 mode 丢掉 table 会让带这种项的补丁被拒。
     */
    static final Codec<LootOverride> LOOT_OVERRIDE = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(LootOverride::pos),
            strictOpt(LootMode.CODEC, "mode").forGetter(o -> java.util.Optional.of(o.mode())),
            strictOpt(ResourceLocation.CODEC, "table").forGetter(o -> java.util.Optional.ofNullable(o.table()))
    ).apply(i, (pos, mode, table) -> new LootOverride(pos, mode.orElse(LootMode.TABLE), table.orElse(null))));

    /** 单设列表：坏的那一项丢掉、其余留着（警告由 {@link #findReplaced} 按下标记）。 */
    static final Codec<List<LootOverride>> LOOT_OVERRIDES = lenientList(LOOT_OVERRIDE);

    public static final Codec<LootRules> LOOT = RecordCodecBuilder.create(i -> i.group(
            opt(LootMode.CODEC, "mode", LootRules.DEFAULT.mode()).forGetter(LootRules::mode),
            opt(ResourceLocation.CODEC, "table", LootRules.DEFAULT.table()).forGetter(LootRules::table),
            opt(LOOT_OVERRIDES, "overrides", List.<LootOverride>of()).forGetter(LootRules::overrides)
    ).apply(i, LootRules::new));

    /** 可以不写的字段：缺了是 empty；写了但解析不了算整条记录解析失败（不像 {@link #opt} 那样悄悄取默认）。 */
    private static <A> MapCodec<java.util.Optional<A>> strictOpt(Codec<A> codec, String name) {
        return new MapCodec<>() {
            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return Stream.of(ops.createString(name));
            }

            @Override
            public <T> DataResult<java.util.Optional<A>> decode(DynamicOps<T> ops, MapLike<T> input) {
                T v = input.get(name);
                if (v == null) {
                    return DataResult.success(java.util.Optional.empty());
                }
                DataResult<A> r = codec.parse(ops, v);
                return r.result().isPresent() ? DataResult.success(r.result())
                        : DataResult.error(() -> "bad " + name);
            }

            @Override
            public <T> RecordBuilder<T> encode(java.util.Optional<A> input, DynamicOps<T> ops,
                                               RecordBuilder<T> prefix) {
                return input.isPresent() ? prefix.add(name, codec.encodeStart(ops, input.get())) : prefix;
            }
        };
    }

    /** 逐项容错的列表：哪一项解析失败就跳过哪一项；整个值不是列表才算失败。写出和普通列表一样。 */
    private static <A> Codec<List<A>> lenientList(Codec<A> elem) {
        Codec<List<A>> strict = elem.listOf();
        return new Codec<>() {
            @Override
            public <T> DataResult<com.mojang.datafixers.util.Pair<List<A>, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getStream(input).map(s -> {
                    List<A> out = new ArrayList<>();
                    s.forEach(t -> {
                        try {
                            elem.parse(ops, t).result().ifPresent(out::add);
                        } catch (RuntimeException ignored) {
                            // 这一项丢掉
                        }
                    });
                    return com.mojang.datafixers.util.Pair.of(List.copyOf(out), ops.empty());
                });
            }

            @Override
            public <T> DataResult<T> encode(List<A> input, DynamicOps<T> ops, T prefix) {
                return strict.encode(input, ops, prefix);
            }
        };
    }

    /** 原文 loot.overrides 里解析不了、读的时候被丢掉的项的下标（从 0 起）。 */
    private static List<Integer> droppedOverrides(JsonElement original) {
        List<Integer> out = new ArrayList<>();
        if (original == null || !original.isJsonArray()) {
            return out;
        }
        JsonArray a = original.getAsJsonArray();
        for (int k = 0; k < a.size(); k++) {
            boolean ok;
            try {
                ok = LOOT_OVERRIDE.parse(JsonOps.INSTANCE, a.get(k)).result().isPresent();
            } catch (RuntimeException e) {
                ok = false;
            }
            if (!ok) {
                out.add(k);
            }
        }
        return out;
    }

    private static final Codec<Origin> ORIGIN = RecordCodecBuilder.create(i -> i.group(
            opt(Codec.STRING, "kind", "").forGetter(Origin::kind),
            opt(Codec.STRING, "id", "").forGetter(Origin::id),
            opt(Vec3i.CODEC, "size", Vec3i.ZERO).forGetter(Origin::size)
    ).apply(i, Origin::new));

    /** 整个条目。format 必填，其余缺了取默认值。 */
    public static final Codec<StructureEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("format").forGetter(StructureEntry::format),
            opt(Codec.STRING, "id", "").forGetter(StructureEntry::id),
            opt(Codec.INT, "revision", 1).forGetter(StructureEntry::revision),
            opt(Codec.BOOL, "enabled", false).forGetter(StructureEntry::enabled),
            opt(META, "meta", Meta.DEFAULT).forGetter(StructureEntry::meta),
            opt(TEMPLATE, "template", TemplateInfo.DEFAULT).forGetter(StructureEntry::template),
            opt(PLACEMENT, "placement", PlacementRules.DEFAULT).forGetter(StructureEntry::placement),
            opt(WHERE, "where", Where.DEFAULT).forGetter(StructureEntry::where),
            opt(POSITION, "position", PositionRules.DEFAULT).forGetter(StructureEntry::position),
            opt(TRANSFORM, "transform", Transform.DEFAULT).forGetter(StructureEntry::transform),
            opt(TERRAIN, "terrain", TerrainRules.DEFAULT).forGetter(StructureEntry::terrain),
            opt(BLOCKS, "blocks", BlockRules.DEFAULT).forGetter(StructureEntry::blocks),
            opt(ENTITIES, "entities", EntityRules.DEFAULT).forGetter(StructureEntry::entities),
            opt(LOOT, "loot", LootRules.DEFAULT).forGetter(StructureEntry::loot),
            opt(PLACE_OPTION.listOf(), "morePlaces", List.<StructureEntry.PlaceOption>of())
                    .forGetter(StructureEntry::morePlaces),
            opt(ORIGIN, "origin", Origin.NONE).forGetter(StructureEntry::origin)
    ).apply(i, StructureEntry::new));

    // ---- 读写 ----

    /**
     * 读文件的结果。entry 里已经把无效字段换成默认值；unknownTopLevel 是顶层不认识的键（写回时原样保留）；
     * warnings 里每条是「字段 X 的值无效，已按默认值处理」。
     */
    public record ReadResult(StructureEntry entry, JsonObject unknownTopLevel, List<FieldError> warnings) {
    }

    /** 读参数文件。语法错带行号抛 {@link EntryFormatException}；值被回落成默认的记警告。format 比当前新也照常读。 */
    public static ReadResult readJson(String text) throws EntryFormatException {
        if (!text.isEmpty() && text.charAt(0) == (char) 0xFEFF) {
            text = text.substring(1);
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (JsonParseException e) {
            throw new EntryFormatException(String.valueOf(e.getMessage()), lineOf(e.getMessage()));
        }
        if (!(root instanceof JsonObject tree)) {
            throw new EntryFormatException("top level must be an object", 1);
        }
        return decode(tree);
    }

    private static int lineOf(@Nullable String msg) {
        if (msg == null) {
            return 0;
        }
        Matcher m = LINE_IN_MESSAGE.matcher(msg);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static ReadResult decode(JsonObject tree) throws EntryFormatException {
        JsonElement fmt = tree.get("format");
        if (!(fmt instanceof JsonPrimitive p) || !p.isNumber()) {
            throw new EntryFormatException("missing or invalid \"format\"", 0);
        }
        StructureEntry entry;
        try {
            entry = CODEC.parse(JsonOps.INSTANCE, tree).result()
                    .orElseThrow(() -> new EntryFormatException("cannot decode entry", 0));
        } catch (RuntimeException e) {
            throw new EntryFormatException("cannot decode entry: " + e.getMessage(), 0);
        }
        JsonObject unknown = new JsonObject();
        Set<String> known = knownTopLevel();
        for (var e : tree.entrySet()) {
            if (!known.contains(e.getKey())) {
                unknown.add(e.getKey(), e.getValue().deepCopy());
            }
        }
        return new ReadResult(entry, unknown, findReplaced(tree, entry));
    }

    private static Set<String> knownTopLevel() {
        return new LinkedHashSet<>(EntryPaths.KEY_ORDER.get(""));
    }

    /** 重新编码后和原文逐叶子比对，原文有、但值被换掉的字段记一条警告。 */
    private static List<FieldError> findReplaced(JsonObject original, StructureEntry entry) {
        List<FieldError> out = new ArrayList<>();
        JsonObject again = toTree(entry);
        // 本该是对象的地方给了别的类型
        for (String objPath : EntryPaths.KEY_ORDER.keySet()) {
            if (objPath.isEmpty()) {
                continue;
            }
            JsonElement v = EntryPaths.get(original, objPath);
            if (v != null && !v.isJsonObject() && EntryPaths.info(objPath) == null) {
                out.add(FieldError.warning(objPath, "valid.default_used", objPath));
            }
        }
        for (EntryPaths.PathInfo info : EntryPaths.PATHS) {
            JsonElement was = EntryPaths.get(original, info.path());
            if (was == null) {
                continue;
            }
            JsonElement now = EntryPaths.get(again, info.path());
            if (info.path().equals("loot.overrides") && was.isJsonArray()) {
                // 单设逐项容错：丢掉的项各记一条带序号的警告，剩下的再和重新编码的结果比
                List<Integer> dropped = droppedOverrides(was);
                if (!dropped.isEmpty()) {
                    JsonArray left = new JsonArray();
                    JsonArray all = was.getAsJsonArray();
                    for (int k = 0; k < all.size(); k++) {
                        if (!dropped.contains(k)) {
                            left.add(all.get(k));
                        }
                    }
                    for (int k : dropped) {
                        out.add(FieldError.warning(info.path(), "valid.bad_loot_item", Integer.toString(k + 1)));
                    }
                    was = left;
                }
            }
            if (now == null || !looseEquals(was, now)) {
                out.add(FieldError.warning(info.path(), "valid.default_used", info.path()));
            }
        }
        return out;
    }

    private static boolean looseEquals(JsonElement a, JsonElement b) {
        if (a.isJsonPrimitive() && b.isJsonPrimitive()) {
            JsonPrimitive x = a.getAsJsonPrimitive(), y = b.getAsJsonPrimitive();
            if (x.isNumber() && y.isNumber()) {
                double dx = x.getAsDouble(), dy = y.getAsDouble();
                return Math.abs(dx - dy) <= 1e-5 * Math.max(1.0, Math.abs(dx));
            }
            return x.equals(y);
        }
        if (a.isJsonArray() && b.isJsonArray()) {
            JsonArray x = a.getAsJsonArray(), y = b.getAsJsonArray();
            if (x.size() != y.size()) {
                return false;
            }
            for (int i = 0; i < x.size(); i++) {
                if (!looseEquals(x.get(i), y.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a.isJsonObject() && b.isJsonObject()) {
            // 原文里没写的键按默认值补上，算一样；原文有、重新编码后没有的才算被换掉
            JsonObject x = a.getAsJsonObject(), y = b.getAsJsonObject();
            if (!y.keySet().containsAll(x.keySet())) {
                return false;
            }
            for (String k : x.keySet()) {
                if (!looseEquals(x.get(k), y.get(k))) {
                    return false;
                }
            }
            return true;
        }
        return a.equals(b);
    }

    /** 条目 → JSON 树（键顺序不保证，要排版写文件用 {@link #writeJson}）。 */
    public static JsonObject toTree(StructureEntry e) {
        JsonElement el = CODEC.encodeStart(JsonOps.INSTANCE, e).result()
                .orElseThrow(() -> new IllegalStateException("cannot encode entry " + e.id()));
        return el.getAsJsonObject();
    }

    /** JSON 树 → 条目。有任何字段无效（会被回落成默认值）就抛异常，消息里带出问题字段的路径；补丁应用走这里。 */
    public static StructureEntry fromTree(JsonObject tree) throws EntryFormatException {
        ReadResult r = decode(tree);
        if (!r.warnings().isEmpty()) {
            throw new EntryFormatException("invalid value at " + r.warnings().get(0).path(), 0);
        }
        return r.entry();
    }

    public static <T> Tag toNbt(Codec<T> codec, T value) {
        return codec.encodeStart(NbtOps.INSTANCE, value).result()
                .orElseThrow(() -> new IllegalStateException("cannot encode to nbt: " + value));
    }

    public static <T> T fromNbt(Codec<T> codec, Tag tag) throws EntryFormatException {
        try {
            return codec.parse(NbtOps.INSTANCE, tag).result()
                    .orElseThrow(() -> new EntryFormatException("cannot decode nbt", 0));
        } catch (RuntimeException e) {
            throw new EntryFormatException("cannot decode nbt: " + e.getMessage(), 0);
        }
    }

    // ---- 排版（设计 4.2） ----

    /** 两格缩进、LF、键按 {@link EntryPaths#PATHS} 的顺序；顶层不认识的键排在最后原样写出。以换行结尾。 */
    public static String writeJson(StructureEntry e, @Nullable JsonObject unknownTopLevel) {
        JsonObject tree = toTree(e);
        // 只有一种放法时不写 morePlaces，文件和多选之前逐字相同（比对用的 toTree 里照样有，删光时才比得出差异）
        if (e.morePlaces().isEmpty()) {
            tree.remove("morePlaces");
        }
        // 后加的三项取默认值时也不写，旧文件读入写出逐字不变
        if (e.placement().scale() < 0 && tree.get("placement") instanceof JsonObject po) {
            po.remove("scale");
        }
        if (e.origin().kind().isEmpty()) {
            tree.remove("origin");
        } else if (Vec3i.ZERO.equals(e.origin().size()) && tree.get("origin") instanceof JsonObject oo) {
            oo.remove("size");
        }
        if (e.terrain().fit() == TerrainFit.ON && tree.get("terrain") instanceof JsonObject to) {
            to.remove("fit");
        }
        if (unknownTopLevel != null) {
            for (var en : unknownTopLevel.entrySet()) {
                if (!tree.has(en.getKey())) {
                    tree.add(en.getKey(), en.getValue().deepCopy());
                }
            }
        }
        StringBuilder sb = new StringBuilder(4096);
        writeObject(sb, tree, "", 0);
        sb.append('\n');
        return sb.toString();
    }

    private static void pad(StringBuilder sb, int indent) {
        for (int i = 0; i < indent; i++) {
            sb.append("  ");
        }
    }

    private static List<String> orderedKeys(JsonObject o, @Nullable List<String> order) {
        List<String> keys = new ArrayList<>();
        if (order != null) {
            for (String k : order) {
                if (o.has(k)) {
                    keys.add(k);
                }
            }
        }
        for (String k : o.keySet()) {
            if (!keys.contains(k)) {
                keys.add(k);
            }
        }
        return keys;
    }

    private static String child(String path, String key) {
        return path.isEmpty() ? key : path + "." + key;
    }

    private static void writeObject(StringBuilder sb, JsonObject o, String path, int indent) {
        List<String> keys = orderedKeys(o, EntryPaths.KEY_ORDER.get(path));
        if (keys.isEmpty()) {
            sb.append("{}");
            return;
        }
        sb.append("{\n");
        for (int i = 0; i < keys.size(); i++) {
            String k = keys.get(i);
            pad(sb, indent + 1);
            sb.append(quote(k)).append(": ");
            writeField(sb, o.get(k), child(path, k), indent + 1);
            sb.append(i + 1 < keys.size() ? ",\n" : "\n");
        }
        pad(sb, indent);
        sb.append('}');
    }

    private static void writeField(StringBuilder sb, JsonElement v, String path, int indent) {
        if (v.isJsonObject()) {
            JsonObject o = v.getAsJsonObject();
            if (inlineObject(o)) {
                writeInlineObject(sb, o, EntryPaths.KEY_ORDER.get(path));
            } else {
                writeObject(sb, o, path, indent);
            }
        } else if (v.isJsonArray()) {
            writeArray(sb, v.getAsJsonArray(), path, indent);
        } else {
            writeScalar(sb, v);
        }
    }

    private static void writeArray(StringBuilder sb, JsonArray a, String path, int indent) {
        if (a.isEmpty()) {
            sb.append("[]");
            return;
        }
        List<String> elemOrder = EntryPaths.ELEMENT_ORDER.get(path + "[]");
        if (allScalar(a) || inlineArray(a)) {
            sb.append('[');
            for (int i = 0; i < a.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                writeInline(sb, a.get(i), elemOrder);
            }
            sb.append(']');
            return;
        }
        sb.append("[\n");
        for (int i = 0; i < a.size(); i++) {
            pad(sb, indent + 1);
            JsonElement el = a.get(i);
            if (el.isJsonObject()) {
                writeObject(sb, el.getAsJsonObject(), path + "[]", indent + 1);
            } else if (el.isJsonArray()) {
                writeArray(sb, el.getAsJsonArray(), path + "[]", indent + 1);
            } else {
                writeScalar(sb, el);
            }
            sb.append(i + 1 < a.size() ? ",\n" : "\n");
        }
        pad(sb, indent);
        sb.append(']');
    }

    private static boolean isScalar(JsonElement e) {
        return e.isJsonPrimitive() || e.isJsonNull();
    }

    private static boolean allScalar(JsonArray a) {
        for (JsonElement e : a) {
            if (!isScalar(e)) {
                return false;
            }
        }
        return true;
    }

    /** 元素全是「只含标量的数组」或「≤ 4 个字段、字段是标量或标量数组的对象」。 */
    private static boolean inlineArray(JsonArray a) {
        for (JsonElement e : a) {
            if (e.isJsonArray()) {
                if (!allScalar(e.getAsJsonArray())) {
                    return false;
                }
            } else if (e.isJsonObject()) {
                JsonObject o = e.getAsJsonObject();
                if (o.size() > 4) {
                    return false;
                }
                for (var en : o.entrySet()) {
                    JsonElement v = en.getValue();
                    if (!(isScalar(v) || (v.isJsonArray() && allScalar(v.getAsJsonArray())))) {
                        return false;
                    }
                }
            } else {
                return false;
            }
        }
        return true;
    }

    /** 对象字段的值：≤ 4 个字段且全是标量才写成一行。 */
    private static boolean inlineObject(JsonObject o) {
        if (o.size() > 4) {
            return false;
        }
        for (var en : o.entrySet()) {
            if (!isScalar(en.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static void writeInline(StringBuilder sb, JsonElement e, @Nullable List<String> objOrder) {
        if (e.isJsonObject()) {
            writeInlineObject(sb, e.getAsJsonObject(), objOrder);
        } else if (e.isJsonArray()) {
            sb.append('[');
            JsonArray a = e.getAsJsonArray();
            for (int i = 0; i < a.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                writeInline(sb, a.get(i), null);
            }
            sb.append(']');
        } else {
            writeScalar(sb, e);
        }
    }

    private static void writeInlineObject(StringBuilder sb, JsonObject o, @Nullable List<String> order) {
        List<String> keys = orderedKeys(o, order);
        if (keys.isEmpty()) {
            sb.append("{}");
            return;
        }
        sb.append("{ ");
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(quote(keys.get(i))).append(": ");
            writeInline(sb, o.get(keys.get(i)), null);
        }
        sb.append(" }");
    }

    private static String quote(String s) {
        return new JsonPrimitive(s).toString();
    }

    private static void writeScalar(StringBuilder sb, JsonElement e) {
        if (e.isJsonNull()) {
            sb.append("null");
            return;
        }
        JsonPrimitive p = e.getAsJsonPrimitive();
        if (p.isNumber()) {
            Number n = p.getAsNumber();
            if (n instanceof Float f) {
                sb.append(Float.isFinite(f) ? Float.toString(f) : "0.0");
            } else if (n instanceof Double d) {
                sb.append(Double.isFinite(d) ? Double.toString(d) : "0.0");
            } else {
                sb.append(n);
            }
        } else {
            sb.append(p);
        }
    }
}
