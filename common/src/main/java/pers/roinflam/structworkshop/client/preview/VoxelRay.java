package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

/**
 * 模型空间里的体素 DDA（Amanatides–Woo）：从射线进入模板包围盒的地方开始逐格走，第一个满足条件的格子就是命中。
 * 专业模式下悬停提示方块、点容器都靠它。纯计算，不碰客户端类。
 */
public final class VoxelRay {
    public interface Filled {
        boolean test(int x, int y, int z);
    }

    private VoxelRay() {
    }

    /**
     * @param maxY 剖切时只看 y ≤ maxY 的格子
     * @return 命中的格子，没有返回 null
     */
    @Nullable
    public static BlockPos cast(Vector3f origin, Vector3f dir, int sx, int sy, int sz, int maxY, Filled filled) {
        float dx = dir.x, dy = dir.y, dz = dir.z;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-8f) {
            return null;
        }
        dx /= len;
        dy /= len;
        dz /= len;
        // 先和包围盒求交，射线从盒外来的就挪到入口
        float tMin = 0f, tMax = Float.POSITIVE_INFINITY;
        float[] o = {origin.x, origin.y, origin.z};
        float[] d = {dx, dy, dz};
        float[] hi = {sx, sy, sz};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-8f) {
                if (o[a] < 0 || o[a] > hi[a]) {
                    return null;
                }
                continue;
            }
            float t1 = (0 - o[a]) / d[a];
            float t2 = (hi[a] - o[a]) / d[a];
            if (t1 > t2) {
                float tmp = t1;
                t1 = t2;
                t2 = tmp;
            }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin > tMax) {
                return null;
            }
        }
        float px = o[0] + d[0] * (tMin + 1e-4f);
        float py = o[1] + d[1] * (tMin + 1e-4f);
        float pz = o[2] + d[2] * (tMin + 1e-4f);
        int x = clamp((int) Math.floor(px), sx - 1);
        int y = clamp((int) Math.floor(py), sy - 1);
        int z = clamp((int) Math.floor(pz), sz - 1);
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        float tDeltaX = Math.abs(dx) < 1e-8f ? Float.POSITIVE_INFINITY : Math.abs(1f / dx);
        float tDeltaY = Math.abs(dy) < 1e-8f ? Float.POSITIVE_INFINITY : Math.abs(1f / dy);
        float tDeltaZ = Math.abs(dz) < 1e-8f ? Float.POSITIVE_INFINITY : Math.abs(1f / dz);
        float tMaxX = Math.abs(dx) < 1e-8f ? Float.POSITIVE_INFINITY
                : ((dx > 0 ? x + 1 : x) - px) / dx;
        float tMaxY = Math.abs(dy) < 1e-8f ? Float.POSITIVE_INFINITY
                : ((dy > 0 ? y + 1 : y) - py) / dy;
        float tMaxZ = Math.abs(dz) < 1e-8f ? Float.POSITIVE_INFINITY
                : ((dz > 0 ? z + 1 : z) - pz) / dz;
        int limit = sx + sy + sz + 3;
        for (int i = 0; i < limit; i++) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
                return null;
            }
            if (y <= maxY && filled.test(x, y, z)) {
                return new BlockPos(x, y, z);
            }
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                x += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY < tMaxZ) {
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }
        return null;
    }

    private static int clamp(int v, int max) {
        return v < 0 ? 0 : Math.min(v, max);
    }
}
