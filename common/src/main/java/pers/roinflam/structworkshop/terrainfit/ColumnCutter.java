package pers.roinflam.structworkshop.terrainfit;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 削高的逐列部分（DESIGN 19.5「削高」）：扫出一列的地面、判断能不能削、照给定高度削。
 * 削到哪由 CutField 按一片区域定，这里只管这一列自己；只读邻格有没有流体。
 */
public final class ColumnCutter {
    public static final int NONE = Integer.MIN_VALUE;

    private ColumnCutter() {
    }

    /**
     * ground 是最高的天然地面（没扫到是 NONE，碰到流体时是流体那一格）；run 是贴着地面往上连续那一段非空气的顶，
     * 中间隔着空气的树冠不算；blocked 表示那一段里有清不掉的东西（树干、贴地的树叶、方块实体、别的结构的方块）。
     */
    public record Scan(int ground, int run, boolean blocked, boolean snow, boolean fluid) {
        public boolean found() {
            return ground != NONE;
        }
    }

    public static Scan scan(ColumnAccess col, int from, int to) {
        int run = NONE;
        boolean blocked = false, snow = false;
        for (int y = from; y >= to; y--) {
            BlockState s = col.get(y);
            if (!s.getFluidState().isEmpty()) {
                return new Scan(y, NONE, true, false, true);
            }
            if (s.isAir()) {
                run = NONE;
                blocked = false;
                snow = false;
                continue;
            }
            if (natural(col, y, s)) {
                return new Scan(y, run, blocked, snow, false);
            }
            if (run == NONE) {
                run = y;
            }
            if (s.is(Blocks.SNOW)) {
                snow = true;
            }
            if (!clearable(s)) {
                blocked = true;
            }
        }
        return new Scan(NONE, NONE, false, false, false);
    }

    /** 这一列能不能一直削到 low：最多削 depth 格，要去掉的和新地面都是天然地面，削开的口子不挨流体。 */
    public static boolean cuttable(ColumnAccess col, Scan s, int low, int depth) {
        int g = s.ground();
        if (!s.found() || s.fluid() || s.blocked() || low >= g || g - low > depth) {
            return false;
        }
        for (int y = low; y <= g; y++) {
            if (!natural(col, y, col.get(y))) {
                return false;
            }
        }
        for (int y = low + 1; y <= g; y++) {
            if (col.fluidBeside(y)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 能削的列，包括已经不高于 low 的。CutField 拿它分类：一列削完以后再看还是同一类，
     * 邻区块先削还是后削，读到的结果一样。
     */
    public static boolean eligible(ColumnAccess col, Scan s, int low, int depth) {
        if (!s.found() || s.fluid() || s.blocked()) {
            return false;
        }
        return low >= s.ground() || cuttable(col, s, low, depth);
    }

    /** 单独削一列到目标（测试和排查用）：放弃返回 -1，本来就不高返回 0，否则返回改了几格。 */
    public static int cut(ColumnAccess col, CutTarget t, int depth) {
        int low = t.floorY();
        Scan s = scan(col, Math.max(low, t.base()) + depth + FitParams.CUT_CLEAR, low);
        if (!s.found() || s.ground() <= low) {
            return 0;
        }
        if (!cuttable(col, s, low, depth)) {
            return -1;
        }
        return apply(col, s, low);
    }

    /** 削到 newTop，原来的表层整体往下挪；调用前要先确认 cuttable(col, s, ≤ newTop, …)。 */
    public static int apply(ColumnAccess col, Scan s, int newTop) {
        int ground = s.ground();
        if (newTop >= ground) {
            return 0;
        }
        // 先全读出来再写，削得浅时源和目标会重叠
        BlockState[] layers = new BlockState[FitParams.CUT_PROFILE];
        int prof = 0;
        while (prof < FitParams.CUT_PROFILE) {
            BlockState b = col.get(ground - prof);
            if (!natural(col, ground - prof, b)) {
                break;
            }
            layers[prof++] = b;
        }
        int support = 0;
        while (support <= FitParams.CUT_PROFILE && natural(col, newTop - support, col.get(newTop - support))) {
            support++;
        }
        // 最底下留一格原来的实心地面垫着，不把沙子写到悬空处
        int write = Math.min(prof, support - 1);

        int[] n = {0};
        if (s.run() != NONE) {
            for (int y = ground + 1; y <= s.run(); y++) {
                put(col, y, Blocks.AIR.defaultBlockState(), n);
            }
        }
        for (int y = newTop + 1; y <= ground; y++) {
            put(col, y, Blocks.AIR.defaultBlockState(), n);
        }
        for (int k = 0; k < write; k++) {
            put(col, newTop - k, layers[k], n);
        }
        BlockState tb = col.get(newTop);
        boolean snowy = (s.snow() || col.shouldSnow(newTop + 1)) && !tb.is(BlockTags.ICE);
        if (snowy) {
            put(col, newTop + 1, Blocks.SNOW.defaultBlockState(), n);
        }
        if (tb.hasProperty(BlockStateProperties.SNOWY) && tb.getValue(BlockStateProperties.SNOWY) != snowy) {
            put(col, newTop, tb.setValue(BlockStateProperties.SNOWY, snowy), n);
        }
        return n[0];
    }

    /** 能削的天然地面：完整方块、不带方块实体；土径、耕地是村子的，不算。 */
    public static boolean natural(ColumnAccess col, int y, BlockState s) {
        if (s.hasBlockEntity() || !col.fullBlock(y, s)) {
            return false;
        }
        return ColumnFiller.ground(col, y, s) || Platform.get().isOre(s);
    }

    /** 地面上能跟着清掉的：草、花、树苗、雪层、仙人掌、甘蔗、竹子这类。树干、树叶、方块实体都不算。 */
    public static boolean clearable(BlockState s) {
        if (s.hasBlockEntity() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) {
            return false;
        }
        return s.canBeReplaced() || s.is(BlockTags.REPLACEABLE_BY_TREES) || s.is(BlockTags.FLOWERS)
                || s.is(BlockTags.SAPLINGS) || s.is(Blocks.SNOW) || s.is(Blocks.DEAD_BUSH)
                || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM);
    }

    private static void put(ColumnAccess col, int y, BlockState state, int[] n) {
        if (col.get(y) != state) {
            col.set(y, state);
            n[0]++;
        }
    }
}
