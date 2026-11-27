package pers.roinflam.structworkshop.overrides.access.mixin;

import it.unimi.dsi.fastutil.longs.Long2BooleanMap;
import java.util.Map;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(StructureCheck.class)
public interface StructureCheckAccessor {
    @Accessor("featureChecks")
    Map<Structure, Long2BooleanMap> structworkshop$getFeatureChecks();
}
