package pers.roinflam.structworkshop.overrides.access.mixin;

import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

// 这几个 accessor 都是原版字段，remap 开着，写官方名，refmap 里换成各平台的名字
@Mixin(StructurePlacement.class)
public interface StructurePlacementAccessor {
    @Accessor("frequency")
    float structworkshop$getFrequency();

    @Mutable
    @Accessor("frequency")
    void structworkshop$setFrequency(float frequency);

    @Accessor("salt")
    int structworkshop$getSalt();

    @Mutable
    @Accessor("salt")
    void structworkshop$setSalt(int salt);
}
