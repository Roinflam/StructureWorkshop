package pers.roinflam.structworkshop.library;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.storage.loot.LootDataType;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ValidationContext;

/**
 * 服务端校验时对「这个服务器里有什么」的回答，全部来自 server.registryAccess() 和战利品表管理器。
 * 一轮校验（一次重载、一次修改）建一个 {@link Factory}，注册表引用和群系匹配结果在这一轮里共用。
 */
public final class ServerValidationContext implements ValidationContext {
    private final Factory f;
    private final List<StructureEntry> others;

    private ServerValidationContext(Factory f, List<StructureEntry> others) {
        this.f = f;
        this.others = others;
    }

    /** 建校验上下文的工厂：服务端用注册表，纯存储测试用宽松的那个。 */
    @FunctionalInterface
    public interface ContextFactory {
        ValidationContext create(List<StructureEntry> others);
    }

    /** 测试和没有服务器时用：什么都认，只带上「别的条目」。 */
    public static ContextFactory lenient() {
        return others -> new ValidationContext() {
            @Override
            public boolean dimensionKnown(ResourceLocation id) {
                return true;
            }

            @Override
            public boolean biomeKnown(ResourceLocation id) {
                return true;
            }

            @Override
            public boolean biomeTagKnown(ResourceLocation id) {
                return true;
            }

            @Override
            public int biomeMatchCount(StructureEntry.Where where) {
                return -1;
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
                return true;
            }

            @Override
            public boolean blockTagKnown(ResourceLocation id) {
                return true;
            }

            @Override
            public List<StructureEntry> others() {
                return others;
            }

            @Override
            public Limits limits() {
                return Limits.fromConfig();
            }
        };
    }

    @Override
    public boolean blockForbidden(ResourceLocation id) {
        return CommandStrip.enabled() && CommandStrip.isCommandBlockId(id.toString());
    }

    /** 每次调用都按当前注册表新建一个工厂（数据包 /reload 之后战利品表、标签会变）。 */
    public static ContextFactory forServer(MinecraftServer server) {
        return others -> new ServerValidationContext(Factory.current(server), others);
    }

    /** 一轮校验共用的东西：注册表、战利品表集合、群系匹配缓存。 */
    public static final class Factory {
        private static volatile Factory last;
        private final MinecraftServer server;
        private final RegistryAccess access;
        private final long stamp;
        final Registry<LevelStem> stems;
        final Registry<Biome> biomes;
        final Registry<StructureSet> sets;
        final Set<ResourceLocation> loot;
        final Limits limits;
        private final Map<StructureEntry.Where, Integer> matchCache = new HashMap<>();

        private Factory(MinecraftServer server, long stamp) {
            this.server = server;
            this.access = server.registryAccess();
            this.stamp = stamp;
            this.stems = access.registryOrThrow(Registries.LEVEL_STEM);
            this.biomes = access.registryOrThrow(Registries.BIOME);
            this.sets = access.registryOrThrow(Registries.STRUCTURE_SET);
            this.loot = new HashSet<>(server.getLootData().getKeys(LootDataType.TABLE));
            this.limits = Limits.fromConfig();
        }

        /** 同一 tick 里反复校验时复用上一个工厂；注册表对象换了（/reload）或跨了 tick 就新建。 */
        static Factory current(MinecraftServer server) {
            long stamp = server.getTickCount();
            Factory f = last;
            if (f != null && f.server == server && f.access == server.registryAccess() && f.stamp == stamp) {
                return f;
            }
            f = new Factory(server, stamp);
            last = f;
            return f;
        }

        synchronized int matchCount(StructureEntry.Where where) {
            return matchCache.computeIfAbsent(where, this::computeMatch);
        }

        private int computeMatch(StructureEntry.Where where) {
            Set<Holder<Biome>> candidates = new HashSet<>();
            List<ResourceLocation> dims = where.dimensions();
            for (Map.Entry<net.minecraft.resources.ResourceKey<LevelStem>, LevelStem> e : stems.entrySet()) {
                ResourceLocation id = e.getKey().location();
                if ((!dims.isEmpty() && !dims.contains(id)) || where.excludeDimensions().contains(id)) {
                    continue;
                }
                candidates.addAll(e.getValue().generator().getBiomeSource().possibleBiomes());
            }
            if (candidates.isEmpty()) {
                return dims.isEmpty() ? -1 : 0;
            }
            Set<Holder<Biome>> included = where.biomes().isEmpty() ? candidates : expand(where.biomes());
            Set<Holder<Biome>> excluded = expand(where.excludeBiomes());
            int n = 0;
            for (Holder<Biome> h : candidates) {
                if (included.contains(h) && !excluded.contains(h)) {
                    n++;
                }
            }
            return n;
        }

        private Set<Holder<Biome>> expand(List<String> list) {
            Set<Holder<Biome>> out = new HashSet<>();
            for (String s : list) {
                boolean tag = s.startsWith("#");
                ResourceLocation rl = ResourceLocation.tryParse(tag ? s.substring(1) : s);
                if (rl == null) {
                    continue;
                }
                if (tag) {
                    biomes.getTag(TagKey.create(Registries.BIOME, rl)).ifPresent(named -> {
                        for (Holder<Biome> h : named) {
                            out.add(h);
                        }
                    });
                } else {
                    biomes.getHolder(net.minecraft.resources.ResourceKey.create(Registries.BIOME, rl))
                            .ifPresent(out::add);
                }
            }
            return out;
        }

        @Nullable DimensionType dimType(ResourceLocation id) {
            LevelStem stem = stems.get(id);
            return stem == null ? null : stem.type().value();
        }
    }

    @Override
    public boolean dimensionKnown(ResourceLocation id) {
        return f.stems.containsKey(id);
    }

    @Override
    public boolean biomeKnown(ResourceLocation id) {
        return f.biomes.containsKey(id);
    }

    @Override
    public boolean biomeTagKnown(ResourceLocation id) {
        return f.biomes.getTag(TagKey.create(Registries.BIOME, id)).isPresent();
    }

    @Override
    public int biomeMatchCount(StructureEntry.Where where) {
        return f.matchCount(where);
    }

    @Override
    public boolean structureSetKnown(ResourceLocation id) {
        return f.sets.containsKey(id);
    }

    @Override
    public boolean lootTableKnown(ResourceLocation id) {
        return f.loot.contains(id);
    }

    @Override
    public boolean blockKnown(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.containsKey(id);
    }

    @Override
    public boolean blockTagKnown(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getTag(TagKey.create(Registries.BLOCK, id)).map(HolderSet.Named::size)
                .isPresent();
    }

    @Override
    public List<StructureEntry> others() {
        return others;
    }

    @Override
    public Limits limits() {
        return f.limits;
    }

    @Override
    public int dimensionMinY(ResourceLocation id) {
        DimensionType t = f.dimType(id);
        return t == null ? Integer.MIN_VALUE : t.minY();
    }

    @Override
    public int dimensionMaxY(ResourceLocation id) {
        DimensionType t = f.dimType(id);
        return t == null ? Integer.MAX_VALUE : t.minY() + t.height() - 1;
    }

    @Override
    public boolean dimensionHasCeiling(ResourceLocation id) {
        DimensionType t = f.dimType(id);
        return t != null && t.hasCeiling();
    }
}
