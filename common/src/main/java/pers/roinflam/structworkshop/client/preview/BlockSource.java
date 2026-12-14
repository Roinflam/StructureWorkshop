package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

// 坐标都是局部坐标 [0, size)；返回 null 表示这一格什么都不画（空位、空气、structure_void、拼图方块）。
// 实现必须能在后台线程只读访问，不碰活的世界
public interface BlockSource {
    int sizeX();

    int sizeY();

    int sizeZ();

    @Nullable
    BlockState stateAt(int x, int y, int z);

    // 只有模板有；客户端世界快照没有 NBT，一律 null
    @Nullable
    default CompoundTag blockEntityAt(int x, int y, int z) {
        return null;
    }

    default int missingKinds() {
        return 0;
    }

    default boolean partiallyUnloaded() {
        return false;
    }

    // 烘焙前用来挑降级档；不知道就返回体积
    default long nonEmptyEstimate() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    default int entityCount() {
        return 0;
    }

    default long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }
}
