package pers.roinflam.structworkshop.client.preview;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 简化档（LOD，设计 10.6 降级表）：按 k³ 体素格合并，一格里非空 ≥ 1/3 算实心，颜色取各方块地图色的平均，
 * 只生成实心格朝向非实心格（或模板外）的面，面明暗（上 1.0、下 0.5、南北 0.8、东西 0.6）直接乘进顶点色。
 * 输出交给 {@link QuadSink}，客户端那边写进 POSITION_COLOR 的缓冲；这里不碰任何客户端类，GameTest 能直接测。
 */
public final class LodBuilder {
    /** 一个四边形：四个顶点按逆时针（从外面看）给出，颜色 ARGB。 */
    public interface QuadSink {
        void quad(float[] xyz, int argb);
    }

    /** 体素格颜色找不到地图色时用的灰。 */
    static final int FALLBACK_RGB = 0x9A9A9A;

    private LodBuilder() {
    }

    /** 按非空方块数挑 k：≤ 3.2M 取 2、≤ 25M 取 4、再大取 8。 */
    public static int pickK(long nonEmpty) {
        if (nonEmpty <= 3_200_000L) {
            return 2;
        }
        if (nonEmpty <= 25_000_000L) {
            return 4;
        }
        return 8;
    }

    /**
     * 生成简化网格，返回四边形数。每 4096 格查一次取消、报进度。
     *
     * @param maxQuads 超过就停下返回 -1（调用方换更大的 k 重来）；≤ 0 不限
     */
    public static long build(BlockSource src, int k, QuadSink sink, long maxQuads, BooleanSupplier cancelled,
                             @Nullable Consumer<Float> progress) {
        int sx = src.sizeX(), sy = src.sizeY(), sz = src.sizeZ();
        int cx = ceilDiv(sx, k), cy = ceilDiv(sy, k), cz = ceilDiv(sz, k);
        int cells = cx * cy * cz;
        int[] count = new int[cells];
        int[] rSum = new int[cells];
        int[] gSum = new int[cells];
        int[] bSum = new int[cells];
        Reference2IntOpenHashMap<BlockState> colors = new Reference2IntOpenHashMap<>();
        colors.defaultReturnValue(-1);

        TemplateBlockSource fast = src instanceof TemplateBlockSource t ? t : null;
        long volume = (long) sx * sy * sz;
        int linear = 0;
        for (int y = 0; y < sy; y++) {
            int ccy = y / k;
            for (int z = 0; z < sz; z++) {
                int ccz = z / k;
                for (int x = 0; x < sx; x++, linear++) {
                    if ((linear & 4095) == 0) {
                        if (cancelled.getAsBoolean()) {
                            throw new BlockGrid.Cancelled();
                        }
                        if (progress != null) {
                            progress.accept(0.8f * linear / (float) volume);
                        }
                    }
                    BlockState s = fast != null ? fast.stateAtLinear(linear) : src.stateAt(x, y, z);
                    if (s == null || s.isAir()) {
                        continue;
                    }
                    int c = (ccy * cz + ccz) * cx + x / k;
                    int rgb = colors.getInt(s);
                    if (rgb < 0) {
                        rgb = mapColor(s);
                        colors.put(s, rgb);
                    }
                    count[c]++;
                    rSum[c] += (rgb >> 16) & 0xFF;
                    gSum[c] += (rgb >> 8) & 0xFF;
                    bSum[c] += rgb & 0xFF;
                }
            }
        }

        boolean[] solid = new boolean[cells];
        for (int y = 0; y < cy; y++) {
            int vy = Math.min(k, sy - y * k);
            for (int z = 0; z < cz; z++) {
                int vz = Math.min(k, sz - z * k);
                for (int x = 0; x < cx; x++) {
                    int vx = Math.min(k, sx - x * k);
                    int c = (y * cz + z) * cx + x;
                    solid[c] = count[c] > 0 && count[c] * 3 >= vx * vy * vz;
                }
            }
        }

        long quads = 0;
        float[] v = new float[12];
        for (int y = 0; y < cy; y++) {
            if (cancelled.getAsBoolean()) {
                throw new BlockGrid.Cancelled();
            }
            if (progress != null) {
                progress.accept(0.8f + 0.2f * y / Math.max(1, cy));
            }
            float y0 = y * k, y1 = Math.min(sy, (y + 1) * k);
            for (int z = 0; z < cz; z++) {
                float z0 = z * k, z1 = Math.min(sz, (z + 1) * k);
                for (int x = 0; x < cx; x++) {
                    int c = (y * cz + z) * cx + x;
                    if (!solid[c]) {
                        continue;
                    }
                    float x0 = x * k, x1 = Math.min(sx, (x + 1) * k);
                    int n = count[c];
                    int r = rSum[c] / n, g = gSum[c] / n, b = bSum[c] / n;
                    if (!solidAt(solid, cx, cy, cz, x, y + 1, z)) {
                        face(v, x0, y0, z0, x1, y1, z1, 0);
                        sink.quad(v, shade(r, g, b, 1.0f));
                        quads++;
                    }
                    if (!solidAt(solid, cx, cy, cz, x, y - 1, z)) {
                        face(v, x0, y0, z0, x1, y1, z1, 1);
                        sink.quad(v, shade(r, g, b, 0.5f));
                        quads++;
                    }
                    if (!solidAt(solid, cx, cy, cz, x, y, z - 1)) {
                        face(v, x0, y0, z0, x1, y1, z1, 2);
                        sink.quad(v, shade(r, g, b, 0.8f));
                        quads++;
                    }
                    if (!solidAt(solid, cx, cy, cz, x, y, z + 1)) {
                        face(v, x0, y0, z0, x1, y1, z1, 3);
                        sink.quad(v, shade(r, g, b, 0.8f));
                        quads++;
                    }
                    if (!solidAt(solid, cx, cy, cz, x - 1, y, z)) {
                        face(v, x0, y0, z0, x1, y1, z1, 4);
                        sink.quad(v, shade(r, g, b, 0.6f));
                        quads++;
                    }
                    if (!solidAt(solid, cx, cy, cz, x + 1, y, z)) {
                        face(v, x0, y0, z0, x1, y1, z1, 5);
                        sink.quad(v, shade(r, g, b, 0.6f));
                        quads++;
                    }
                    if (maxQuads > 0 && quads > maxQuads) {
                        return -1;
                    }
                }
            }
        }
        return quads;
    }

    private static boolean solidAt(boolean[] solid, int cx, int cy, int cz, int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= cx || y >= cy || z >= cz) {
            return false;
        }
        return solid[(y * cz + z) * cx + x];
    }

    /**
     * 盒子的一个面（从外面看逆时针）：0 上、1 下、2 北（−Z）、3 南（+Z）、4 西（−X）、5 东（+X）。
     * 包围盒、悬停高亮也用它。
     */
    public static void face(float[] v, float x0, float y0, float z0, float x1, float y1, float z1, int dir) {
        switch (dir) {
            case 0 -> set(v, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            case 1 -> set(v, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
            case 2 -> set(v, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
            case 3 -> set(v, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            case 4 -> set(v, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            default -> set(v, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        }
    }

    private static void set(float[] v, float... xyz) {
        System.arraycopy(xyz, 0, v, 0, 12);
    }

    private static int shade(int r, int g, int b, float f) {
        return 0xFF000000 | (Math.round(r * f) << 16) | (Math.round(g * f) << 8) | Math.round(b * f);
    }

    static int mapColor(BlockState s) {
        try {
            int col = s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
            return col == 0 ? FALLBACK_RGB : col & 0xFFFFFF;
        } catch (RuntimeException e) {
            return FALLBACK_RGB;
        }
    }

    private static int ceilDiv(int a, int b) {
        return (a + b - 1) / b;
    }
}
