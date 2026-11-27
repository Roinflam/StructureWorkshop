package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 烘焙读方块的来源：模板，或者保存框在主线程拷下来的客户端世界快照。
 * 坐标都是局部坐标 [0, size)；返回 null 表示这一格什么都不画（空位、空气、structure_void、拼图方块）。
 * 实现必须能在后台线程只读访问，不碰活的世界。
 */
public interface BlockSource {
    int sizeX();

    int sizeY();

    int sizeZ();

    @Nullable
    BlockState stateAt(int x, int y, int z);

    /** 这一格方块实体的 NBT（只有模板有；客户端世界快照没有 NBT，一律 null）。 */
    @Nullable
    default CompoundTag blockEntityAt(int x, int y, int z) {
        return null;
    }

    /** 认不出的方块有几种（画成品红占位）。 */
    default int missingKinds() {
        return 0;
    }

    /** 有没有没加载的区块（按空气算了，界面要提示）。 */
    default boolean partiallyUnloaded() {
        return false;
    }

    /** 非空方块数的上界，烘焙前用来挑降级档；不知道就返回体积。 */
    default long nonEmptyEstimate() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    /** 实体数（只是给界面显示的计数）。 */
    default int entityCount() {
        return 0;
    }

    default long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }
}
