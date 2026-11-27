package pers.roinflam.structworkshop.worldgen;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;

/**
 * 一个结构编译成生成侧好用的样子：数值拆成字段、群系条件展开成 Holder 集合、避让的结构集解析成 Holder。
 * 不可变，跟着 {@link GenSnapshot} 一起整体换，生成线程随便读。
 */
public final class GenEntry {
    public final StructureEntry src;
    public final String id;
    public final String hash;
    /** 旋转前的模板尺寸。 */
    public final Vec3i size;
    /** 最长水平边。 */
    public final int maxHorizontal;
    /** 最长水平边的一半（重叠裁决的半径用）。 */
    public final int half;
    /** 宽度超过一个起点能管的范围，要分块接力生成（{@link RelayResolver}）。 */
    public final boolean big;
    public final PlacementMode mode;
    public final int spacing;
    public final int separation;
    public final RandomSpreadType spread;
    public final float chance;
    public final int salt;
    public final int priority;
    public final int weight;
    public final long minSpawnSq;
    public final long maxSpawnSq;
    public final Holder<StructureSet>[] avoid;
    public final int[] avoidChunks;
    public final int avoidAll;
    public final int avoidOwn;
    public final BiomeFilter biomes;
    /** 主放法的 autoRange（只给只看主放法的地方用；判定按 {@link #places} 逐个取）。 */
    public final boolean autoRange;
    /**
     * 各种放法单独拿出来的条目（第 0 个是主放法，设计 3.3a）：只有一种放法时就是 {src}。
     * 只在判定时临时套用，Decision 和避让、重叠裁决仍认这个 GenEntry 本身。
     */
    public final StructureEntry[] places;
    public final Rotation[] rotations;
    public final Mirror[] mirrors;
    public final WorkshopStage stage;
    /** 网格间距乘的倍率（设计 18.2），1 = 没乘。 */
    public final float scale;
    /** 环形分布实际用的环距：spacing.rings 开着时乘过倍率，否则就是条目里写的。 */
    public final int ringDistance;

    GenEntry(StructureEntry src, Holder<StructureSet>[] avoid, int[] avoidChunks, BiomeFilter biomes) {
        this(src, avoid, avoidChunks, biomes, 1f, 1f);
    }

    GenEntry(StructureEntry src, Holder<StructureSet>[] avoid, int[] avoidChunks, BiomeFilter biomes, float k,
             float ringK) {
        this.src = src;
        this.id = src.id();
        this.hash = src.template().hash();
        this.size = src.template().size();
        this.maxHorizontal = Math.max(size.getX(), size.getZ());
        this.half = maxHorizontal / 2;
        this.big = maxHorizontal > pers.roinflam.structworkshop.core.SwIds.SINGLE_START_MAX;
        StructureEntry.PlacementRules p = src.placement();
        this.mode = p.mode();
        this.scale = k;
        // k == 1 必须走原来这两行，换 jar 后不开倍率的世界候选要逐个不变
        if (k == 1f) {
            this.spacing = Math.max(1, p.spacing());
            this.separation = Math.max(0, Math.min(p.separation(), this.spacing - 1));
        } else {
            this.spacing = scaledSpacing(p.spacing(), k);
            this.separation = scaledSeparation(p.separation(), k, this.spacing);
        }
        int dist = p.rings().distance();
        this.ringDistance = ringK == 1f ? dist : clamp(Math.round(dist * ringK), 0, 1023);
        this.spread = p.spread();
        this.chance = p.chance();
        this.salt = p.salt();
        this.priority = p.priority();
        this.weight = Math.max(1, p.weight());
        this.minSpawnSq = (long) p.minSpawnDistance() * p.minSpawnDistance();
        this.maxSpawnSq = p.maxSpawnDistance() <= 0 ? Long.MAX_VALUE
                : (long) p.maxSpawnDistance() * p.maxSpawnDistance();
        this.avoid = avoid;
        this.avoidChunks = avoidChunks;
        this.avoidAll = Math.max(0, p.avoidAll());
        this.avoidOwn = Math.max(0, p.avoidOwn());
        this.biomes = biomes;
        this.autoRange = src.position().autoRange();
        int n = src.placeCount();
        this.places = new StructureEntry[n];
        for (int i = 0; i < n; i++) {
            this.places[i] = n == 1 ? src : src.onlyPlace(i);
        }
        Rotation[] rot = src.transform().rotations().toArray(new Rotation[0]);
        this.rotations = rot.length == 0 ? new Rotation[]{Rotation.NONE} : rot;
        Mirror[] mir = src.transform().mirrors().toArray(new Mirror[0]);
        this.mirrors = mir.length == 0 ? new Mirror[]{Mirror.NONE} : mir;
        this.stage = src.terrain().stage();
    }

    public boolean grid() {
        return mode == PlacementMode.GRID;
    }

    /** S' = clamp(round(S·k), 1, 4096)。 */
    public static int scaledSpacing(int spacing, float k) {
        return clamp(Math.round(spacing * k), 1, 4096);
    }

    /** P' = clamp(round(P·k), 0, S' − 1)。 */
    public static int scaledSeparation(int separation, float k, int scaledSpacing) {
        return clamp(Math.round(separation * k), 0, scaledSpacing - 1);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    public String toString() {
        return id;
    }

    /** 群系条件：包含为空表示任意；排除优先。Holder 按身份比较（同一份注册表里的对象）。 */
    public static final class BiomeFilter {
        public static final BiomeFilter ANY = new BiomeFilter(null, Set.of());

        @Nullable
        private final ReferenceOpenHashSet<Holder<Biome>> include;
        private final Set<Holder<Biome>> exclude;

        public BiomeFilter(@Nullable ReferenceOpenHashSet<Holder<Biome>> include, Set<Holder<Biome>> exclude) {
            this.include = include;
            this.exclude = exclude;
        }

        public boolean test(Holder<Biome> biome) {
            if (include != null && !include.contains(biome)) {
                return false;
            }
            return exclude.isEmpty() || !exclude.contains(biome);
        }

        /** 包含条件写了、却一个群系都没展开出来：这个世界里一定不会生成。 */
        public boolean matchesNothing() {
            return include != null && include.isEmpty();
        }

        public boolean any() {
            return include == null && exclude.isEmpty();
        }
    }
}
