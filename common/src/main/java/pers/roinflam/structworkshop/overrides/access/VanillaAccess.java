package pers.roinflam.structworkshop.overrides.access;

import com.mojang.datafixers.util.Pair;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

// 所有碰原版私有字段的动作都只走这里，实现是 accessor mixin（overrides.access.mixin 包）。
// accessor 没应用上时各方法抛 AccessException，调用方先看 selfCheck() 的档位，别指望靠捕获异常兜底。
// 结构集是原地改的：swapSet 之后 holder.value() 还是原来那个对象，只是内容换成了 next 的。
public interface VanillaAccess {
    static VanillaAccess get() {
        return MixinAccess.instance();
    }

    Check selfCheck();                                                     // 17.5 的三档，另带「按维度排除」能不能做
    boolean inPlaceSpacing(StructurePlacement p);                          // 17.2 的探测：原地可改的随机分布
    int readSpacing(RandomSpreadStructurePlacement p);                     // 读基类字段，和写走同一条路
    int readSeparation(RandomSpreadStructurePlacement p);
    void writeSpacing(RandomSpreadStructurePlacement p, int spacing);      // 单个字段各写各的，三步怎么排由 Applier 管
    void writeSeparation(RandomSpreadStructurePlacement p, int separation);
    void setSpreadType(RandomSpreadStructurePlacement p, RandomSpreadType t);
    void setSalt(StructurePlacement p, int salt);
    void setFrequency(StructurePlacement p, float f);
    float readFrequency(StructurePlacement p);
    int readSalt(StructurePlacement p);
    void setRings(ConcentricRingsStructurePlacement p, int distance, int spread, int count);
    void setBiomes(Structure s, HolderSet<Biome> biomes);                  // 其余三项从对象上现在的设置带上
    void restoreSettings(Structure s, Structure.StructureSettings original);          // 恢复默认：写回基线记的那个对象
    // 把 next 的列表和摆放写进 holder 现绑的对象（不换对象、不动注册表）；next 就是现绑的对象时还原成第一次改之前的内容。
    // reg、previousOwn 现在用不着，留在签名里免得调用方跟着改
    void swapSet(Registry<StructureSet> reg, Holder.Reference<StructureSet> holder, StructureSet next, StructureSet previousOwn);
    List<Holder<StructureSet>> possibleSets(ChunkGeneratorStructureState st);
    void replacePossibleSets(ChunkGeneratorStructureState st, List<Holder<StructureSet>> all);
    Map<Structure, List<StructurePlacement>> placements(ChunkGeneratorStructureState st);   // 返回拷贝
    void replacePlacements(ChunkGeneratorStructureState st, Map<Structure, List<StructurePlacement>> all);
    void clearFeatureChecks(ServerLevel level);
    void rebuildPool(StructureTemplatePool pool, List<Pair<StructurePoolElement, Integer>> raw);   // E9，只在开服时调

    enum Level {
        FULL,
        PARTIAL,
        UNAVAILABLE
    }

    // reasonCode 原样放进 S2CNativeState，只有 UNAVAILABLE 时不是 REASON_NONE。
    // possibleSets / placements / featureChecks 三项缺了是 PARTIAL；pools 缺了只停模板池那一项，不影响档位。
    record Check(Level level, byte reasonCode, boolean possibleSets, boolean placements, boolean featureChecks,
                 boolean pools, List<String> missing) {
        public static final byte REASON_NONE = 0;
        public static final byte REASON_PLACEMENT = 1;
        public static final byte REASON_BIOMES = 2;
        public static final byte REASON_SET_SWAP = 3;
        // 17.11：混合端把每个世界列表里的 Holder 换成了没有键的对象。查这一项要等世界建出来，由调用方判定后自己降档
        public static final byte REASON_UNKEYED_HOLDERS = 4;

        public Check {
            missing = List.copyOf(missing);
        }

        public boolean available() {
            return level != Level.UNAVAILABLE;
        }

        public boolean partial() {
            return level == Level.PARTIAL;
        }

        public boolean dimensionExclude() {
            return available() && possibleSets && placements;
        }
    }
}
