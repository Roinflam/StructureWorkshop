package pers.roinflam.structworkshop.client.ui.screen;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ValidationContext;

/**
 * 客户端实时校验用的「当前游戏里有什么」：群系和维度取连接的注册表，方块取内置注册表；
 * 战利品表、结构集客户端看不到，一律回答「有」，免得误报（以服务端的校验为准）。
 */
public final class ClientValidationContext implements ValidationContext {
    private final List<StructureEntry> others;

    public ClientValidationContext(List<StructureEntry> others) {
        this.others = others;
    }

    public static ClientValidationContext forEntry(String selfId) {
        List<StructureEntry> list = new java.util.ArrayList<>();
        for (StructureEntry e : LibraryClientState.get().cachedEntries()) {
            if (!e.id().equals(selfId)) {
                list.add(e);
            }
        }
        return new ClientValidationContext(list);
    }

    private static Optional<Registry<Biome>> biomes() {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c == null) {
            return Optional.empty();
        }
        return c.registryAccess().registry(Registries.BIOME);
    }

    @Override
    public boolean dimensionKnown(ResourceLocation id) {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c == null) {
            return true;
        }
        for (ResourceKey<Level> k : c.levels()) {
            if (k.location().equals(id)) {
                return true;
            }
        }
        // 客户端只知道服务端告诉它的维度；没列出来的按「不知道」回答有，由服务端判
        return c.levels().isEmpty();
    }

    @Override
    public boolean biomeKnown(ResourceLocation id) {
        return biomes().map(r -> r.containsKey(id)).orElse(true);
    }

    @Override
    public boolean biomeTagKnown(ResourceLocation id) {
        return biomes().map(r -> r.getTag(TagKey.create(Registries.BIOME, id)).isPresent()).orElse(true);
    }

    @Override
    public int biomeMatchCount(StructureEntry.Where where) {
        Optional<Registry<Biome>> reg = biomes();
        if (reg.isEmpty()) {
            return -1;
        }
        return matchCount(reg.get(), where.biomes(), where.excludeBiomes());
    }

    /** ∪包含 − ∪排除（包含空 = 全部）里的群系个数。 */
    public static int matchCount(Registry<Biome> reg, List<String> include, List<String> exclude) {
        Set<ResourceLocation> in = new HashSet<>();
        if (include.isEmpty()) {
            in.addAll(reg.keySet());
        } else {
            for (String ref : include) {
                in.addAll(resolve(reg, ref));
            }
        }
        for (String ref : exclude) {
            in.removeAll(resolve(reg, ref));
        }
        return in.size();
    }

    /** 一个「ID 或 #标签」对应的群系 ID 集合。 */
    public static Set<ResourceLocation> resolve(Registry<Biome> reg, String ref) {
        Set<ResourceLocation> out = new HashSet<>();
        if (ref.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(ref.substring(1));
            if (tag == null) {
                return out;
            }
            Optional<HolderSet.Named<Biome>> set = reg.getTag(TagKey.create(Registries.BIOME, tag));
            if (set.isPresent()) {
                for (Holder<Biome> h : set.get()) {
                    h.unwrapKey().ifPresent(k -> out.add(k.location()));
                }
            }
        } else {
            ResourceLocation id = ResourceLocation.tryParse(ref);
            if (id != null && reg.containsKey(id)) {
                out.add(id);
            }
        }
        return out;
    }

    @Override
    public boolean structureSetKnown(ResourceLocation id) {
        return true;
    }

    @Override
    public boolean lootTableKnown(ResourceLocation id) {
        return true;
    }

    @Override
    public boolean blockKnown(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.containsKey(id);
    }

    @Override
    public boolean blockTagKnown(ResourceLocation id) {
        TagKey<Block> key = TagKey.create(Registries.BLOCK, id);
        return BuiltInRegistries.BLOCK.getTag(key).isPresent();
    }

    @Override
    public List<StructureEntry> others() {
        return others;
    }

    @Override
    public Limits limits() {
        return ClientSession.limits();
    }

    @Override
    public int dimensionMinY(ResourceLocation id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.dimension().location().equals(id)) {
            return mc.level.getMinBuildHeight();
        }
        return Integer.MIN_VALUE;
    }

    @Override
    public int dimensionMaxY(ResourceLocation id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.dimension().location().equals(id)) {
            return mc.level.getMaxBuildHeight() - 1;
        }
        return Integer.MAX_VALUE;
    }

    @Override
    public boolean dimensionHasCeiling(ResourceLocation id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.dimension().location().equals(id)) {
            return mc.level.dimensionType().hasCeiling();
        }
        return "minecraft".equals(id.getNamespace()) && "the_nether".equals(id.getPath());
    }
}
