package pers.roinflam.structworkshop.platform.neoforge.mixin;

import net.neoforged.neoforge.common.world.ModifiableStructureInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Forge 自己的字段不参与混淆，remap = false，写明文名
@Mixin(value = ModifiableStructureInfo.class, remap = false)
public interface ModifiableStructureInfoAccessor {
    @Accessor("modifiedStructureInfo")
    void structworkshop$setModifiedStructureInfo(ModifiableStructureInfo.StructureInfo info);
}
