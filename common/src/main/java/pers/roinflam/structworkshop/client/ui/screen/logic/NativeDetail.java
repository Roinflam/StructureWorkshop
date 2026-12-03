package pers.roinflam.structworkshop.client.ui.screen.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PlacementKind;

/**
 * 解析好的 S2CNativeDetail.json。形状见 feat-design/native-detail-json.md；缺的键按默认处理，
 * 服务端少写几项时界面只是少显示一行。
 */
public final class NativeDetail {
    public record Member(ResourceLocation id, int weight, int current) {
    }

    public record Exclusion(ResourceLocation set, int chunks) {
    }

    private final NativeKind kind;
    private final ResourceLocation id;
    private final long rev;
    private final JsonObject root;
    private final Map<String, JsonElement> defaults;
    private final Map<String, JsonElement> override;
    private final Map<String, JsonElement> effective;
    private final Map<String, JsonElement> afterRestart;
    private final Set<String> restartPending;

    private NativeDetail(NativeKind kind, ResourceLocation id, long rev, JsonObject root) {
        this.kind = kind;
        this.id = id;
        this.rev = rev;
        this.root = root;
        this.defaults = flat(root.get("default"));
        this.override = flat(root.get("override"));
        this.effective = flat(root.get("effective"));
        this.afterRestart = flat(root.get("afterRestart"));
        this.restartPending = new LinkedHashSet<>(strings(root.get("restartPending")));
    }

    /** JSON 解不出来时返回 null。 */
    @Nullable
    public static NativeDetail parse(NativeKind kind, ResourceLocation id, long rev, String json) {
        try {
            JsonElement e = JsonParser.parseString(json);
            return new NativeDetail(kind, id, rev, e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject());
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static NativeDetail of(NativeKind kind, ResourceLocation id, long rev, JsonObject root) {
        return new NativeDetail(kind, id, rev, root.deepCopy());
    }

    public NativeKind kind() {
        return kind;
    }

    public ResourceLocation id() {
        return id;
    }

    public long rev() {
        return rev;
    }

    public JsonObject root() {
        return root;
    }

    public Map<String, JsonElement> defaults() {
        return defaults;
    }

    public Map<String, JsonElement> override() {
        return override;
    }

    public Map<String, JsonElement> effective() {
        return effective;
    }

    /** 记录里有就用记录的，否则基线；都没有是 JsonNull。 */
    public JsonElement current(String path) {
        JsonElement v = override.get(path);
        if (v == null) {
            v = defaults.get(path);
        }
        return v == null ? JsonNull.INSTANCE : v;
    }

    public JsonElement defaultValue(String path) {
        JsonElement v = defaults.get(path);
        return v == null ? JsonNull.INSTANCE : v;
    }

    @Nullable
    public JsonElement effectiveValue(String path) {
        return effective.get(path);
    }

    /** 要重启才生效、重启后和现在在用的不一样时，重启后的值；别的情况 null。 */
    @Nullable
    public JsonElement afterRestart(String path) {
        return afterRestart.get(path);
    }

    public boolean overridden(String path) {
        return override.containsKey(path);
    }

    public boolean restartPending(String path) {
        return restartPending.contains(path);
    }

    public Set<String> restartPendingPaths() {
        return restartPending;
    }

    public List<Component> warnings() {
        List<Component> out = new ArrayList<>();
        JsonElement w = root.get("warnings");
        if (w == null || !w.isJsonArray()) {
            return out;
        }
        for (JsonElement e : w.getAsJsonArray()) {
            if (e.isJsonPrimitive()) {
                out.add(Component.literal(e.getAsString()));
            } else if (e.isJsonObject() && e.getAsJsonObject().has("key")) {
                JsonObject o = e.getAsJsonObject();
                List<Object> args = new ArrayList<>();
                for (JsonElement a : array(o.get("args"))) {
                    args.add(a.isJsonPrimitive() ? a.getAsString() : a.toString());
                }
                out.add(Component.translatable(o.get("key").getAsString(), args.toArray()));
            }
        }
        return out;
    }

    // ---- 集 ----

    public PlacementKind placement() {
        String s = str("placement", "");
        for (PlacementKind k : PlacementKind.values()) {
            if (k.name().toLowerCase(Locale.ROOT).equals(s)) {
                return k;
            }
        }
        return PlacementKind.OTHER;
    }

    public String placementType() {
        return str("placementType", "");
    }

    public JsonObject placementJson() {
        JsonElement e = root.get("placementJson");
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    public String frequencyMethod() {
        return str("frequencyMethod", "default");
    }

    public float scale() {
        JsonElement e = root.get("scale");
        return e != null && e.isJsonPrimitive() ? e.getAsFloat() : 1f;
    }

    public boolean takenOver() {
        JsonElement e = root.get("takenOver");
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }

    public boolean scaleApplies() {
        JsonElement e = root.get("scaleApplies");
        return e == null || !e.isJsonPrimitive() || e.getAsBoolean();
    }

    @Nullable
    public Exclusion exclusion() {
        JsonElement e = root.get("exclusion");
        if (e == null || !e.isJsonObject()) {
            return null;
        }
        ResourceLocation set = rl(e.getAsJsonObject().get("set"));
        return set == null ? null : new Exclusion(set, intOf(e.getAsJsonObject().get("chunks"), 0));
    }

    public List<Member> members() {
        List<Member> out = new ArrayList<>();
        for (JsonElement e : array(root.get("members"))) {
            if (!e.isJsonObject()) {
                continue;
            }
            JsonObject o = e.getAsJsonObject();
            ResourceLocation mid = rl(o.get("id"));
            if (mid != null) {
                int w = intOf(o.get("weight"), 1);
                out.add(new Member(mid, w, intOf(o.get("current"), w)));
            }
        }
        return out;
    }

    // ---- 结构 ----

    public String type() {
        return str("type", "");
    }

    public String step() {
        return str("step", "");
    }

    public String adaptation() {
        return str("adaptation", "");
    }

    public ContentClass klass() {
        String s = str("klass", "");
        for (ContentClass c : ContentClass.values()) {
            if (c.name().toLowerCase(Locale.ROOT).equals(s)) {
                return c;
            }
        }
        return ContentClass.CODE;
    }

    public List<ResourceLocation> sets() {
        return rls(root.get("sets"));
    }

    public String biomesDefault() {
        return str("biomesDefault", "");
    }

    public List<String> biomesExpanded() {
        return strings(root.get("biomesExpanded"));
    }

    public int biomesTotal() {
        return intOf(root.get("biomesTotal"), biomesExpanded().size());
    }

    public List<ResourceLocation> dimensions() {
        return rls(root.get("dimensions"));
    }

    public List<ResourceLocation> levels() {
        return rls(root.get("levels"));
    }

    public boolean dimExcludeAvailable() {
        JsonElement e = root.get("dimExcludeAvailable");
        return e == null || !e.isJsonPrimitive() || e.getAsBoolean();
    }

    public int dimExcludeReason() {
        return intOf(root.get("dimExcludeReason"), 0);
    }

    // ---- 全局 ----

    public List<ResourceLocation> scaledSets() {
        return rls(root.get("scaledSets"));
    }

    public List<ResourceLocation> excludedSets() {
        return rls(root.get("excludedSets"));
    }

    // ---- 工具 ----

    private String str(String key, String fallback) {
        JsonElement e = root.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
    }

    private static Map<String, JsonElement> flat(@Nullable JsonElement e) {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        if (e != null && e.isJsonObject()) {
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
                out.put(en.getKey(), en.getValue());
            }
        }
        return out;
    }

    static JsonArray array(@Nullable JsonElement e) {
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    public static List<String> strings(@Nullable JsonElement e) {
        List<String> out = new ArrayList<>();
        for (JsonElement x : array(e)) {
            if (x.isJsonPrimitive()) {
                out.add(x.getAsString());
            }
        }
        return out;
    }

    private static List<ResourceLocation> rls(@Nullable JsonElement e) {
        List<ResourceLocation> out = new ArrayList<>();
        for (String s : strings(e)) {
            ResourceLocation r = ResourceLocation.tryParse(s);
            if (r != null) {
                out.add(r);
            }
        }
        return out;
    }

    @Nullable
    private static ResourceLocation rl(@Nullable JsonElement e) {
        return e != null && e.isJsonPrimitive() ? ResourceLocation.tryParse(e.getAsString()) : null;
    }

    public static int intOf(@Nullable JsonElement e, int fallback) {
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsInt() : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public static float floatOf(@Nullable JsonElement e, float fallback) {
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsFloat() : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public static boolean boolOf(@Nullable JsonElement e, boolean fallback) {
        return e != null && e.isJsonPrimitive() ? e.getAsBoolean() : fallback;
    }

    public static String strOf(@Nullable JsonElement e, String fallback) {
        return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
    }
}
