package pers.roinflam.structworkshop.overrides.access.mixin;

import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ConcentricRingsStructurePlacement.class)
public interface ConcentricRingsPlacementAccessor {
    @Mutable
    @Accessor("distance")
    void structworkshop$setDistance(int distance);

    @Mutable
    @Accessor("spread")
    void structworkshop$setSpread(int spread);

    @Mutable
    @Accessor("count")
    void structworkshop$setCount(int count);
}
