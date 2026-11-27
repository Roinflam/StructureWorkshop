package pers.roinflam.structworkshop.terrainfit;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import pers.roinflam.structworkshop.platform.Platform;

/** 照目标往下补一列。只读写这一列自己，不看邻列，所以邻区块在不在生成都一样。 */
public final class ColumnFiller {
    private ColumnFiller() {
    }

    /** 返回写了几格；这一列放弃时返回 -1。 */
    public static int fill(ColumnAccess col, ColumnTarget t, int waterMax) {
        int top = t.top();
        int minBuild = col.minBuildHeight() + 1;
        BlockState at = col.get(top);
        if (!passable(at) && (!t.fill() || t.skirt())) {
            return -1;
        }
        if (t.fill() && passable(at)) {
            // 原版融合常在悬空 piece 外面留一层薄壳，补到壳底，别在中间留缝；不越过 ceil，门廊、房檐下面不填
            int lim = Math.min(top + FitParams.POCKET, t.ceil() + 1);
            for (int y = top + 1; y <= lim; y++) {
                if (!passable(col.get(y))) {
                    top = Math.min(y - 1, t.ceil());
                    break;
                }
            }
            at = col.get(top);
        }
        boolean pocket = false;
        if (!passable(at)) {
            // 顶上已经是实心：往下几格里有空腔（融合留下的薄壳、贴地的洞口）就填实
            int k = 0;
            while (k < FitParams.POCKET) {
                k++;
                at = col.get(top - k);
                if (passable(at)) {
                    break;
                }
            }
            if (!passable(at) || !at.getFluidState().isEmpty()) {
                return -1;
            }
            top -= k;
            pocket = true;
        }

        int y = top;
        int water = 0;
        boolean snow = false;
        BlockState s = at;
        while (true) {
            FluidState fs = s.getFluidState();
            if (fs.is(FluidTags.LAVA)) {
                return -1;
            }
            if (!fs.isEmpty() || s.is(Blocks.ICE)) {
                water++;
            }
            if (s.is(Blocks.SNOW)) {
                snow = true;
            }
            y--;
            if (y < t.floor() || y <= minBuild || water > waterMax) {
                return -1;
            }
            s = col.get(y);
            if (!passable(s)) {
                break;
            }
        }
        int yg = y;
        if (top - yg < t.least()) {
            return -1;
        }
        BlockState s0 = s;
        boolean natural = ground(col, yg, s0);
        // 底下是别的结构的地板、栅栏、箱子：不在上面堆土
        if (!natural && (s0.hasBlockEntity() || !col.fullBlock(yg, s0))) {
            return -1;
        }
        BlockState deep = col.get(yg - 3);
        if (!ground(col, yg - 3, deep) || grassy(deep)) {
            deep = null;
        }
        // 扫描只问能不能穿过，火把、铁轨、头颅这类别的结构的小物件也穿得过去；盖之前核一遍，有一格不是天然的就整列不补
        for (int yy = yg + 1; yy <= top; yy++) {
            if (!buriable(col.get(yy))) {
                return -1;
            }
        }
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        boolean soil = grassy(s0) || s0.is(Blocks.FARMLAND) || s0.is(Blocks.DIRT_PATH);
        int[] n = {0};
        if (pocket) {
            BlockState body = soil || !natural ? dirt : s0;
            if (soil) {
                put(col, yg, body, n);
            }
            for (int yy = yg + 1; yy <= top; yy++) {
                put(col, yy, top - yy > 3 && deep != null ? deep : body, n);
            }
            return n[0];
        }

        BlockState above = col.get(top + 1);
        boolean wetTop = above.getFluidState().is(FluidTags.WATER) || above.is(Blocks.ICE);
        BlockState surf = s0;
        BlockState body;
        if (!natural) {
            body = deep != null ? deep : dirt;
            surf = body.is(Blocks.DIRT) && !wetTop ? Blocks.GRASS_BLOCK.defaultBlockState() : body;
        } else if (grassy(s0)) {
            body = dirt;
            if (wetTop) {
                surf = body;
            } else if (s0.hasProperty(BlockStateProperties.SNOWY)) {
                surf = s0.setValue(BlockStateProperties.SNOWY, false);
            }
        } else if (s0.is(Blocks.FARMLAND) || s0.is(Blocks.DIRT_PATH)) {
            body = dirt;
            surf = wetTop ? body : s0;
        } else {
            body = s0;
            if (water > 0 && !wetTop && s0.is(Blocks.DIRT)) {
                surf = Blocks.GRASS_BLOCK.defaultBlockState();
            }
        }
        if (soil) {
            put(col, yg, body, n);
        }
        for (int yy = yg + 1; yy <= top; yy++) {
            put(col, yy, yy == top ? surf : (top - yy > 3 && deep != null ? deep : body), n);
        }
        // 新地面上原来的草、花、雪层跟着清掉，免得半截埋在土里；水下的海草换回水，不留空气格
        int clearTo = Math.min(top + 2, t.cap());
        for (int yy = top + 1; yy <= clearTo; yy++) {
            BlockState up = col.get(yy);
            if (up.isAir() || up.getBlock() instanceof LiquidBlock) {
                break;
            }
            if (up.is(Blocks.SNOW)) {
                snow = true;
            }
            if (buriable(up) && (up.canBeReplaced() || !up.blocksMotion() && !up.is(BlockTags.LEAVES))) {
                put(col, yy, up.getFluidState().createLegacyBlock(), n);
            } else {
                break;
            }
        }
        // 积雪在我们之前就跑完了，补出来的地面要自己盖雪
        if (!wetTop && top + 1 <= t.cap() && col.get(top + 1).isAir() && (snow || col.shouldSnow(top + 1))) {
            put(col, top + 1, Blocks.SNOW.defaultBlockState(), n);
            BlockState tb = col.get(top);
            if (tb.hasProperty(BlockStateProperties.SNOWY)) {
                put(col, top, tb.setValue(BlockStateProperties.SNOWY, true), n);
            }
        }
        return n[0];
    }

    private static void put(ColumnAccess col, int y, BlockState state, int[] n) {
        if (col.get(y) != state) {
            col.set(y, state);
            n[0]++;
        }
    }

    /** 往下扫时能穿过去的：原木和树叶也算，坡补到树下时把树干下半截埋住，看着像树长在坡上。 */
    public static boolean passable(BlockState s) {
        if (s.isAir() || s.canBeReplaced()) {
            return true;
        }
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(Blocks.ICE) || s.is(Blocks.SNOW)) {
            return true;
        }
        if (s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS)) {
            return true;
        }
        return !s.blocksMotion();
    }

    /** 能盖成土、能清掉的：不带方块实体的天然方块和植物。蜂巢带蜜蜂，不在内，扫到它整列放弃。 */
    public static boolean buriable(BlockState s) {
        if (s.hasBlockEntity()) {
            return false;
        }
        if (s.isAir() || s.canBeReplaced() || Platform.get().isPlantable(s)) {
            return true;
        }
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(Blocks.ICE) || s.is(Blocks.SNOW)
                || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS)) {
            return true;
        }
        // 上面没认成可种植物的天然植物
        return s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.REPLACEABLE_BY_TREES)
                || s.is(BlockTags.CORALS) || s.is(BlockTags.WALL_CORALS) || s.is(BlockTags.CAVE_VINES)
                || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT) || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.COCOA)
                || s.is(Blocks.BIG_DRIPLEAF) || s.is(Blocks.BIG_DRIPLEAF_STEM) || s.is(Blocks.SPORE_BLOSSOM)
                || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.WEEPING_VINES) || s.is(Blocks.WEEPING_VINES_PLANT)
                || s.is(Blocks.TWISTING_VINES) || s.is(Blocks.TWISTING_VINES_PLANT);
    }

    public static boolean grassy(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM);
    }

    public static boolean ground(ColumnAccess col, int y, BlockState s) {
        if (s.hasBlockEntity() || !col.fullBlock(y, s)) {
            return s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND);
        }
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)
                || s.is(BlockTags.LUSH_GROUND_REPLACEABLE) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.SANDSTONE)
                || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.MUD) || s.is(Blocks.COARSE_DIRT);
    }
}
