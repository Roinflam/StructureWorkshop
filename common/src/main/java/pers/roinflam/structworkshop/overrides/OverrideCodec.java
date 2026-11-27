package pers.roinflam.structworkshop.overrides;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.TagUpgrade;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.BiomeMode;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Biomes;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Global;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolAdd;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Rings;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.SetRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.StructureRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.TemplateRecord;

/**
 * overrides.json 的读写。只写和默认不同的项，空记录整条不写；修订号不落盘，读出来是 0。
 * 记录 ID 在注册表里找不到（模组没装）照样读进来，由套用的一方跳过。
 */
public final class OverrideCodec {
    public static final int FORMAT = 1;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{1,64}");
    private static final Set<String> SET_KEYS = Set.of("spacing", "separation", "spread", "salt", "frequency", "scale",
            "weights", "rings", "placement");
    private static final Set<String> STRUCTURE_KEYS = Set.of("enabled", "biomes", "dimensions", "terrainFit",
            "replacedBy");

    public record ReadResult(OverridesSnapshot data, List<String> warnings, boolean broken) {
        public ReadResult {
            warnings = List.copyOf(warnings);
        }
    }

    private OverrideCodec() {
    }

    // ---- 读 ----

    public static ReadResult read(String text) {
        JsonElement rootEl;
        try {
            rootEl = JsonParser.parseString(text);
        } catch (JsonParseException | IllegalStateException e) {
            return broken("not valid JSON: " + e.getMessage());
        }
        if (!rootEl.isJsonObject()) {
            return broken("top level is not an object");
        }
        JsonObject root = rootEl.getAsJsonObject();
        List<String> warn = new ArrayList<>();
        JsonElement format = root.get("format");
        if (format == null) {
            warn.add("format missing, read as " + FORMAT);
        } else if (!OverridePaths.isNumber(format) || format.getAsDouble() != FORMAT) {
            return broken("unknown format " + format);
        }
        for (String k : root.keySet()) {
            if (!Set.of("format", "spacing", "sets", "structures", "templates", "pools", "carriers").contains(k)) {
                warn.add("unknown top-level key " + k + " dropped");
            }
        }
        Global global = readGlobal(object(root, "spacing", "spacing", warn), warn);
        Map<ResourceLocation, SetRecord> sets = new LinkedHashMap<>();
        forEachRecord(root, "sets", warn, (id, o, p) -> {
            SetRecord r = readSet(o, p, warn);
            if (!r.isEmpty()) {
                sets.put(id, r);
            }
        });
        Map<ResourceLocation, StructureRecord> structures = new LinkedHashMap<>();
        forEachRecord(root, "structures", warn, (id, o, p) -> {
            StructureRecord r = readStructure(o, p, warn);
            if (!r.isEmpty()) {
                structures.put(id, r);
            }
        });
        Map<ResourceLocation, TemplateRecord> templates = new LinkedHashMap<>();
        forEachRecord(root, "templates", warn, (id, o, p) -> {
            TemplateRecord r = readTemplate(o, p, warn);
            if (r != null) {
                templates.put(id, r);
            }
        });
        Map<ResourceLocation, PoolRecord> pools = new LinkedHashMap<>();
        forEachRecord(root, "pools", warn, (id, o, p) -> {
            PoolRecord r = readPool(o, p, warn);
            if (!r.isEmpty()) {
                pools.put(id, r);
            }
        });
        return new ReadResult(new OverridesSnapshot(0L, global, sets, structures, templates, pools, Map.of(),
                readCarriers(root, warn)), warn, false);
    }

    // 早先的文件没有这一节，读出来是空表，由 OverridesStore 按当时的顺序补分
    private static Map<ResourceLocation, ResourceLocation> readCarriers(JsonObject root, List<String> warn) {
        Map<ResourceLocation, ResourceLocation> out = new LinkedHashMap<>();
        JsonObject s = object(root, "carriers", "carriers", warn);
        if (s == null) {
            return out;
        }
        Set<ResourceLocation> taken = new java.util.HashSet<>();
        for (Map.Entry<String, JsonElement> e : s.entrySet()) {
            String path = "carriers." + e.getKey();
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            JsonElement v = e.getValue();
            ResourceLocation carrier = v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()
                    ? ResourceLocation.tryParse(v.getAsString()) : null;
            if (id == null || carrier == null || OverridesStore.carrierStage(carrier) == null) {
                warn.add(path + ": not a valid carrier, dropped");
            } else if (!taken.add(carrier)) {
                warn.add(path + ": " + carrier + " is already used, dropped");
            } else {
                out.put(id, carrier);
            }
        }
        return out;
    }

    private static ReadResult broken(String why) {
        return new ReadResult(OverridesSnapshot.EMPTY, List.of(why), true);
    }

    @FunctionalInterface
    private interface RecordReader {
        void read(ResourceLocation id, JsonObject o, String path);
    }

    private static void forEachRecord(JsonObject root, String section, List<String> warn, RecordReader reader) {
        JsonObject s = object(root, section, section, warn);
        if (s == null) {
            return;
        }
        for (Map.Entry<String, JsonElement> e : s.entrySet()) {
            String path = section + "." + e.getKey();
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            if (id == null) {
                warn.add(path + ": not a valid ID, dropped");
                continue;
            }
            if (!e.getValue().isJsonObject()) {
                warn.add(path + ": not an object, dropped");
                continue;
            }
            reader.read(id, e.getValue().getAsJsonObject(), path);
        }
    }

    private static Global readGlobal(@Nullable JsonObject o, List<String> warn) {
        if (o == null) {
            return Global.DEFAULT;
        }
        Global d = Global.DEFAULT;
        Float scale = null;
        Boolean own = null, rings = null, approximate = null;
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            JsonElement v = value(NativeKind.GLOBAL, "spacing." + e.getKey(), "spacing." + e.getKey(), e.getValue(),
                    warn);
            if (v == null) {
                continue;
            }
            switch (e.getKey()) {
                case "scale" -> scale = OverridePaths.roundGlobalScale(v.getAsFloat());
                case "own" -> own = v.getAsBoolean();
                case "rings" -> rings = v.getAsBoolean();
                case "approximate" -> approximate = v.getAsBoolean();
                default -> {
                }
            }
        }
        return new Global(scale != null ? scale : d.scale(), own != null ? own : d.own(),
                rings != null ? rings : d.rings(), approximate != null ? approximate : d.approximate());
    }

    private static SetRecord readSet(JsonObject o, String base, List<String> warn) {
        Integer spacing = null, separation = null, salt = null;
        RandomSpreadType spread = null;
        Float frequency = null, scale = null;
        Map<ResourceLocation, Integer> weights = new LinkedHashMap<>();
        Rings rings = null;
        JsonObject placement = null;
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            String k = e.getKey();
            String path = base + "." + k;
            if (!SET_KEYS.contains(k)) {
                warn.add(path + ": unknown field, dropped");
                continue;
            }
            if (k.equals("weights")) {
                weights = readWeights(NativeKind.SET, e.getValue(), path, warn);
                continue;
            }
            if (k.equals("rings")) {
                rings = readRings(e.getValue(), path, warn);
                continue;
            }
            JsonElement v = value(NativeKind.SET, k, path, e.getValue(), warn);
            if (v == null) {
                continue;
            }
            switch (k) {
                case "spacing" -> spacing = v.getAsInt();
                case "separation" -> separation = v.getAsInt();
                case "spread" -> spread = v.getAsString().equals("triangular")
                        ? RandomSpreadType.TRIANGULAR : RandomSpreadType.LINEAR;
                case "salt" -> salt = v.getAsInt();
                case "frequency" -> frequency = OverridePaths.roundFrequency(v.getAsFloat());
                case "scale" -> scale = v.getAsFloat();
                case "placement" -> placement = v.getAsJsonObject();
                default -> {
                }
            }
        }
        if (spacing != null && separation != null && separation >= spacing) {
            warn.add(base + ".separation: must be less than spacing, dropped");
            separation = null;
        }
        return new SetRecord(spacing, separation, spread, salt, frequency, scale, weights, rings, placement);
    }

    private static @Nullable Rings readRings(JsonElement el, String base, List<String> warn) {
        if (!el.isJsonObject()) {
            warn.add(base + ": not an object, dropped");
            return null;
        }
        Integer distance = null, spread = null, count = null;
        for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
            String path = base + "." + e.getKey();
            JsonElement v = value(NativeKind.SET, "rings." + e.getKey(), path, e.getValue(), warn);
            if (v == null) {
                continue;
            }
            switch (e.getKey()) {
                case "distance" -> distance = v.getAsInt();
                case "spread" -> spread = v.getAsInt();
                case "count" -> count = v.getAsInt();
                default -> {
                }
            }
        }
        Rings r = new Rings(distance, spread, count);
        return r.isEmpty() ? null : r;
    }

    private static Map<ResourceLocation, Integer> readWeights(NativeKind owner, JsonElement el, String base,
                                                              List<String> warn) {
        Map<ResourceLocation, Integer> out = new LinkedHashMap<>();
        if (!el.isJsonObject()) {
            warn.add(base + ": not an object, dropped");
            return out;
        }
        for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
            String path = base + "." + e.getKey();
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            if (id == null) {
                warn.add(path + ": not a valid ID, dropped");
                continue;
            }
            JsonElement v = value(owner, OverridePaths.WEIGHTS + "." + e.getKey(), path, e.getValue(), warn);
            if (v != null) {
                out.put(id, v.getAsInt());
            }
        }
        return out;
    }

    private static StructureRecord readStructure(JsonObject o, String base, List<String> warn) {
        Boolean enabled = null;
        Biomes biomes = null;
        List<ResourceLocation> exclude = List.of();
        FitChoice fit = FitChoice.DEFAULT;
        String replacedBy = null;
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            String k = e.getKey();
            String path = base + "." + k;
            if (!STRUCTURE_KEYS.contains(k)) {
                warn.add(path + ": unknown field, dropped");
                continue;
            }
            switch (k) {
                case "biomes" -> biomes = readBiomes(e.getValue(), path, warn);
                case "dimensions" -> {
                    if (!e.getValue().isJsonObject()) {
                        warn.add(path + ": not an object, dropped");
                        break;
                    }
                    JsonObject d = e.getValue().getAsJsonObject();
                    for (String dk : d.keySet()) {
                        if (!dk.equals("exclude")) {
                            warn.add(path + "." + dk + ": unknown field, dropped");
                        }
                    }
                    JsonElement v = d.has("exclude")
                            ? value(NativeKind.STRUCTURE, "dimensions.exclude", path + ".exclude", d.get("exclude"),
                            warn) : null;
                    if (v != null) {
                        exclude = ids(v.getAsJsonArray());
                    }
                }
                default -> {
                    JsonElement v = value(NativeKind.STRUCTURE, k, path, e.getValue(), warn);
                    if (v == null) {
                        break;
                    }
                    switch (k) {
                        case "enabled" -> enabled = v.getAsBoolean();
                        case "terrainFit" -> fit = fitChoice(v.getAsString());
                        case "replacedBy" -> replacedBy = v.getAsString();
                        default -> {
                        }
                    }
                }
            }
        }
        return new StructureRecord(enabled, biomes, exclude, fit, replacedBy);
    }

    private static @Nullable Biomes readBiomes(JsonElement el, String base, List<String> warn) {
        if (!el.isJsonObject()) {
            warn.add(base + ": not an object, dropped");
            return null;
        }
        BiomeMode mode = BiomeMode.ADJUST;
        List<String> add = List.of(), remove = List.of();
        for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
            String path = base + "." + e.getKey();
            JsonElement v = value(NativeKind.STRUCTURE, "biomes." + e.getKey(), path, e.getValue(), warn);
            if (v == null) {
                continue;
            }
            switch (e.getKey()) {
                case "mode" -> mode = v.getAsString().equals("replace") ? BiomeMode.REPLACE : BiomeMode.ADJUST;
                case "add" -> add = TagUpgrade.list(strings(v.getAsJsonArray()));
                case "remove" -> remove = TagUpgrade.list(strings(v.getAsJsonArray()));
                default -> {
                }
            }
        }
        Biomes b = new Biomes(mode, add, remove);
        return b.isDefault() ? null : b;
    }

    private static @Nullable TemplateRecord readTemplate(JsonObject o, String base, List<String> warn) {
        JsonElement entry = o.get("entry");
        JsonElement hash = o.get("hash");
        if (entry == null || !OverridePaths.isString(entry) || !SwIds.validId(entry.getAsString())) {
            warn.add(base + ".entry: not a valid library ID, record dropped");
            return null;
        }
        if (hash == null || !OverridePaths.isString(hash) || !HASH.matcher(hash.getAsString()).matches()) {
            warn.add(base + ".hash: not a valid hash, record dropped");
            return null;
        }
        return new TemplateRecord(entry.getAsString(), hash.getAsString());
    }

    private static PoolRecord readPool(JsonObject o, String base, List<String> warn) {
        Map<ResourceLocation, Integer> weights = Map.of();
        List<ResourceLocation> remove = List.of();
        List<PoolAdd> add = List.of();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            String k = e.getKey();
            String path = base + "." + k;
            switch (k) {
                case "weights" -> weights = readWeights(NativeKind.POOL, e.getValue(), path, warn);
                case "remove" -> {
                    JsonElement v = value(NativeKind.POOL, k, path, e.getValue(), warn);
                    if (v != null) {
                        remove = ids(v.getAsJsonArray());
                    }
                }
                case "add" -> {
                    JsonElement v = value(NativeKind.POOL, k, path, e.getValue(), warn);
                    if (v != null) {
                        List<PoolAdd> list = new ArrayList<>();
                        for (JsonElement x : v.getAsJsonArray()) {
                            JsonObject a = x.getAsJsonObject();
                            list.add(new PoolAdd(ResourceLocation.parse(a.get("template").getAsString()),
                                    ResourceLocation.parse(a.get("like").getAsString()), a.get("weight").getAsInt()));
                        }
                        add = list;
                    }
                }
                default -> warn.add(path + ": unknown field, dropped");
            }
        }
        return new PoolRecord(weights, remove, add);
    }

    /** 按白名单查一个值；不合规记警告返回 null，null 值也当没写。 */
    private static @Nullable JsonElement value(NativeKind owner, String key, String path, JsonElement v,
                                               List<String> warn) {
        OverridePaths.PathInfo info = OverridePaths.find(owner, key);
        if (info == null) {
            warn.add(path + ": unknown field, dropped");
            return null;
        }
        if (v == null || v.isJsonNull()) {
            return null;
        }
        FieldError err = OverridePaths.check(info, path, v);
        if (err != null) {
            warn.add(path + ": " + err.key() + " " + err.args() + ", dropped");
            return null;
        }
        return v;
    }

    private static @Nullable JsonObject object(JsonObject parent, String key, String path, List<String> warn) {
        JsonElement v = parent.get(key);
        if (v == null || v.isJsonNull()) {
            return null;
        }
        if (!v.isJsonObject()) {
            warn.add(path + ": not an object, dropped");
            return null;
        }
        return v.getAsJsonObject();
    }

    private static List<ResourceLocation> ids(JsonArray a) {
        List<ResourceLocation> out = new ArrayList<>(a.size());
        for (JsonElement x : a) {
            out.add(ResourceLocation.parse(x.getAsString()));
        }
        return out;
    }

    private static List<String> strings(JsonArray a) {
        List<String> out = new ArrayList<>(a.size());
        for (JsonElement x : a) {
            out.add(x.getAsString());
        }
        return out;
    }

    private static FitChoice fitChoice(String s) {
        return switch (s) {
            case "on" -> FitChoice.ON;
            case "off" -> FitChoice.OFF;
            default -> FitChoice.DEFAULT;
        };
    }

    // ---- 写 ----

    public static String write(OverridesSnapshot s) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        Global g = s.global();
        Global d = Global.DEFAULT;
        JsonObject spacing = new JsonObject();
        if (g.scale() != d.scale()) {
            spacing.addProperty("scale", g.scale());
        }
        if (g.own() != d.own()) {
            spacing.addProperty("own", g.own());
        }
        if (g.rings() != d.rings()) {
            spacing.addProperty("rings", g.rings());
        }
        if (g.approximate() != d.approximate()) {
            spacing.addProperty("approximate", g.approximate());
        }
        if (spacing.size() > 0) {
            root.add("spacing", spacing);
        }
        section(root, "sets", s.sets(), OverrideCodec::writeSet);
        section(root, "structures", s.structures(), OverrideCodec::writeStructure);
        section(root, "templates", s.templates(), t -> {
            JsonObject o = new JsonObject();
            o.addProperty("entry", t.entry());
            o.addProperty("hash", t.hash());
            return o;
        });
        section(root, "pools", s.pools(), OverrideCodec::writePool);
        if (!s.carriers().isEmpty()) {
            Map<String, String> sorted = new TreeMap<>();
            s.carriers().forEach((k, v) -> sorted.put(k.toString(), v.toString()));
            JsonObject c = new JsonObject();
            sorted.forEach(c::addProperty);
            root.add("carriers", c);
        }
        return GSON.toJson(root) + "\n";
    }

    private static <T> void section(JsonObject root, String key, Map<ResourceLocation, T> records,
                                    java.util.function.Function<T, JsonObject> writer) {
        // ID 排序，同一份内容每次写出逐字相同
        Map<String, JsonObject> sorted = new TreeMap<>();
        for (Map.Entry<ResourceLocation, T> e : records.entrySet()) {
            JsonObject o = writer.apply(e.getValue());
            if (o.size() > 0) {
                sorted.put(e.getKey().toString(), o);
            }
        }
        if (sorted.isEmpty()) {
            return;
        }
        JsonObject sec = new JsonObject();
        sorted.forEach(sec::add);
        root.add(key, sec);
    }

    private static JsonObject writeSet(SetRecord r) {
        JsonObject o = new JsonObject();
        if (r.spacing() != null) {
            o.addProperty("spacing", r.spacing());
        }
        if (r.separation() != null) {
            o.addProperty("separation", r.separation());
        }
        if (r.spread() != null) {
            o.addProperty("spread", r.spread().getSerializedName());
        }
        if (r.salt() != null) {
            o.addProperty("salt", r.salt());
        }
        if (r.frequency() != null) {
            o.addProperty("frequency", r.frequency());
        }
        if (r.scale() != null) {
            o.addProperty("scale", r.scale());
        }
        if (!r.weights().isEmpty()) {
            o.add("weights", weights(r.weights()));
        }
        if (r.rings() != null && !r.rings().isEmpty()) {
            JsonObject rings = new JsonObject();
            if (r.rings().distance() != null) {
                rings.addProperty("distance", r.rings().distance());
            }
            if (r.rings().spread() != null) {
                rings.addProperty("spread", r.rings().spread());
            }
            if (r.rings().count() != null) {
                rings.addProperty("count", r.rings().count());
            }
            o.add("rings", rings);
        }
        if (r.placement() != null) {
            o.add("placement", r.placement().deepCopy());
        }
        return o;
    }

    private static JsonObject writeStructure(StructureRecord r) {
        JsonObject o = new JsonObject();
        if (r.enabled() != null) {
            o.addProperty("enabled", r.enabled());
        }
        if (r.biomes() != null && !r.biomes().isDefault()) {
            JsonObject b = new JsonObject();
            if (r.biomes().mode() != BiomeMode.ADJUST) {
                b.addProperty("mode", r.biomes().mode().getSerializedName());
            }
            if (!r.biomes().add().isEmpty()) {
                b.add("add", stringArray(r.biomes().add()));
            }
            if (!r.biomes().remove().isEmpty()) {
                b.add("remove", stringArray(r.biomes().remove()));
            }
            o.add("biomes", b);
        }
        if (!r.dimensionsExclude().isEmpty()) {
            JsonObject d = new JsonObject();
            d.add("exclude", idArray(r.dimensionsExclude()));
            o.add("dimensions", d);
        }
        if (r.terrainFit() != FitChoice.DEFAULT) {
            o.addProperty("terrainFit", r.terrainFit().getSerializedName());
        }
        if (r.replacedBy() != null) {
            o.addProperty("replacedBy", r.replacedBy());
        }
        return o;
    }

    private static JsonObject writePool(PoolRecord r) {
        JsonObject o = new JsonObject();
        if (!r.weights().isEmpty()) {
            o.add("weights", weights(r.weights()));
        }
        if (!r.remove().isEmpty()) {
            o.add("remove", idArray(r.remove()));
        }
        if (!r.add().isEmpty()) {
            JsonArray a = new JsonArray();
            for (PoolAdd p : r.add()) {
                JsonObject x = new JsonObject();
                x.addProperty("template", p.template().toString());
                x.addProperty("like", p.like().toString());
                x.addProperty("weight", p.weight());
                a.add(x);
            }
            o.add("add", a);
        }
        return o;
    }

    private static JsonObject weights(Map<ResourceLocation, Integer> w) {
        JsonObject o = new JsonObject();
        w.entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().toString()))
                .forEach(e -> o.addProperty(e.getKey().toString(), e.getValue()));
        return o;
    }

    private static JsonArray stringArray(List<String> list) {
        JsonArray a = new JsonArray();
        list.forEach(a::add);
        return a;
    }

    private static JsonArray idArray(List<ResourceLocation> list) {
        JsonArray a = new JsonArray();
        list.forEach(id -> a.add(id.toString()));
        return a;
    }
}
