package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.PlacementKind;

/**
 * 开服那一刻注册表里的原样（数据包、别的模组在开服前改过的都算进来），之后只读。
 * 不是随机分布的集 spacing / separation 记 0，不是环形的三个 ring* 记 0。
 */
public record BaselineData(Map<ResourceLocation, SetBase> sets, Map<ResourceLocation, StructureBase> structures) {
    public static final BaselineData EMPTY = new BaselineData(Map.of(), Map.of());

    public BaselineData {
        sets = Map.copyOf(sets);
        structures = Map.copyOf(structures);
    }

    public record SetBase(ResourceLocation id, PlacementKind kind, ResourceLocation placementType,
                          JsonObject placementJson, StructurePlacement placement, StructureSet original,
                          int spacing, int separation, RandomSpreadType spread, int salt, float frequency,
                          int ringDistance, int ringSpread, int ringCount,
                          @Nullable ResourceLocation exclusionSet, int exclusionChunks,
                          List<Member> members, List<StructureSet.StructureSelectionEntry> entries) {
        // original 之后可能被访问层原地改写内容（swapSet 不换对象），原来的列表和摆放只认这里抄下的 entries / placement
        public SetBase {
            placementJson = placementJson.deepCopy();
            members = List.copyOf(members);
            entries = List.copyOf(entries);
        }
    }

    public record Member(ResourceLocation structure, int weight) {
    }

    public record StructureBase(ResourceLocation id, ResourceLocation type, Structure.StructureSettings settings,
                                ContentClass klass, List<ResourceLocation> sets) {
        public StructureBase {
            sets = List.copyOf(sets);
        }
    }
}
