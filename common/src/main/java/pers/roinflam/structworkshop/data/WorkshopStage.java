package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.GenerationStep;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * 生成时机。两个承载结构各对应一档：normal 和原版地表结构同一步，late 等本区块的植被长完再放。
 * 序列化名是小写，同时也是承载结构在 data/structworkshop/worldgen/structure/ 下的文件名。
 */
public enum WorkshopStage implements StringRepresentable {
    NORMAL(GenerationStep.Decoration.SURFACE_STRUCTURES),
    LATE(GenerationStep.Decoration.TOP_LAYER_MODIFICATION);

    public static final Codec<WorkshopStage> CODEC = StringRepresentable.fromEnum(WorkshopStage::values);

    private final GenerationStep.Decoration step;

    WorkshopStage(GenerationStep.Decoration step) {
        this.step = step;
    }

    /** 这一档承载结构所在的生成步骤。 */
    public GenerationStep.Decoration step() {
        return step;
    }

    /** 承载结构的注册名：structworkshop:normal / structworkshop:late。 */
    public ResourceLocation structureId() {
        return SwIds.id(getSerializedName());
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
