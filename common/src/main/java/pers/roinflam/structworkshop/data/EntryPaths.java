package pers.roinflam.structworkshop.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;

/**
 * 参数文件里所有叶子字段的路径表：命令补全、专业页脚注、按路径改值、比对差异都靠它。
 * 表的顺序就是 JSON 里的键顺序（{@link EntryCodecs#writeJson} 按它排版），所以新增字段要按文件里想要的位置插。
 * 只含标量或列表的字段算叶子；元素是对象的列表（avoid、fixed、replace、overrides、morePlaces）整个当一个叶子。
 */
public final class EntryPaths {
    public enum Kind { BOOL, INT, FLOAT, STRING, ENUM, RESOURCE, LIST, OBJECT }

    public record PathInfo(String path, Kind kind, boolean editable, @Nullable Class<? extends Enum<?>> enumType) {
    }

    public static final List<PathInfo> PATHS;
    /** 这些路径写 null 等于删掉这个键（读回取默认值），别的路径的 null 照旧算无效值。 */
    private static final Set<String> NULLABLE = Set.of("placement.scale");
    private static final Map<String, PathInfo> BY_PATH;
    /** 每个对象路径（"" 是根）下的键顺序。 */
    static final Map<String, List<String>> KEY_ORDER;
    /** 元素是对象的列表，元素里的键顺序，键是 "列表路径[]"。 */
    static final Map<String, List<String>> ELEMENT_ORDER = Map.of(
            "placement.avoid[]", List.of("set", "chunks"),
            "placement.fixed[]", List.of("dim", "x", "z"),
            "blocks.replace[]", List.of("from", "to", "chance"),
            "loot.overrides[]", List.of("pos", "mode", "table"),
            "morePlaces[]", List.of("position", "air", "adapt", "foundation", "clear"));

    static {
        List<PathInfo> p = new ArrayList<>();
        // 文件头
        add(p, "format", Kind.INT, false, null);
        add(p, "id", Kind.STRING, false, null);
        add(p, "revision", Kind.INT, false, null);
        add(p, "enabled", Kind.BOOL, true, null);
        // 从游戏内结构拿进库时记的出处（只读，普通结构不写）
        add(p, "origin.kind", Kind.STRING, false, null);
        add(p, "origin.id", Kind.STRING, false, null);
        add(p, "origin.size", Kind.LIST, false, null);
        // meta
        add(p, "meta.name", Kind.STRING, true, null);
        add(p, "meta.description", Kind.STRING, true, null);
        add(p, "meta.category", Kind.STRING, true, null);
        add(p, "meta.tags", Kind.LIST, true, null);
        add(p, "meta.author", Kind.STRING, true, null);
        add(p, "meta.notes", Kind.STRING, true, null);
        add(p, "meta.created", Kind.STRING, false, null);
        add(p, "meta.modified", Kind.STRING, false, null);
        add(p, "meta.modifiedBy", Kind.STRING, false, null);
        // template（保存时算出，只读）
        add(p, "template.hash", Kind.STRING, false, null);
        add(p, "template.size", Kind.LIST, false, null);
        add(p, "template.blocks", Kind.INT, false, null);
        add(p, "template.blockEntities", Kind.INT, false, null);
        add(p, "template.entities", Kind.INT, false, null);
        add(p, "template.airMode", Kind.ENUM, false, CaptureAir.class);
        add(p, "template.groundLayer", Kind.INT, false, null);
        add(p, "template.containers", Kind.LIST, false, null);
        add(p, "template.missingBlocks", Kind.LIST, false, null);
        // placement
        add(p, "placement.mode", Kind.ENUM, true, PlacementMode.class);
        add(p, "placement.spacing", Kind.INT, true, null);
        add(p, "placement.separation", Kind.INT, true, null);
        add(p, "placement.spread", Kind.ENUM, true, RandomSpreadType.class);
        add(p, "placement.chance", Kind.FLOAT, true, null);
        add(p, "placement.salt", Kind.INT, true, null);
        add(p, "placement.priority", Kind.INT, true, null);
        add(p, "placement.weight", Kind.INT, true, null);
        add(p, "placement.minSpawnDistance", Kind.INT, true, null);
        add(p, "placement.maxSpawnDistance", Kind.INT, true, null);
        add(p, "placement.avoid", Kind.LIST, true, null);
        add(p, "placement.avoidAll", Kind.INT, true, null);
        add(p, "placement.avoidOwn", Kind.INT, true, null);
        add(p, "placement.fixed", Kind.LIST, true, null);
        add(p, "placement.rings.count", Kind.INT, true, null);
        add(p, "placement.rings.distance", Kind.INT, true, null);
        add(p, "placement.rings.spread", Kind.INT, true, null);
        add(p, "placement.scale", Kind.FLOAT, true, null);
        // where
        add(p, "where.dimensions", Kind.LIST, true, null);
        add(p, "where.excludeDimensions", Kind.LIST, true, null);
        add(p, "where.biomes", Kind.LIST, true, null);
        add(p, "where.excludeBiomes", Kind.LIST, true, null);
        add(p, "where.biomeCheck", Kind.ENUM, true, BiomeCheck.class);
        // position
        add(p, "position.heightMode", Kind.ENUM, true, HeightMode.class);
        add(p, "position.sample", Kind.ENUM, true, SampleMode.class);
        add(p, "position.minY", Kind.INT, true, null);
        add(p, "position.maxY", Kind.INT, true, null);
        add(p, "position.autoRange", Kind.BOOL, true, null);
        add(p, "position.relativeToSeaLevel", Kind.BOOL, true, null);
        add(p, "position.sink", Kind.INT, true, null);
        add(p, "position.yOffset", Kind.INT, true, null);
        add(p, "position.water", Kind.ENUM, true, WaterRule.class);
        add(p, "position.minWaterDepth", Kind.INT, true, null);
        add(p, "position.maxWaterDepth", Kind.INT, true, null);
        add(p, "position.maxSlope", Kind.INT, true, null);
        add(p, "position.minCover", Kind.INT, true, null);
        add(p, "position.solidRatio", Kind.FLOAT, true, null);
        add(p, "position.needHeadroom", Kind.BOOL, true, null);
        // 「放在」多选时主放法以外的几种（元素是对象，整个当一个叶子；设计 3.3a）
        add(p, "morePlaces", Kind.LIST, true, null);
        // transform（列表里的元素是枚举）
        add(p, "transform.rotations", Kind.LIST, true, Rotation.class);
        add(p, "transform.mirrors", Kind.LIST, true, Mirror.class);
        // terrain
        add(p, "terrain.adapt", Kind.ENUM, true, TerrainAdjustment.class);
        add(p, "terrain.stage", Kind.ENUM, true, WorkshopStage.class);
        add(p, "terrain.foundation.mode", Kind.ENUM, true, FoundationMode.class);
        add(p, "terrain.foundation.block", Kind.RESOURCE, true, null);
        add(p, "terrain.foundation.maxDepth", Kind.INT, true, null);
        add(p, "terrain.clear.mode", Kind.ENUM, true, ClearMode.class);
        add(p, "terrain.clear.height", Kind.INT, true, null);
        add(p, "terrain.fit", Kind.ENUM, true, TerrainFit.class);
        // blocks
        add(p, "blocks.air", Kind.ENUM, true, PlaceAir.class);
        add(p, "blocks.overwrite", Kind.ENUM, true, OverwriteMode.class);
        add(p, "blocks.integrity", Kind.FLOAT, true, null);
        add(p, "blocks.integrityOnly", Kind.LIST, true, null);
        add(p, "blocks.protectBlockEntities", Kind.BOOL, true, null);
        add(p, "blocks.aging", Kind.FLOAT, true, null);
        add(p, "blocks.waterlog", Kind.ENUM, true, WaterlogMode.class);
        add(p, "blocks.ignore", Kind.LIST, true, null);
        add(p, "blocks.replace", Kind.LIST, true, null);
        // entities / loot
        add(p, "entities.mode", Kind.ENUM, true, EntityMode.class);
        add(p, "entities.persistent", Kind.BOOL, true, null);
        add(p, "loot.mode", Kind.ENUM, true, LootMode.class);
        add(p, "loot.table", Kind.RESOURCE, true, null);
        add(p, "loot.overrides", Kind.LIST, true, null);
        PATHS = Collections.unmodifiableList(p);

        Map<String, PathInfo> by = new HashMap<>();
        Map<String, List<String>> order = new LinkedHashMap<>();
        for (PathInfo info : PATHS) {
            by.put(info.path(), info);
            String[] seg = info.path().split("\\.");
            StringBuilder parent = new StringBuilder();
            for (String s : seg) {
                List<String> keys = order.computeIfAbsent(parent.toString(), k -> new ArrayList<>());
                if (!keys.contains(s)) {
                    keys.add(s);
                }
                if (parent.length() > 0) {
                    parent.append('.');
                }
                parent.append(s);
            }
        }
        BY_PATH = by;
        KEY_ORDER = order;
    }

    private EntryPaths() {
    }

    private static void add(List<PathInfo> list, String path, Kind kind, boolean editable,
                            @Nullable Class<? extends Enum<?>> enumType) {
        list.add(new PathInfo(path, kind, editable, enumType));
    }

    public static @Nullable PathInfo info(String path) {
        return BY_PATH.get(path);
    }

    /** id、format、revision、template.*、meta 的时间戳和修改者不能由用户改，其它都可以。路径不存在也返回 false。 */
    public static boolean editable(String path) {
        PathInfo i = BY_PATH.get(path);
        return i != null && i.editable();
    }

    /** 按路径取值，路径上任何一级缺失返回 null。 */
    public static @Nullable JsonElement get(JsonObject tree, String path) {
        JsonElement cur = tree;
        for (String s : path.split("\\.")) {
            if (!(cur instanceof JsonObject o)) {
                return null;
            }
            cur = o.get(s);
            if (cur == null) {
                return null;
            }
        }
        return cur;
    }

    /**
     * 按路径写值，中间缺的对象自动补。路径必须在 {@link #PATHS} 里，否则抛异常。
     * 这里不看 editable：限制哪些路径能由用户改是调用方（服务端的修改入口）的事。
     */
    public static void set(JsonObject tree, String path, JsonElement value) throws EntryFormatException {
        if (!BY_PATH.containsKey(path)) {
            throw new EntryFormatException("unknown path: " + path, 0);
        }
        String[] seg = path.split("\\.");
        JsonObject cur = tree;
        for (int i = 0; i < seg.length - 1; i++) {
            JsonElement next = cur.get(seg[i]);
            if (next instanceof JsonObject existing) {
                cur = existing;
            } else {
                JsonObject created = new JsonObject();
                cur.add(seg[i], created);
                cur = created;
            }
        }
        if (value.isJsonNull() && NULLABLE.contains(path)) {
            cur.remove(seg[seg.length - 1]);
            return;
        }
        cur.add(seg[seg.length - 1], value);
    }

    /** 把一组「路径 → 新值」应用到条目上；某个值类型不对（解析时被回落成默认值）就抛异常，消息里带路径。 */
    public static StructureEntry apply(StructureEntry base, Map<String, JsonElement> changes)
            throws EntryFormatException {
        JsonObject tree = EntryCodecs.toTree(base);
        for (Map.Entry<String, JsonElement> e : changes.entrySet()) {
            set(tree, e.getKey(), e.getValue().deepCopy());
        }
        return EntryCodecs.fromTree(tree);
    }

    /** 两个条目之间不同的叶子路径（按 {@link #PATHS} 的顺序），值取 to 里的。 */
    public static Map<String, JsonElement> diff(StructureEntry from, StructureEntry to) {
        JsonObject a = EntryCodecs.toTree(from);
        JsonObject b = EntryCodecs.toTree(to);
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (PathInfo info : PATHS) {
            JsonElement x = get(a, info.path());
            JsonElement y = get(b, info.path());
            if (y != null && !y.equals(x)) {
                out.put(info.path(), y.deepCopy());
            }
        }
        return out;
    }
}
