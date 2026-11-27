package pers.roinflam.structworkshop.terrainfit;

/** 按世界种子和方块坐标的值噪声，值域 [-1, 1]，和区块无关。 */
public final class FitNoise {
    private FitNoise() {
    }

    public static double noise(long seed, int x, int z, int cell, int salt) {
        int gx = Math.floorDiv(x, cell), gz = Math.floorDiv(z, cell);
        double fx = (double) Math.floorMod(x, cell) / cell, fz = (double) Math.floorMod(z, cell) / cell;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(seed, gx, gz, salt), b = hash(seed, gx + 1, gz, salt);
        double c = hash(seed, gx, gz + 1, salt), d = hash(seed, gx + 1, gz + 1, salt);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    static double hash(long seed, int x, int z, int salt) {
        long v = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ (salt * 0x165667B19E3779F9L);
        v ^= v >>> 33;
        v *= 0xFF51AFD7ED558CCDL;
        v ^= v >>> 33;
        v *= 0xC4CEB9FE1A85EC53L;
        v ^= v >>> 33;
        return (v >>> 11) * 0x1.0p-53 * 2 - 1;
    }
}
