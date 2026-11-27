package pers.roinflam.structworkshop.platform.neoforge;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.common.world.ModifiableStructureInfo;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;
import net.neoforged.neoforge.registries.holdersets.AnyHolderSet;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.overrides.access.AccessException;
import pers.roinflam.structworkshop.platform.BeardHint;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.platform.neoforge.mixin.ModifiableStructureInfoAccessor;

public final class NeoForgePlatformWorldgen implements PlatformWorldgen {
    @Override
    public Structure.StructureSettings structureSettings(Structure structure) {
        return structure.getModifiedStructureSettings();
    }

    // Forge 把 Structure.settings 的读取改道到了 modifiedStructureInfo，写原版那个字段没用
    @Override
    public void setStructureSettings(Structure structure, Structure.StructureSettings settings) {
        write(structure.modifiableStructureInfo(), settings);
    }

    // 缺失项的写法和 MixinAccess 自检的其余各项一致：先查接口挂上、方法生成了没有，再对临时对象试写读回
    @Override
    public boolean structureSettingsWritable(List<String> missing) {
        String item = ModifiableStructureInfo.class.getSimpleName() + " ("
                + ModifiableStructureInfoAccessor.class.getSimpleName() + ")";
        try {
            if (!ModifiableStructureInfoAccessor.class.isAssignableFrom(ModifiableStructureInfo.class)) {
                missing.add(item + ": mixin not applied");
                return false;
            }
            for (Method m : ModifiableStructureInfoAccessor.class.getDeclaredMethods()) {
                ModifiableStructureInfo.class.getDeclaredMethod(m.getName(), m.getParameterTypes());
            }
        } catch (Throwable t) {
            missing.add(item + ": " + t);
            return false;
        }
        try {
            Structure.StructureSettings a = new Structure.StructureSettings(HolderSet.direct(), Map.of(),
                    GenerationStep.Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE);
            Structure.StructureSettings b = new Structure.StructureSettings(HolderSet.direct(), Map.of(),
                    GenerationStep.Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE);
            ModifiableStructureInfo info = new ModifiableStructureInfo(new ModifiableStructureInfo.StructureInfo(a));
            write(info, b);
            if (info.get().structureSettings() == b) {
                return true;
            }
            missing.add("structure biomes: read back mismatch");
        } catch (Throwable e) {
            missing.add("structure biomes: " + e);
        }
        return false;
    }

    private static void write(ModifiableStructureInfo info, Structure.StructureSettings settings) {
        try {
            ((ModifiableStructureInfoAccessor) (Object) info).structworkshop$setModifiedStructureInfo(
                    new ModifiableStructureInfo.StructureInfo(settings));
        } catch (ClassCastException | LinkageError e) {
            throw new AccessException("modifiedStructureInfo", e);
        }
    }

    @Override
    public HolderSet<Biome> allBiomes(RegistryAccess access) {
        return new AnyHolderSet<>(access.registryOrThrow(Registries.BIOME).asLookup());
    }

    @Override
    public StructurePiece newPiece(Object data, BoundingBox box) {
        return new NeoForgeWorkshopPiece((PieceData) data, box);
    }

    @Override
    public StructurePiece readPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        return new NeoForgeWorkshopPiece(context, tag);
    }

    @Override
    @Nullable
    public BeardHint beardHint(StructurePiece piece) {
        if (piece instanceof BeardHint h) {
            return h;
        }
        if (piece instanceof PieceBeardifierModifier m) {
            return new BeardHint() {
                @Override
                public BoundingBox getBeardifierBox() {
                    return m.getBeardifierBox();
                }

                @Override
                public TerrainAdjustment getTerrainAdjustment() {
                    return m.getTerrainAdjustment();
                }

                @Override
                public int getGroundLevelDelta() {
                    return m.getGroundLevelDelta();
                }
            };
        }
        return null;
    }
}
