package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.List;

// 64×64 的示意图代表 2048×2048 格，固定种子；只是示意，真实位置还看世界种子、群系、地形
public final class DensityModel {
    public static final int SPAN = 2048;
    // spacing 很小时 64 格图上也看不出区别，点太多就不再细画
    public static final int MAX_POINTS = 4096;

    public record Result(float cellFrac, float originFrac, List<float[]> points) {
    }

    private DensityModel() {
    }

    // separation ≥ spacing 时按 spacing − 1 处理
    public static Result compute(int spacing, int separation, float chance, int salt) {
        int sp = Math.max(1, spacing);
        int sep = Math.max(0, Math.min(separation, sp - 1));
        int cellBlocks = sp * 16;
        float cellFrac = cellBlocks / (float) SPAN;
        int half = SPAN / 2;
        int first = Math.floorDiv(-half, cellBlocks);
        int last = Math.floorDiv(half - 1, cellBlocks);
        float originFrac = (first * cellBlocks + half) / (float) SPAN;
        List<float[]> pts = new ArrayList<>();
        int range = sp - sep;
        for (int gx = first; gx <= last && pts.size() < MAX_POINTS; gx++) {
            for (int gz = first; gz <= last && pts.size() < MAX_POINTS; gz++) {
                long h = mix(gx, gz, salt);
                float roll = unit(h);
                if (roll >= chance) {
                    continue;
                }
                int ox = (int) (unit(mix(h, 0x9E3779B97F4A7C15L, 1)) * range);
                int oz = (int) (unit(mix(h, 0xC2B2AE3D27D4EB4FL, 2)) * range);
                float bx = gx * cellBlocks + ox * 16 + 8;
                float bz = gz * cellBlocks + oz * 16 + 8;
                float fx = (bx + half) / SPAN;
                float fz = (bz + half) / SPAN;
                if (fx >= 0f && fx < 1f && fz >= 0f && fz < 1f) {
                    pts.add(new float[] {fx, fz});
                }
            }
        }
        return new Result(cellFrac, originFrac, pts);
    }

    private static long mix(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }

    private static float unit(long h) {
        return (h >>> 40) * 0x1.0p-24f;
    }
}
