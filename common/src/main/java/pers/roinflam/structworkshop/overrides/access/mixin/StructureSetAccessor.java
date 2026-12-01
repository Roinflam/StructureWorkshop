package pers.roinflam.structworkshop.overrides.access.mixin;

import java.util.List;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

// record 的字段：@Mutable 把 final 去掉。structures() 可能被别的模组包过（Structurify 每次返回一份拷贝），
// 要拿字段本身走 getStructures
@Mixin(StructureSet.class)
public interface StructureSetAccessor {
    @Accessor("structures")
    List<StructureSet.StructureSelectionEntry> structworkshop$getStructures();

    @Mutable
    @Accessor("structures")
    void structworkshop$setStructures(List<StructureSet.StructureSelectionEntry> structures);

    @Mutable
    @Accessor("placement")
    void structworkshop$setPlacement(StructurePlacement placement);
}
