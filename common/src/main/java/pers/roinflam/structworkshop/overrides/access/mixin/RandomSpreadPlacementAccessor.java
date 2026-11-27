package pers.roinflam.structworkshop.overrides.access.mixin;

import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RandomSpreadStructurePlacement.class)
public interface RandomSpreadPlacementAccessor {
    @Accessor("spacing")
    int structworkshop$getSpacing();

    @Mutable
    @Accessor("spacing")
    void structworkshop$setSpacing(int spacing);

    @Accessor("separation")
    int structworkshop$getSeparation();

    @Mutable
    @Accessor("separation")
    void structworkshop$setSeparation(int separation);

    @Mutable
    @Accessor("spreadType")
    void structworkshop$setSpreadType(RandomSpreadType spreadType);
}
