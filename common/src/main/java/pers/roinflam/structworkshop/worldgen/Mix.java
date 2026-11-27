package pers.roinflam.structworkshop.worldgen;

/**
 * 生成用的确定性随机：同样的输入永远得到同样的数，和线程、区块处理顺序都无关。
 * <p>
 * 把几个 long 各乘一个不同的奇数常量后异或，再过一遍 murmur3 的 fmix64。
 * 不同用途（概率、排序、朝向、偏移、高度……）各用一个固定常量 C_*，互相独立：
 * 改了概率不会让位置、朝向跟着变。
 */
public final class Mix {
    public static final long C_CHANCE = 0x51A3E5D1F00DL;
    public static final long C_PRI = 0x6B43A9B5C3E1L;
    public static final long C_ROT = 0x2C1B3C6D7E8FL;
    public static final long C_MIR = 0x7F4A7C159E37L;
    public static final long C_OFFX = 0x3C6EF372FE94L;
    public static final long C_OFFZ = 0x1BBCDCBFA53EL;
    public static final long C_Y = 0x5851F42D4C95L;
    public static final long C_PLACE = 0x14057B7EF767L;
    public static final long C_INTEG = 0x2545F4914F6CL;
    public static final long C_AGE = 0x4F1BBCDCBFA5L;
    public static final long C_AGE_KIND = 0x60642E2A34326L;
    public static final long C_REPL = 0x9E3779B97F4AL;
    public static final long C_LOOT = 0x3243F6A8885AL;
    public static final long C_SAMPLE = 0x13198A2E0370L;
    public static final long C_RINGS = 0x0A4093822299L;
    /** 「放在」多选时打乱各放法的尝试顺序（设计 3.3a）。 */
    public static final long C_HMODE = 0x082EFA98EC4EL;

    private static final long K_SEED = 0x9E3779B97F4A7C15L;
    private static final long K_A = 0xC2B2AE3D27D4EB4FL;
    private static final long K_B = 0x165667B19E3779F9L;
    private static final long K_SALT = 0xD6E8FEB86659FD93L;
    private static final long K_C = 0xFF51AFD7ED558CCDL;

    private Mix() {
    }

    /** 五个数混成一个 64 位哈希。 */
    public static long mix(long seed, long a, long b, long salt, long c) {
        long h = seed * K_SEED ^ a * K_A ^ b * K_B ^ salt * K_SALT ^ c * K_C;
        return fmix64(h);
    }

    /** 放置阶段用：放置种子 + 模板里的格子序号 + 用途常量。 */
    public static long mix(long placementSeed, long index, long c) {
        return mix(placementSeed, index, 0L, 0L, c);
    }

    /** [0, 1) 的均匀小数。 */
    public static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    /** [0, n) 的均匀整数，n ≤ 0 时返回 0。 */
    public static int below(long h, int n) {
        if (n <= 1) {
            return 0;
        }
        return (int) Math.min(n - 1, (long) Math.floor(unit(h) * n));
    }

    public static long fmix64(long k) {
        k ^= k >>> 33;
        k *= 0xFF51AFD7ED558CCDL;
        k ^= k >>> 33;
        k *= 0xC4CEB9FE1A85EC53L;
        k ^= k >>> 33;
        return k;
    }
}
