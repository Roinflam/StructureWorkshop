package pers.roinflam.structworkshop.library;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 抓取后的空气处理和嵌入层数（设计 6.2 第 4、6 步）。只处理调色板下标数组，不碰世界，可以在 IO 线程上跑。
 * 下标 0 是空位（structure_void），数组按 (y*sz + z)*sx + x 排。
 */
public final class SmartAir {
    /** 一层里实心方块占到这个比例才算「埋在地里」的一层。 */
    public static final double GROUND_RATIO = 0.8;
    /** 其中天然地形方块至少占整层的这个比例。 */
    public static final double TERRAIN_RATIO = 0.5;

    private SmartAir() {
    }

    /**
     * SMART：每一列最高的非空气方块以下的空气保存，以上的不保存；整列没有方块的全部不保存。
     * 不用「从六个面往里灌」：开着的门洞、窗户会把屋里的空气也灌成外面，放到坡上屋里就会长土。
     * ALL：空气全留；NONE：空气全变空位。air[i] 表示调色板第 i 项是空气。
     */
    public static void apply(int[] idx, int sx, int sy, int sz, boolean[] air, CaptureAir mode) {
        if (mode == CaptureAir.ALL) {
            return;
        }
        int layer = sx * sz;
        if (mode == CaptureAir.NONE) {
            for (int i = 0; i < idx.length; i++) {
                if (air[idx[i]]) {
                    idx[i] = SwTemplate.VOID;
                }
            }
            return;
        }
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int col = z * sx + x;
                int top = -1;
                for (int y = sy - 1; y >= 0; y--) {
                    int v = idx[y * layer + col];
                    if (v != SwTemplate.VOID && !air[v]) {
                        top = y;
                        break;
                    }
                }
                for (int y = top + 1; y < sy; y++) {
                    int at = y * layer + col;
                    if (air[idx[at]]) {
                        idx[at] = SwTemplate.VOID;
                    }
                }
            }
        }
    }

    /**
     * 从最底层往上数，连续「这一层 ≥ 80% 是实心方块、且至少一半是天然地形方块」的层数。
     * 只看实心的话，刷铁塔的平滑石地板、砖砌地基、实心平台都会算成埋在地里，生成时整截埋进土里。
     * solid[i]、terrain[i] 表示调色板第 i 项算实心、算天然地形。
     */
    public static int groundLayer(int[] idx, int sx, int sy, int sz, boolean[] solid, boolean[] terrain) {
        int layer = sx * sz;
        int n = 0;
        for (int y = 0; y < sy; y++) {
            int s = 0;
            int g = 0;
            int base = y * layer;
            for (int i = 0; i < layer; i++) {
                int v = idx[base + i];
                if (solid[v]) {
                    s++;
                    if (terrain[v]) {
                        g++;
                    }
                }
            }
            if (!isGround(s, g, layer)) {
                break;
            }
            n++;
        }
        return n;
    }

    /** 同上，给已经成形的模板（导入、手放文件）用。 */
    public static int groundLayer(SwTemplate t) {
        int sx = t.sizeX(), sy = t.sizeY(), sz = t.sizeZ();
        boolean[] solid = new boolean[t.paletteSize()];
        boolean[] terrain = new boolean[solid.length];
        for (int i = 1; i < solid.length; i++) {
            solid[i] = !t.missing(i) && solid(t.state(i));
            terrain[i] = solid[i] && terrain(t.state(i));
        }
        int layer = sx * sz;
        int n = 0;
        for (int y = 0; y < sy; y++) {
            int s = 0;
            int g = 0;
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int v = t.indexAt(x, y, z);
                    if (solid[v]) {
                        s++;
                        if (terrain[v]) {
                            g++;
                        }
                    }
                }
            }
            if (!isGround(s, g, layer)) {
                break;
            }
            n++;
        }
        return n;
    }

    static boolean isGround(int solidCount, int terrainCount, int layer) {
        return solidCount >= Math.ceil(layer * GROUND_RATIO) && terrainCount >= Math.ceil(layer * TERRAIN_RATIO);
    }

    /** 天然地形：泥土、石头、沙砾、陶瓦、冰雪、矿石这些。模组方块只认挂了原版这几个标签的。 */
    public static boolean terrain(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER)
                || s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.NYLIUM)
                || s.is(BlockTags.SNOW) || s.is(BlockTags.ICE) || s.is(BlockTags.COAL_ORES)
                || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES) || s.is(BlockTags.GOLD_ORES)
                || s.is(BlockTags.REDSTONE_ORES) || s.is(BlockTags.LAPIS_ORES) || s.is(BlockTags.DIAMOND_ORES)
                || s.is(BlockTags.EMERALD_ORES) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.END_STONE)
                || s.is(Blocks.BEDROCK) || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK)
                || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.SOUL_SAND)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SNOW_BLOCK);
    }

    /** 「实心方块」的口径：非空气、按碰撞形状算实心（原版的 legacy solid）。 */
    public static boolean solid(BlockState s) {
        return !s.isAir() && s.isSolid();
    }
}
