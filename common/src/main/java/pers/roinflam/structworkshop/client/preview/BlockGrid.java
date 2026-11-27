package pers.roinflam.structworkshop.client.preview;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ShortOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 烘焙用的方块网格：从 {@link BlockSource} 拷一份成自己的紧凑存储，后台线程随便读。
 * 体积 ≤ 4M 用 short[] 稠密数组，更大用 Long2ShortOpenHashMap 只存非空格（设计 10.6）。
 * 范围外一律空气，这样外表面全都会画出来。顺手记下所有非空格的线性索引（烘焙按它遍历，不用扫一遍空的），
 * 并数出 {@link PreviewStats}。不碰任何客户端类。
 */
public final class BlockGrid {
    public static final long DENSE_MAX_VOLUME = 4L << 20;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final int sx, sy, sz;
    private final List<BlockState> palette;
    @Nullable
    private final short[] dense;
    @Nullable
    private final Long2ShortOpenHashMap sparse;
    private final int[] filled;
    private final PreviewStats stats;

    /** 构建过程中被取消。 */
    public static final class Cancelled extends RuntimeException {
        public Cancelled() {
            super(null, null, false, false);
        }
    }

    private BlockGrid(int sx, int sy, int sz, List<BlockState> palette, @Nullable short[] dense,
                      @Nullable Long2ShortOpenHashMap sparse, int[] filled, PreviewStats stats) {
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.palette = palette;
        this.dense = dense;
        this.sparse = sparse;
        this.filled = filled;
        this.stats = stats;
    }

    /**
     * 拷一份网格。每 4096 格查一次 cancelled、报一次进度（0..1）。
     *
     * @param maxFilled 非空格超过这么多就不再往下拷，返回 null（交给调用方降级）；≤ 0 表示不限
     */
    @Nullable
    public static BlockGrid build(BlockSource src, long maxFilled, BooleanSupplier cancelled,
                                  @Nullable Consumer<Float> progress) {
        int sx = src.sizeX(), sy = src.sizeY(), sz = src.sizeZ();
        long volume = (long) sx * sy * sz;
        boolean useDense = volume <= DENSE_MAX_VOLUME;
        short[] dense = useDense ? new short[(int) volume] : null;
        Long2ShortOpenHashMap sparse = useDense ? null : new Long2ShortOpenHashMap();
        List<BlockState> palette = new ArrayList<>();
        palette.add(AIR);
        Reference2IntOpenHashMap<BlockState> ids = new Reference2IntOpenHashMap<>();
        ids.defaultReturnValue(-1);
        IntArrayList filled = new IntArrayList();

        Reference2BooleanOpenHashMap<Block> containerCache = new Reference2BooleanOpenHashMap<>();
        long blocks = 0;
        int blockEntities = 0, containers = 0, commandBlocks = 0;
        int[] solidPerLayer = new int[sy];

        TemplateBlockSource fast = src instanceof TemplateBlockSource t ? t : null;
        int linear = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, linear++) {
                    if ((linear & 4095) == 0) {
                        if (cancelled.getAsBoolean()) {
                            throw new Cancelled();
                        }
                        if (progress != null) {
                            progress.accept(linear / (float) volume);
                        }
                    }
                    BlockState s = fast != null ? fast.stateAtLinear(linear) : src.stateAt(x, y, z);
                    if (s == null || s.isAir()) {
                        continue;
                    }
                    if (maxFilled > 0 && filled.size() >= maxFilled) {
                        return null;
                    }
                    int id = ids.getInt(s);
                    if (id < 0) {
                        if (palette.size() >= Short.MAX_VALUE) {
                            // 调色板爆了（几万种方块状态）就别做完整模型了
                            return null;
                        }
                        id = palette.size();
                        palette.add(s);
                        ids.put(s, id);
                    }
                    if (dense != null) {
                        dense[linear] = (short) id;
                    } else {
                        sparse.put(linear, (short) id);
                    }
                    filled.add(linear);
                    blocks++;
                    if (s.hasBlockEntity()) {
                        blockEntities++;
                        if (isContainer(s, containerCache)) {
                            containers++;
                        }
                    }
                    if (s.getBlock() instanceof CommandBlock) {
                        commandBlocks++;
                    }
                    if (isSolid(s)) {
                        solidPerLayer[y]++;
                    }
                }
            }
        }
        int sink = suggestedSink(solidPerLayer, sx * sz);
        PreviewStats stats = new PreviewStats(blocks, blockEntities, containers, commandBlocks, sink,
                src.entityCount(), src.missingKinds(), src.partiallyUnloaded());
        return new BlockGrid(sx, sy, sz, List.copyOf(palette), dense, sparse, filled.toIntArray(), stats);
    }

    /** 只数不拷（结构太大、走简化或外框时，界面照样要计数）。 */
    public static PreviewStats countOnly(BlockSource src, BooleanSupplier cancelled) {
        int sx = src.sizeX(), sy = src.sizeY(), sz = src.sizeZ();
        Reference2BooleanOpenHashMap<Block> containerCache = new Reference2BooleanOpenHashMap<>();
        long blocks = 0;
        int blockEntities = 0, containers = 0, commandBlocks = 0;
        int[] solidPerLayer = new int[sy];
        int linear = 0;
        TemplateBlockSource fast = src instanceof TemplateBlockSource t ? t : null;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, linear++) {
                    if ((linear & 4095) == 0 && cancelled.getAsBoolean()) {
                        throw new Cancelled();
                    }
                    BlockState s = fast != null ? fast.stateAtLinear(linear) : src.stateAt(x, y, z);
                    if (s == null || s.isAir()) {
                        continue;
                    }
                    blocks++;
                    if (s.hasBlockEntity()) {
                        blockEntities++;
                        if (isContainer(s, containerCache)) {
                            containers++;
                        }
                    }
                    if (s.getBlock() instanceof CommandBlock) {
                        commandBlocks++;
                    }
                    if (isSolid(s)) {
                        solidPerLayer[y]++;
                    }
                }
            }
        }
        return new PreviewStats(blocks, blockEntities, containers, commandBlocks,
                suggestedSink(solidPerLayer, sx * sz), src.entityCount(), src.missingKinds(),
                src.partiallyUnloaded());
    }

    /** 从最底层往上数，连续「这一层 ≥ 80% 是实心方块」的层数（和服务端抓取时的规则一致，设计 6.2 第 6 步）。 */
    static int suggestedSink(int[] solidPerLayer, int area) {
        int n = 0;
        for (int c : solidPerLayer) {
            if (c * 5L >= area * 4L) {
                n++;
            } else {
                break;
            }
        }
        return n;
    }

    private static boolean isSolid(BlockState s) {
        try {
            return s.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** 方块实体是不是带物品栏。按方块缓存，每种方块只建一次方块实体来看。 */
    private static boolean isContainer(BlockState s, Reference2BooleanOpenHashMap<Block> cache) {
        Block b = s.getBlock();
        if (cache.containsKey(b)) {
            return cache.getBoolean(b);
        }
        boolean c = false;
        if (b instanceof EntityBlock eb) {
            try {
                BlockEntity be = eb.newBlockEntity(BlockPos.ZERO, s);
                c = be instanceof Container;
            } catch (RuntimeException e) {
                c = false;
            }
        }
        cache.put(b, c);
        return c;
    }

    public int sizeX() {
        return sx;
    }

    public int sizeY() {
        return sy;
    }

    public int sizeZ() {
        return sz;
    }

    public PreviewStats stats() {
        return stats;
    }

    /** 非空格的线性索引，按 (y, z, x) 升序。 */
    public int[] filled() {
        return filled;
    }

    public boolean isDense() {
        return dense != null;
    }

    public boolean inside(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz;
    }

    public BlockState get(int x, int y, int z) {
        if (!inside(x, y, z)) {
            return AIR;
        }
        int lin = (y * sz + z) * sx + x;
        int id = dense != null ? dense[lin] : sparse.get(lin);
        return palette.get(id);
    }

    public BlockState getLinear(int lin) {
        int id = dense != null ? dense[lin] : sparse.get(lin);
        return palette.get(id);
    }

    public int xOf(int lin) {
        return lin % sx;
    }

    public int zOf(int lin) {
        return (lin / sx) % sz;
    }

    public int yOf(int lin) {
        return lin / (sx * sz);
    }
}
