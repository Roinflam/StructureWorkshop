package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeKind;

/**
 * 改动表里能改的路径和每个值的范围。overrides.json 读入和玩家提交的 changesJson 共用这一份。
 * changesJson 是扁平的「路径 → 值」，值为 null 表示这一项恢复默认，一律合法。
 * templates.* 不经玩家提交（只走 submitInternal），不在白名单里。
 */
public final class OverridePaths {
    // ADD_LIST 是模板池的 add：对象列表，每项 template / like / weight
    public enum Kind { INT, FLOAT, BOOL, ENUM, STRING_LIST, ID_LIST, WEIGHT_MAP, JSON_OBJECT, STRING, ADD_LIST }

    /** 列表类的 min / max 是条数，WEIGHT_MAP 和 ADD_LIST 是单个权重的范围。 */
    public record PathInfo(NativeKind owner, String path, Kind kind, double min, double max, boolean restart) {
    }

    public static final String WEIGHTS = "weights";
    public static final int MAX_PLACEMENT_BYTES = 8192;
    // 模板池的 remove / add 设计里没给上限，这个数只是挡住手改文件写出几万条
    public static final int MAX_POOL_ITEMS = 1024;

    private static final Map<NativeKind, Map<String, PathInfo>> TABLE = new EnumMap<>(NativeKind.class);
    private static final Map<String, List<String>> CHOICES = new HashMap<>();
    private static final Set<String> TAG_LISTS = Set.of("biomes.add", "biomes.remove");

    static {
        add(NativeKind.SET, "spacing", Kind.INT, 1, 4096, false);
        add(NativeKind.SET, "separation", Kind.INT, 0, 4095, false);
        add(NativeKind.SET, "spread", Kind.ENUM, 0, 0, false, "linear", "triangular");
        add(NativeKind.SET, "salt", Kind.INT, 0, Integer.MAX_VALUE, false);
        add(NativeKind.SET, "frequency", Kind.FLOAT, 0, 1, false);
        add(NativeKind.SET, "scale", Kind.FLOAT, 0.25, 8, false);
        add(NativeKind.SET, WEIGHTS, Kind.WEIGHT_MAP, 1, 10000, false);
        add(NativeKind.SET, "rings.distance", Kind.INT, 0, 1023, true);
        add(NativeKind.SET, "rings.spread", Kind.INT, 1, 1023, true);
        add(NativeKind.SET, "rings.count", Kind.INT, 1, 4095, true);
        add(NativeKind.SET, "placement", Kind.JSON_OBJECT, 0, MAX_PLACEMENT_BYTES, true);

        add(NativeKind.STRUCTURE, "enabled", Kind.BOOL, 0, 0, false);
        add(NativeKind.STRUCTURE, "biomes.mode", Kind.ENUM, 0, 0, false, "adjust", "replace");
        add(NativeKind.STRUCTURE, "biomes.add", Kind.STRING_LIST, 0, 128, false);
        add(NativeKind.STRUCTURE, "biomes.remove", Kind.STRING_LIST, 0, 128, false);
        add(NativeKind.STRUCTURE, "dimensions.exclude", Kind.ID_LIST, 0, 64, false);
        add(NativeKind.STRUCTURE, "terrainFit", Kind.ENUM, 0, 0, false, "default", "on", "off");
        add(NativeKind.STRUCTURE, "replacedBy", Kind.STRING, 0, 0, false);

        add(NativeKind.GLOBAL, "spacing.scale", Kind.FLOAT, 0.25, 8, false);
        add(NativeKind.GLOBAL, "spacing.own", Kind.BOOL, 0, 0, false);
        add(NativeKind.GLOBAL, "spacing.rings", Kind.BOOL, 0, 0, true);
        add(NativeKind.GLOBAL, "spacing.approximate", Kind.BOOL, 0, 0, false);

        add(NativeKind.POOL, WEIGHTS, Kind.WEIGHT_MAP, 1, 150, true);
        add(NativeKind.POOL, "remove", Kind.ID_LIST, 0, MAX_POOL_ITEMS, true);
        add(NativeKind.POOL, "add", Kind.ADD_LIST, 1, 150, true);
    }

    private OverridePaths() {
    }

    private static void add(NativeKind owner, String path, Kind kind, double min, double max, boolean restart,
                            String... choices) {
        TABLE.computeIfAbsent(owner, k -> new LinkedHashMap<>())
                .put(path, new PathInfo(owner, path, kind, min, max, restart));
        if (choices.length > 0) {
            CHOICES.put(owner + ":" + path, List.of(choices));
        }
    }

    /** 这一类记录的全部路径，按表的顺序。 */
    public static Collection<PathInfo> all(NativeKind owner) {
        Map<String, PathInfo> m = TABLE.get(owner);
        return m == null ? List.of() : m.values();
    }

    /** weights.&lt;ID&gt; 这种动态键都落到 weights 那一条上。 */
    public static @Nullable PathInfo find(NativeKind owner, String path) {
        Map<String, PathInfo> m = TABLE.get(owner);
        if (m == null) {
            return null;
        }
        PathInfo p = m.get(path);
        if (p == null && path.startsWith(WEIGHTS + ".") && path.length() > WEIGHTS.length() + 1) {
            p = m.get(WEIGHTS);
        }
        return p;
    }

    public static boolean restart(NativeKind owner, String path) {
        PathInfo p = find(owner, path);
        return p != null && p.restart();
    }

    public static List<String> choices(PathInfo p) {
        return CHOICES.getOrDefault(p.owner() + ":" + p.path(), List.of());
    }

    /**
     * 校验一份扁平的改动。separation 只在和 spacing 同时提交时比大小；和当前有效值比由调用方做，
     * 因为那要看基线。
     */
    public static List<FieldError> validate(NativeKind owner, JsonObject changes) {
        List<FieldError> out = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : changes.entrySet()) {
            String path = e.getKey();
            PathInfo info = find(owner, path);
            if (info == null) {
                out.add(FieldError.error(path, "msg.not_editable", path));
                continue;
            }
            JsonElement v = e.getValue();
            if (v == null || v.isJsonNull()) {
                continue;
            }
            FieldError err = null;
            if (info.kind() == Kind.WEIGHT_MAP && !path.equals(WEIGHTS)) {
                String key = path.substring(WEIGHTS.length() + 1);
                if (ResourceLocation.tryParse(key) == null) {
                    err = FieldError.error(path, "valid.bad_resource", clip(key));
                }
            }
            if (err == null) {
                err = check(info, path, v);
            }
            if (err != null) {
                out.add(err);
            }
        }
        if (owner == NativeKind.SET) {
            Integer spacing = intOrNull(changes.get("spacing"));
            Integer separation = intOrNull(changes.get("separation"));
            if (spacing != null && separation != null && separation >= spacing) {
                out.add(FieldError.error("separation", "valid.spacing_gt_separation"));
            }
        }
        return out;
    }

    /** 检查一个值，path 是报错时用的完整路径。合法返回 null。 */
    public static @Nullable FieldError check(PathInfo info, String path, JsonElement v) {
        return switch (info.kind()) {
            case INT -> checkInt(path, v, info.min(), info.max());
            case FLOAT -> checkFloat(path, v, info.min(), info.max());
            case BOOL -> isBool(v) ? null : bad(path);
            case ENUM -> v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()
                    && choices(info).contains(v.getAsString()) ? null : bad(path);
            case STRING_LIST, ID_LIST -> checkList(info, path, v);
            // 整张表（文件里的 weights 对象）或单个 weights.<ID> 的值
            case WEIGHT_MAP -> v.isJsonObject() ? checkWeights(info, path, v) : checkInt(path, v, info.min(), info.max());
            case JSON_OBJECT -> checkPlacement(path, v);
            case STRING -> {
                if (!isString(v)) {
                    yield bad(path);
                }
                yield SwIds.validId(v.getAsString()) ? null : FieldError.error(path, "valid.bad_id", clip(v.getAsString()));
            }
            case ADD_LIST -> checkAdds(info, path, v);
        };
    }

    private static @Nullable FieldError checkInt(String path, JsonElement v, double min, double max) {
        if (!isNumber(v)) {
            return bad(path);
        }
        double d = v.getAsDouble();
        if (d != Math.rint(d) || d < min || d > max) {
            return FieldError.error(path, "valid.range", path, Long.toString((long) min), Long.toString((long) max));
        }
        return null;
    }

    private static @Nullable FieldError checkFloat(String path, JsonElement v, double min, double max) {
        if (!isNumber(v)) {
            return bad(path);
        }
        double d = v.getAsDouble();
        if (!Double.isFinite(d) || d < min || d > max) {
            return FieldError.error(path, "valid.range", path, trim(min), trim(max));
        }
        return null;
    }

    private static @Nullable FieldError checkList(PathInfo info, String path, JsonElement v) {
        if (!v.isJsonArray()) {
            return bad(path);
        }
        JsonArray a = v.getAsJsonArray();
        if (a.size() > info.max()) {
            return FieldError.error(path, "valid.too_many", path, Long.toString((long) info.max()));
        }
        boolean tags = TAG_LISTS.contains(info.path());
        for (JsonElement x : a) {
            if (!isString(x)) {
                return bad(path);
            }
            String s = x.getAsString();
            String id = tags && s.startsWith("#") ? s.substring(1) : s;
            if (ResourceLocation.tryParse(id) == null) {
                return FieldError.error(path, "valid.bad_resource", clip(s));
            }
        }
        return null;
    }

    private static @Nullable FieldError checkWeights(PathInfo info, String path, JsonElement v) {
        if (!v.isJsonObject()) {
            return bad(path);
        }
        for (Map.Entry<String, JsonElement> e : v.getAsJsonObject().entrySet()) {
            String sub = path + "." + e.getKey();
            if (ResourceLocation.tryParse(e.getKey()) == null) {
                return FieldError.error(sub, "valid.bad_resource", clip(e.getKey()));
            }
            FieldError err = checkInt(sub, e.getValue(), info.min(), info.max());
            if (err != null) {
                return err;
            }
        }
        return null;
    }

    private static @Nullable FieldError checkPlacement(String path, JsonElement v) {
        if (!v.isJsonObject()) {
            return bad(path);
        }
        JsonElement type = v.getAsJsonObject().get("type");
        if (type == null || !isString(type) || ResourceLocation.tryParse(type.getAsString()) == null) {
            return FieldError.error(path + ".type", "valid.required", path + ".type");
        }
        if (v.toString().getBytes(StandardCharsets.UTF_8).length > MAX_PLACEMENT_BYTES) {
            return FieldError.error(path, "valid.too_long", path, Integer.toString(MAX_PLACEMENT_BYTES));
        }
        return null;
    }

    private static @Nullable FieldError checkAdds(PathInfo info, String path, JsonElement v) {
        if (!v.isJsonArray()) {
            return bad(path);
        }
        JsonArray a = v.getAsJsonArray();
        if (a.size() > MAX_POOL_ITEMS) {
            return FieldError.error(path, "valid.too_many", path, Integer.toString(MAX_POOL_ITEMS));
        }
        for (JsonElement x : a) {
            if (!x.isJsonObject()) {
                return bad(path);
            }
            JsonObject o = x.getAsJsonObject();
            for (String k : List.of("template", "like")) {
                JsonElement id = o.get(k);
                if (id == null || !isString(id) || ResourceLocation.tryParse(id.getAsString()) == null) {
                    return FieldError.error(path, "valid.bad_resource", id == null ? k : clip(id.toString()));
                }
            }
            JsonElement w = o.get("weight");
            FieldError err = w == null ? bad(path) : checkInt(path, w, info.min(), info.max());
            if (err != null) {
                return err;
            }
        }
        return null;
    }

    /** 出现概率存三位小数。 */
    public static float roundFrequency(float f) {
        return Math.round(f * 1000f) / 1000f;
    }

    /** 全局倍率按 0.05 一档。 */
    public static float roundGlobalScale(float f) {
        return Math.round(f * 20f) / 20f;
    }

    private static @Nullable Integer intOrNull(@Nullable JsonElement v) {
        if (v == null || !isNumber(v)) {
            return null;
        }
        double d = v.getAsDouble();
        return d == Math.rint(d) && Math.abs(d) <= Integer.MAX_VALUE ? (int) d : null;
    }

    static boolean isNumber(JsonElement v) {
        return v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber();
    }

    static boolean isBool(JsonElement v) {
        return v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean();
    }

    static boolean isString(JsonElement v) {
        return v.isJsonPrimitive() && ((JsonPrimitive) v).isString();
    }

    private static FieldError bad(String path) {
        return FieldError.error(path, "msg.bad_value", path);
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
    }

    private static String clip(String s) {
        return s.length() > FieldError.MAX_ARG_CHARS ? s.substring(0, FieldError.MAX_ARG_CHARS) : s;
    }
}
