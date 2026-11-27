package pers.roinflam.structworkshop.overrides.access.mixin;

import java.util.List;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

// record 的字段：@Mutable 把 final 去掉，读还走 record 自己的 structures() / placement()
@Mixin(StructureSet.class)
public interface StructureSetAccessor {
    @Mutable
    @Accessor("structures")
    void structworkshop$setStructures(List<StructureSet.StructureSelectionEntry> structures);

    @Mutable
    @Accessor("placement")
    void structworkshop$setPlacement(StructurePlacement placement);
}
