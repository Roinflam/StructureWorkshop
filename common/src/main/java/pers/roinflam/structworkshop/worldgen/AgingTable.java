package pers.roinflam.structworkshop.worldgen;

import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 老化（设计 5.6 第 4 步，P1）：石砖 → 苔石砖 / 裂纹石砖各半，圆石 → 苔石，
 * 石砖、圆石的台阶 / 楼梯 / 墙 → 苔藓同类。用 withPropertiesOf 保留朝向、半砖位置、含水这些属性。
 */
public final class AgingTable {
    private static final Map<Block, Block[]> TABLE = new IdentityHashMap<>();

    static {
        TABLE.put(Blocks.STONE_BRICKS, new Block[]{Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS});
        TABLE.put(Blocks.COBBLESTONE, new Block[]{Blocks.MOSSY_COBBLESTONE});
        TABLE.put(Blocks.STONE_BRICK_SLAB, new Block[]{Blocks.MOSSY_STONE_BRICK_SLAB});
        TABLE.put(Blocks.STONE_BRICK_STAIRS, new Block[]{Blocks.MOSSY_STONE_BRICK_STAIRS});
        TABLE.put(Blocks.STONE_BRICK_WALL, new Block[]{Blocks.MOSSY_STONE_BRICK_WALL});
        TABLE.put(Blocks.COBBLESTONE_SLAB, new Block[]{Blocks.MOSSY_COBBLESTONE_SLAB});
        TABLE.put(Blocks.COBBLESTONE_STAIRS, new Block[]{Blocks.MOSSY_COBBLESTONE_STAIRS});
        TABLE.put(Blocks.COBBLESTONE_WALL, new Block[]{Blocks.MOSSY_COBBLESTONE_WALL});
    }

    private AgingTable() {
    }

    public static boolean ages(BlockState s) {
        return TABLE.containsKey(s.getBlock());
    }

    /** 老化后的方块；kind 是另一路随机数，决定石砖变苔石砖还是裂纹石砖。不在表里返回 null。 */
    @Nullable
    public static BlockState age(BlockState s, long kind) {
        Block[] to = TABLE.get(s.getBlock());
        if (to == null) {
            return null;
        }
        Block b = to[Mix.below(kind, to.length)];
        return b.withPropertiesOf(s);
    }
}
