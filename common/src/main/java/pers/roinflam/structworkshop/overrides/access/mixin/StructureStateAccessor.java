package pers.roinflam.structworkshop.overrides.access.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChunkGeneratorStructureState.class)
public interface StructureStateAccessor {
    @Mutable
    @Accessor("possibleStructureSets")
    void structworkshop$setPossibleStructureSets(List<Holder<StructureSet>> sets);

    @Accessor("placementsForStructure")
    Map<Structure, List<StructurePlacement>> structworkshop$getPlacementsForStructure();

    @Mutable
    @Accessor("placementsForStructure")
    void structworkshop$setPlacementsForStructure(Map<Structure, List<StructurePlacement>> placements);
}
