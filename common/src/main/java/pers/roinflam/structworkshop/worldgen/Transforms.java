package pers.roinflam.structworkshop.worldgen;

import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/**
 * 模板坐标和放置后坐标之间的变换（设计 5.6「变换」）：以模板盒为基准，不用 pivot。
 * 先镜像（LEFT_RIGHT：z → sz−1−z；FRONT_BACK：x → sx−1−x），再旋转
 * （CLOCKWISE_90：(x, z) → (sz−1−z, x)；CLOCKWISE_180：→ (sx−1−x, sz−1−z)；COUNTERCLOCKWISE_90：→ (z, sx−1−x)）。
 * 结果和原版 StructureTemplate.transform 在 pivot = 0 时再加一个平移一致，方块状态照原版先 mirror 再 rotate。
 * 实体的连续坐标用 sx / sz 而不是 sx−1。
 */
public final class Transforms {
    private Transforms() {
    }

    /** 模板内 (x, z) → 放置后盒内 (u, v)，写进 out[0..1]。 */
    public static void forward(int x, int z, int sx, int sz, Rotation rot, Mirror mir, int[] out) {
        if (mir == Mirror.LEFT_RIGHT) {
            z = sz - 1 - z;
        } else if (mir == Mirror.FRONT_BACK) {
            x = sx - 1 - x;
        }
        switch (rot) {
            case CLOCKWISE_90 -> {
                out[0] = sz - 1 - z;
                out[1] = x;
            }
            case CLOCKWISE_180 -> {
                out[0] = sx - 1 - x;
                out[1] = sz - 1 - z;
            }
            case COUNTERCLOCKWISE_90 -> {
                out[0] = z;
                out[1] = sx - 1 - x;
            }
            default -> {
                out[0] = x;
                out[1] = z;
            }
        }
    }

    /** 放置后盒内 (u, v) → 模板内 (x, z)，写进 out[0..1]。 */
    public static void inverse(int u, int v, int sx, int sz, Rotation rot, Mirror mir, int[] out) {
        int x;
        int z;
        switch (rot) {
            case CLOCKWISE_90 -> {
                x = v;
                z = sz - 1 - u;
            }
            case CLOCKWISE_180 -> {
                x = sx - 1 - u;
                z = sz - 1 - v;
            }
            case COUNTERCLOCKWISE_90 -> {
                z = u;
                x = sx - 1 - v;
            }
            default -> {
                x = u;
                z = v;
            }
        }
        if (mir == Mirror.LEFT_RIGHT) {
            z = sz - 1 - z;
        } else if (mir == Mirror.FRONT_BACK) {
            x = sx - 1 - x;
        }
        out[0] = x;
        out[1] = z;
    }

    /** 实体的连续坐标：模板内 (x, z) → 放置后盒内，写进 out[0..1]。 */
    public static void forwardVec(double x, double z, int sx, int sz, Rotation rot, Mirror mir, double[] out) {
        if (mir == Mirror.LEFT_RIGHT) {
            z = sz - z;
        } else if (mir == Mirror.FRONT_BACK) {
            x = sx - x;
        }
        switch (rot) {
            case CLOCKWISE_90 -> {
                out[0] = sz - z;
                out[1] = x;
            }
            case CLOCKWISE_180 -> {
                out[0] = sx - x;
                out[1] = sz - z;
            }
            case COUNTERCLOCKWISE_90 -> {
                out[0] = z;
                out[1] = sx - x;
            }
            default -> {
                out[0] = x;
                out[1] = z;
            }
        }
    }
}
