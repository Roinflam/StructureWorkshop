package pers.roinflam.structworkshop.overrides.access.mixin;

import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(StructureTemplatePool.class)
public interface TemplatePoolAccessor {
    @Mutable
    @Accessor("rawTemplates")
    void structworkshop$setRawTemplates(List<Pair<StructurePoolElement, Integer>> raw);

    @Mutable
    @Accessor("templates")
    void structworkshop$setTemplates(ObjectArrayList<StructurePoolElement> templates);

    @Accessor("maxSize")
    void structworkshop$setMaxSize(int maxSize);
}
