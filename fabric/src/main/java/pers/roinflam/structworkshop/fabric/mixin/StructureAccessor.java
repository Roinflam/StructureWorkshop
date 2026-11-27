package pers.roinflam.structworkshop.fabric.mixin;

import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Fabric 没有 Forge 的 ModifiableStructureInfo，改游戏内结构的设置只能直接换这个字段。
 * 换掉之后原值就取不回了，第一次写之前要自己记下基线。
 */
@Mixin(Structure.class)
public interface StructureAccessor {
    @Accessor("settings")
    Structure.StructureSettings structworkshop$getSettings();

    @Mutable
    @Accessor("settings")
    void structworkshop$setSettings(Structure.StructureSettings settings);
}
