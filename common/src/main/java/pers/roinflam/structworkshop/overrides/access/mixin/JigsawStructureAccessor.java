package pers.roinflam.structworkshop.overrides.access.mixin;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasBinding;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 只读：整座顶替查邻居时按这几项估拼图结构最远铺到哪（worldgen/JigsawReach）；池别名给内容页顺着别名找池
@Mixin(JigsawStructure.class)
public interface JigsawStructureAccessor {
    @Accessor("startPool")
    Holder<StructureTemplatePool> structworkshop$startPool();

    @Accessor("startJigsawName")
    Optional<ResourceLocation> structworkshop$startJigsawName();

    @Accessor("maxDepth")
    int structworkshop$maxDepth();

    @Accessor("maxDistanceFromCenter")
    int structworkshop$maxDistanceFromCenter();

    @Accessor("poolAliases")
    List<PoolAliasBinding> structworkshop$poolAliases();
}
