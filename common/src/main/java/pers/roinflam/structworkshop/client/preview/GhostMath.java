package pers.roinflam.structworkshop.client.preview;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.SampleMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WaterRule;

/**
 * 试放虚影的落点预估（设计 10.3、3.3、5.5）：客户端按「按规则」放置的那套算法估计模板会落在哪、能不能放。
 * 只是估计——服务端试放时用实时地形再判一次，以服务端为准。这里只放纯计算，不碰客户端类，GameTest 能直接测。
 *
 * <p>变换和服务端放置一致（设计 5.6「变换」）：先镜像（LEFT_RIGHT：z → sz−1−z；FRONT_BACK：x → sx−1−x），
 * 再旋转（CW90：(x,z) → (sz−1−z, x)；180：→ (sx−1−x, sz−1−z)；CCW90：→ (z, sx−1−x)），以变换后的最小角为原点。
 */
public final class GhostMath {
    private GhostMath() {
    }

    /** 旋转后的水平尺寸 {宽(x), 深(z)}：转 90° 时 X / Z 互换。 */
    public static int[] footprint(int sx, int sz, Rotation r) {
        return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90 ? new int[] {sz, sx}
                : new int[] {sx, sz};
    }

    /** 方块格的变换：模板局部 (x, z) → 放置后相对原点的 (x, z)。 */
    public static int[] transformCell(int x, int z, int sx, int sz, Rotation r, Mirror m) {
        if (m == Mirror.LEFT_RIGHT) {
            z = sz - 1 - z;
        } else if (m == Mirror.FRONT_BACK) {
            x = sx - 1 - x;
        }
        return switch (r) {
            case CLOCKWISE_90 -> new int[] {sz - 1 - z, x};
            case CLOCKWISE_180 -> new int[] {sx - 1 - x, sz - 1 - z};
            case COUNTERCLOCKWISE_90 -> new int[] {z, sx - 1 - x};
            default -> new int[] {x, z};
        };
    }

    /** 连续坐标的同一个变换（顶点用，边界用 sx / sz 而不是 sx−1）。 */
    public static float[] transformPoint(float x, float z, int sx, int sz, Rotation r, Mirror m) {
        if (m == Mirror.LEFT_RIGHT) {
            z = sz - z;
        } else if (m == Mirror.FRONT_BACK) {
            x = sx - x;
        }
        return switch (r) {
            case CLOCKWISE_90 -> new float[] {sz - z, x};
            case CLOCKWISE_180 -> new float[] {sx - x, sz - z};
            case COUNTERCLOCKWISE_90 -> new float[] {z, sx - x};
            default -> new float[] {x, z};
        };
    }

    /** 把模型空间（模板局部坐标）变到放置后的局部坐标（原点在变换后的最小角）的矩阵。 */
    public static Matrix4f placementMatrix(int sx, int sz, Rotation r, Mirror m) {
        float[] o = transformPoint(0, 0, sx, sz, r, m);
        float[] ex = transformPoint(1, 0, sx, sz, r, m);
        float[] ez = transformPoint(0, 1, sx, sz, r, m);
        Matrix4f mat = new Matrix4f();
        // 列主序：第 0 列是 x 轴的像，第 2 列是 z 轴的像，第 3 列是平移
        mat.m00(ex[0] - o[0]).m02(ex[1] - o[1]);
        mat.m20(ez[0] - o[0]).m22(ez[1] - o[1]);
        mat.m11(1f);
        mat.m30(o[0]).m32(o[1]);
        // 逐个元素改过以后让 joml 重新判断矩阵性质，别让它按「单位阵」走捷径
        return mat.determineProperties();
    }

    /** 镜像后三角形绕向反了，画虚影时要关背面剔除。 */
    public static boolean flipsWinding(Mirror m) {
        return m != Mirror.NONE;
    }

    /**
     * 取样点（设计 3.3）：足迹最长边 ≤ 32 时四角 + 中心（5 个）；≤ 96 时再加四边中点（9 个）；
     * 更大时 3×3 网格 + 四个四分点（13 个）。第一个总是中心。坐标是世界方块坐标。
     */
    public static List<int[]> samplePoints(int minX, int minZ, int w, int d) {
        int x1 = minX + w - 1, z1 = minZ + d - 1;
        int cx = minX + (w - 1) / 2, cz = minZ + (d - 1) / 2;
        List<int[]> out = new ArrayList<>(13);
        out.add(new int[] {cx, cz});
        out.add(new int[] {minX, minZ});
        out.add(new int[] {x1, minZ});
        out.add(new int[] {minX, z1});
        out.add(new int[] {x1, z1});
        int longest = Math.max(w, d);
        if (longest > 32) {
            out.add(new int[] {cx, minZ});
            out.add(new int[] {cx, z1});
            out.add(new int[] {minX, cz});
            out.add(new int[] {x1, cz});
        }
        if (longest > 96) {
            int qx0 = minX + (w - 1) / 4, qx1 = minX + 3 * (w - 1) / 4;
            int qz0 = minZ + (d - 1) / 4, qz1 = minZ + 3 * (d - 1) / 4;
            out.add(new int[] {qx0, qz0});
            out.add(new int[] {qx1, qz0});
            out.add(new int[] {qx0, qz1});
            out.add(new int[] {qx1, qz1});
        }
        return out;
    }

    /** 各取样点合成一个高度；values[0] 是中心。 */
    public static int compose(int[] values, SampleMode mode) {
        switch (mode) {
            case LOWEST -> {
                int m = Integer.MAX_VALUE;
                for (int v : values) {
                    m = Math.min(m, v);
                }
                return m;
            }
            case HIGHEST -> {
                int m = Integer.MIN_VALUE;
                for (int v : values) {
                    m = Math.max(m, v);
                }
                return m;
            }
            case CENTER -> {
                return values[0];
            }
            default -> {
                long sum = 0;
                for (int v : values) {
                    sum += v;
                }
                return (int) Math.floorDiv(sum * 2 + values.length, 2L * values.length);
            }
        }
    }

    /** 地形查询：实地顶上第一格的 y（不含水）、它上面连着的水深；没加载返回 {@link #UNLOADED}。 */
    public interface Columns {
        int UNLOADED = Integer.MIN_VALUE;

        int floorY(int x, int z);

        int waterDepth(int x, int z);

        /** 维度最低高度（地面低于它 + 1 视为没有地面）。 */
        int minBuildHeight();

        int seaLevel();

        /** 有顶棚的维度（下界）：地表模式按洞穴地面处理。 */
        boolean hasCeiling();
    }

    /**
     * 预估结果：原点（变换后最小角）、基准 Y、合成前的起伏、能不能放和不能放的原因。
     * approximate 为真表示这个高度模式在客户端只能粗估（地下、洞穴：服务端在区间里随机 / 往下扫）。
     */
    public record Landing(BlockPos origin, int baseY, int width, int depth, List<RejectReason> problems,
                          boolean approximate) {
        public boolean ok() {
            return problems.isEmpty();
        }
    }

    /**
     * 按「按规则」的落点算法预估：以 (centerX, centerZ) 为水平中心，按位置规则取基准 Y，
     * origin.y = 基准 Y − effectiveSink + yOffset。hitY 是准星对着的方块的 y（地下、洞穴模式拿它粗估）。
     */
    public static Landing estimate(StructureEntry entry, Rotation rotation, int centerX, int hitY, int centerZ,
                                   Columns cols) {
        if (entry.placeCount() <= 1) {
            return estimateOne(entry, rotation, centerX, hitY, centerZ, cols);
        }
        // 「放在」多选（设计 3.3a）：按列表顺序挨个估，第一种放得下的就用（服务端试放也按这个顺序）；都不行显示第一种的。
        // 地下、洞穴只能按准星粗估、永远算放得下，排在前面会把后面几种遮住：先看能真算的几种，都不行再用粗估的
        Landing first = null;
        Landing rough = null;
        for (int k = 0; k < entry.placeCount(); k++) {
            Landing l = estimateOne(entry.onlyPlace(k), rotation, centerX, hitY, centerZ, cols);
            if (l.ok() && !l.approximate) {
                return l;
            }
            if (l.ok() && rough == null) {
                rough = l;
            }
            if (first == null) {
                first = l;
            }
        }
        return rough != null ? rough : first;
    }

    private static Landing estimateOne(StructureEntry entry, Rotation rotation, int centerX, int hitY, int centerZ,
                                       Columns cols) {
        StructureEntry.PositionRules pos = entry.position();
        int[] fp = footprint(entry.template().size().getX(), entry.template().size().getZ(), rotation);
        int w = Math.max(1, fp[0]), d = Math.max(1, fp[1]);
        int minX = centerX - w / 2, minZ = centerZ - d / 2;
        List<RejectReason> problems = new ArrayList<>();
        HeightMode mode = pos.heightMode();
        boolean surfaceLike = mode == HeightMode.SURFACE || mode == HeightMode.SURFACE_OFFSET
                || mode == HeightMode.WATER_SURFACE;
        if (surfaceLike && cols.hasCeiling()) {
            mode = HeightMode.CAVE_FLOOR;
        }
        int base;
        boolean approximate = false;
        switch (mode) {
            case SURFACE, SURFACE_OFFSET, WATER_SURFACE -> {
                List<int[]> pts = samplePoints(minX, minZ, w, d);
                int[] floors = new int[pts.size()];
                int[] depths = new int[pts.size()];
                boolean unloaded = false;
                for (int i = 0; i < pts.size(); i++) {
                    int[] p = pts.get(i);
                    floors[i] = cols.floorY(p[0], p[1]);
                    if (floors[i] == Columns.UNLOADED) {
                        unloaded = true;
                        break;
                    }
                    depths[i] = cols.waterDepth(p[0], p[1]);
                }
                if (unloaded) {
                    problems.add(RejectReason.UNLOADED);
                    base = hitY + 1;
                    break;
                }
                boolean water = mode == HeightMode.WATER_SURFACE;
                int[] heights = new int[floors.length];
                for (int i = 0; i < floors.length; i++) {
                    heights[i] = water ? floors[i] + depths[i] : floors[i];
                }
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int h : heights) {
                    lo = Math.min(lo, h);
                    hi = Math.max(hi, h);
                }
                if (lo <= cols.minBuildHeight() + 1) {
                    problems.add(RejectReason.NO_FLOOR);
                }
                if (hi - lo > pos.maxSlope()) {
                    problems.add(RejectReason.SLOPE);
                }
                if (water) {
                    for (int dep : depths) {
                        if (dep < pos.minWaterDepth()) {
                            problems.add(RejectReason.WATER);
                            break;
                        }
                    }
                } else if (pos.water() == WaterRule.LAND_ONLY) {
                    for (int dep : depths) {
                        if (dep > 0) {
                            problems.add(RejectReason.WATER);
                            break;
                        }
                    }
                } else if (pos.water() == WaterRule.UNDERWATER) {
                    for (int dep : depths) {
                        if (dep < pos.minWaterDepth() || (pos.maxWaterDepth() > 0 && dep > pos.maxWaterDepth())) {
                            problems.add(RejectReason.WATER);
                            break;
                        }
                    }
                }
                base = compose(heights, pos.sample());
                if (mode == HeightMode.SURFACE_OFFSET) {
                    base += Math.floorDiv(pos.minY() + pos.maxY(), 2);
                }
            }
            case ABSOLUTE -> base = Math.floorDiv(pos.minY() + pos.maxY(), 2)
                    + (pos.relativeToSeaLevel() ? cols.seaLevel() : 0);
            default -> {
                // 地下、洞穴：服务端在区间里随机起点往下扫，客户端只能按准星粗估
                base = hitY + 1;
                approximate = true;
            }
        }
        int originY = base - entry.effectiveSink() + pos.yOffset();
        return new Landing(new BlockPos(minX, originY, minZ), base, w, d, List.copyOf(problems), approximate);
    }

    /**
     * 未应用的草稿补丁写成 C2STestPlace 的 changesJson（和 C2SEntryEdit 同格式：路径 → 新值的一层对象）。
     * template.* 是只读字段，不发；没有剩下的返回 null（表示按已存参数试放）。
     */
    @Nullable
    public static String changesJson(@Nullable Map<String, JsonElement> changes) {
        if (changes == null || changes.isEmpty()) {
            return null;
        }
        JsonObject o = new JsonObject();
        changes.forEach((k, v) -> {
            if (!k.startsWith("template.")) {
                o.add(k, v);
            }
        });
        return o.size() == 0 ? null : o.toString();
    }

    /** 滚轮一格转 90°：向上顺时针。 */
    public static Rotation rotate(Rotation r, double scroll) {
        return scroll > 0 ? r.getRotated(Rotation.CLOCKWISE_90) : r.getRotated(Rotation.COUNTERCLOCKWISE_90);
    }

    /** Ctrl + 滚轮在三种镜像间轮换。 */
    public static Mirror cycleMirror(Mirror m, double scroll) {
        Mirror[] all = {Mirror.NONE, Mirror.LEFT_RIGHT, Mirror.FRONT_BACK};
        int i = m.ordinal();
        for (int k = 0; k < all.length; k++) {
            if (all[k] == m) {
                i = k;
            }
        }
        int step = scroll > 0 ? 1 : all.length - 1;
        return all[(i + step) % all.length];
    }
}
