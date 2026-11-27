package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.data.ContentClass;

/**
 * 结构的内容分三类：拼图（有起始池）、按模板摆的结构（类型在下面的表里）、纯代码生成。
 * B 类只取 minecraft 命名空间下、以前缀开头的模板，这一条由调用方管。
 */
public final class ContentClassifier {
    // 键是结构类型 ID，不是结构 ID；海底废墟的类型叫 ocean_ruin，模板目录却叫 underwater_ruin。
    // 诡厄的破败府邸照抄原版林地府邸的摆法，用的就是原版 woodland_mansion/ 下的模板
    public static final Map<ResourceLocation, String> CODE_TEMPLATE_PREFIX = Map.of(
            ResourceLocation.fromNamespaceAndPath("minecraft", "igloo"), "igloo/",
            ResourceLocation.fromNamespaceAndPath("minecraft", "shipwreck"), "shipwreck/",
            ResourceLocation.fromNamespaceAndPath("minecraft", "ocean_ruin"), "underwater_ruin/",
            ResourceLocation.fromNamespaceAndPath("minecraft", "end_city"), "end_city/",
            ResourceLocation.fromNamespaceAndPath("minecraft", "woodland_mansion"), "woodland_mansion/",
            ResourceLocation.fromNamespaceAndPath("minecraft", "nether_fossil"), "nether_fossils/",
            ResourceLocation.fromNamespaceAndPath("minecraft", "ruined_portal"), "ruined_portal/",
            ResourceLocation.fromNamespaceAndPath("goety", "wrecked_mansion"), "woodland_mansion/");

    private static final String[] START_POOL_NAMES = {"start_pool", "start"};

    private ContentClassifier() {
    }

    public static ContentClass classify(Structure s, RegistryAccess access) {
        Optional<JsonElement> json;
        try {
            json = Structure.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, access), s).result();
        } catch (RuntimeException e) {
            return ContentClass.CODE;
        }
        if (json.isEmpty()) {
            return ContentClass.CODE;
        }
        if (json.get().isJsonObject() && json.get().getAsJsonObject().has("start_pool")) {
            return ContentClass.JIGSAW;
        }
        ResourceLocation type = BuiltInRegistries.STRUCTURE_TYPE.getKey(s.type());
        if (type != null && CODE_TEMPLATE_PREFIX.containsKey(type)) {
            return ContentClass.TEMPLATE;
        }
        return guessStartPool(s, access) != null ? ContentClass.JIGSAW : ContentClass.CODE;
    }

    /** 拼图结构的起始池：结构定义里写着的优先，没写的按命名习惯猜。 */
    public static @Nullable ResourceLocation startPool(Structure s, RegistryAccess access) {
        try {
            Optional<JsonElement> j = Structure.DIRECT_CODEC
                    .encodeStart(RegistryOps.create(JsonOps.INSTANCE, access), s).result();
            if (j.isPresent() && j.get().isJsonObject()) {
                JsonElement p = j.get().getAsJsonObject().get("start_pool");
                if (p != null && p.isJsonPrimitive() && p.getAsJsonPrimitive().isString()) {
                    return ResourceLocation.tryParse(p.getAsString());
                }
            }
        } catch (RuntimeException ignored) {
            // 编不出 JSON 的按代码生成处理，下面照样猜
        }
        return guessStartPool(s, access);
    }

    /**
     * 有的模组自己写结构类型、在代码里指定起始池（莫氏生物的修道院就是 mowziesmobs:monastery/start_pool），
     * 结构 JSON 里看不到。按「结构 ID 或类型 ID 后接 /start_pool、/start」找注册表里有没有这个池。
     */
    static @Nullable ResourceLocation guessStartPool(Structure s, RegistryAccess access) {
        var pools = access.registryOrThrow(Registries.TEMPLATE_POOL);
        for (ResourceLocation c : startPoolCandidates(access.registryOrThrow(Registries.STRUCTURE).getKey(s),
                BuiltInRegistries.STRUCTURE_TYPE.getKey(s.type()))) {
            if (pools.containsKey(c)) {
                return c;
            }
        }
        return null;
    }

    public static List<ResourceLocation> startPoolCandidates(@Nullable ResourceLocation structure,
                                                             @Nullable ResourceLocation type) {
        List<ResourceLocation> out = new ArrayList<>();
        for (ResourceLocation base : new ResourceLocation[]{structure, type}) {
            // 原版的类型（jigsaw 等）下面没有这种池，不猜，免得撞上数据包里碰巧同名的池
            if (base == null || base.getNamespace().equals("minecraft")) {
                continue;
            }
            for (String name : START_POOL_NAMES) {
                ResourceLocation c = ResourceLocation.tryBuild(base.getNamespace(), base.getPath() + "/" + name);
                if (c != null && !out.contains(c)) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    public static @Nullable String templatePrefix(ResourceLocation structureType) {
        return CODE_TEMPLATE_PREFIX.get(structureType);
    }
}
