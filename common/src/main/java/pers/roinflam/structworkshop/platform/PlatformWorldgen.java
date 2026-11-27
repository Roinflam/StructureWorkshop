package pers.roinflam.structworkshop.platform;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** 加载器给世界生成打的补丁。地形贴合地物怎么挂到最后、部件找平怎么接进 Beardifier，各平台在自己模块里做。 */
public interface PlatformWorldgen {
    static PlatformWorldgen get() {
        return Services.WorldgenHolder.INSTANCE;
    }

    /** 游戏实际在用的设置（Forge 系是结构修改器改过之后的那份）。 */
    Structure.StructureSettings structureSettings(Structure structure);

    /** 换掉实际在用的设置。原值调用方自己在第一次写之前记下，有的平台写过就取不回了。 */
    void setStructureSettings(Structure structure, Structure.StructureSettings settings);

    /** 开服自检：上面两个方法能不能用。不能用时把缺的 accessor 名字加进 missing。 */
    boolean structureSettingsWritable(List<String> missing);

    /** 包含全部群系、以后新加的也算的集合；承载结构的群系为空时由 common 换上它。 */
    HolderSet<Biome> allBiomes(RegistryAccess access);

    /**
     * 新生成时建自己的部件。common 里不许直接 new 部件类：Forge 系要拿到带加载器找平接口的那个类，
     * 否则自存结构脚下的找平悄悄退回原版默认。data 是部件数据对象，由实现认。
     */
    StructurePiece newPiece(Object data, BoundingBox box);

    /** 读档时建自己的部件，给部件类型注册用；同样必须出带加载器接口的那个类。 */
    StructurePiece readPiece(StructurePieceSerializationContext context, CompoundTag tag);

    /** 任意部件（含别的模组的）声明的找平方式；没有声明返回 null。 */
    @Nullable
    BeardHint beardHint(StructurePiece piece);
}
