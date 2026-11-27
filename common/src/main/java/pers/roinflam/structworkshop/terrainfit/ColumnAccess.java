package pers.roinflam.structworkshop.terrainfit;

import net.minecraft.world.level.block.state.BlockState;

/** 一列方块的读写。正式运行时是世界生成区域，测试时是内存里的数组。 */
public interface ColumnAccess {
    BlockState get(int y);

    void set(int y, BlockState state);

    boolean fullBlock(int y, BlockState state);

    boolean shouldSnow(int y);

    int minBuildHeight();

    /** 这一格东南西北四个邻格里有没有流体；读不到的邻格当作有。只给削高用，削开的口子不能让水流进来。 */
    boolean fluidBeside(int y);
}
