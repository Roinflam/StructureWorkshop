package pers.roinflam.structworkshop.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

// 规则表在网络上、记忆文件里都写成同一种 JSON 对象：键是调色板里的原名（可能不是合法的资源路径，按原样比），值是字符串 = 换成这个方块、空串 = 清空、null = 保留，没出现的键也是保留。
// null 承载「保留并忘掉记住的规则」的意思，写出时不能丢：Gson 默认的 toJson 会把值为 null 的键整个省掉，所以规则表一律用 toJson 写。
public record RemapRule(RemapAction action, @Nullable ResourceLocation to) {
    public static final RemapRule KEEP = new RemapRule(RemapAction.KEEP, null);
    public static final RemapRule VOID = new RemapRule(RemapAction.VOID, null);
    public static final int MAX_RULES = 4096;
    public static final int MAX_NAME = 256;

    public RemapRule {
        if ((action == RemapAction.REPLACE) != (to != null)) {
            throw new IllegalArgumentException("REPLACE needs a target and only REPLACE has one");
        }
    }

    public static RemapRule replace(ResourceLocation to) {
        return new RemapRule(RemapAction.REPLACE, to);
    }

    public static final class BadRules extends Exception {
        public final String key;
        public final String[] args;

        public BadRules(String key, String... args) {
            super(key);
            this.key = key;
            this.args = args;
        }
    }

    public JsonElement toJsonValue() {
        return switch (action) {
            case KEEP -> JsonNull.INSTANCE;
            case VOID -> new com.google.gson.JsonPrimitive("");
            case REPLACE -> new com.google.gson.JsonPrimitive(String.valueOf(to));
        };
    }

    public static RemapRule fromJsonValue(String name, @Nullable JsonElement v) throws BadRules {
        if (v == null || v.isJsonNull()) {
            return KEEP;
        }
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) {
            throw new BadRules("msg.remap_bad_value", name);
        }
        String s = v.getAsString();
        if (s.isEmpty()) {
            return VOID;
        }
        ResourceLocation rl = ResourceLocation.tryParse(s);
        if (rl == null) {
            throw new BadRules("msg.remap_bad_value", name);
        }
        return replace(rl);
    }

    // 保留的条目也留在结果里（值是 KEEP），调用方靠它知道哪些要从记忆表里删掉。
    public static Map<String, RemapRule> parse(String json) throws BadRules {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            throw new BadRules("msg.remap_bad_json");
        }
        if (!root.isJsonObject()) {
            throw new BadRules("msg.remap_bad_json");
        }
        return parse(root.getAsJsonObject());
    }

    public static Map<String, RemapRule> parse(JsonObject obj) throws BadRules {
        if (obj.size() > MAX_RULES) {
            throw new BadRules("msg.remap_too_many", String.valueOf(MAX_RULES));
        }
        Map<String, RemapRule> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            String name = e.getKey();
            if (name.isEmpty() || name.length() > MAX_NAME) {
                throw new BadRules("msg.remap_bad_name", name.length() > 64 ? name.substring(0, 64) : name);
            }
            out.put(name, fromJsonValue(name, e.getValue()));
        }
        return Collections.unmodifiableMap(out);
    }

    public static String toJson(Map<String, RemapRule> rules) {
        JsonObject o = new JsonObject();
        rules.forEach((k, r) -> o.add(k, r.toJsonValue()));
        // JsonElement.toString 走的 JsonWriter 默认写出 null；别换成默认配置的 Gson.toJson
        return o.toString();
    }
}
