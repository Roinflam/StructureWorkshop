package pers.roinflam.structworkshop.worldgen;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import pers.roinflam.structworkshop.overrides.access.mixin.JigsawStructureAccessor;

/**
 * 拼图结构的 piece 水平方向最远铺到哪，相对起点区块西北角。只看起始池和深度、离中心距离这几项，不跑噪声：
 * 起始块在西北角上按四个朝向（有起始拼图名时再按拼图块挪）摆，子件照 JigsawPlacement 只能落在起始块中心
 * ± maxDistanceFromCenter 的框里。拿不准的一律返回 null，调用方照旧整套推算。
 */
public final class JigsawReach {
    /** 相对起点区块西北角（含两端）。 */
    public record Reach(int minX, int maxX, int minZ, int maxZ) {
        static final Reach NONE = new Reach(1, 0, 1, 0);

        Reach union(Reach o) {
            if (this == NONE) {
                return o;
            }
            if (o == NONE) {
                return this;
            }
            return new Reach(Math.min(minX, o.minX), Math.max(maxX, o.maxX), Math.min(minZ, o.minZ),
                    Math.max(maxZ, o.maxZ));
        }

        public boolean touches(int chunkMinX, int chunkMinZ, BoundingBox b) {
            return this != NONE && chunkMinX + maxX >= b.minX() && chunkMinX + minX <= b.maxX()
                    && chunkMinZ + maxZ >= b.minZ() && chunkMinZ + minZ <= b.maxZ();
        }
    }

    // 盒子要和摆的位置一起平移；拿两个点各算一次，对不上就不信它
    private static final BlockPos FAR = new BlockPos(4096, 0, -4096);

    private JigsawReach() {
    }

    @Nullable
    public static Reach of(Structure s, StructureTemplateManager mgr, Registry<StructureTemplatePool> pools) {
        if (!(s instanceof JigsawStructure)) {
            return null;
        }
        try {
            JigsawStructureAccessor acc = (JigsawStructureAccessor) s;
            // 带池别名的（试炼密室这类）起始池和拼图块指的池都要先过别名，估不准，退回整套推算
            if (!acc.structworkshop$poolAliases().isEmpty()) {
                return null;
            }
            StructureTemplatePool start = acc.structworkshop$startPool().value();
            boolean named = acc.structworkshop$startJigsawName().isPresent();
            int depth = acc.structworkshop$maxDepth();
            RandomSource r = RandomSource.create(0L);
            Set<StructurePoolElement> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            Reach out = Reach.NONE;
            boolean children = false;
            for (StructurePoolElement e : start.getShuffledTemplates(r)) {
                if (e == EmptyPoolElement.INSTANCE || !seen.add(e)) {
                    continue;
                }
                for (Rotation rot : Rotation.values()) {
                    BoundingBox b = e.getBoundingBox(mgr, BlockPos.ZERO, rot);
                    if (!b.moved(FAR.getX(), FAR.getY(), FAR.getZ()).equals(e.getBoundingBox(mgr, FAR, rot))) {
                        return null;
                    }
                    var jigsaws = e.getShuffledJigsawBlocks(mgr, BlockPos.ZERO, rot, r);
                    if (named) {
                        // 起始块按名字对上的那个拼图块挪到西北角；不认名字，所有拼图块都算一遍
                        for (StructureTemplate.StructureBlockInfo j : jigsaws) {
                            BlockPos p = j.pos();
                            out = out.union(flat(b.moved(-p.getX(), -p.getY(), -p.getZ())));
                        }
                    } else {
                        out = out.union(flat(b));
                    }
                    if (depth > 0 && !children) {
                        for (StructureTemplate.StructureBlockInfo j : jigsaws) {
                            if (canAttach(j, pools)) {
                                children = true;
                                break;
                            }
                        }
                    }
                }
            }
            if (children && out != Reach.NONE) {
                int d = acc.structworkshop$maxDistanceFromCenter();
                out = new Reach(out.minX - d, out.maxX + d, out.minZ - d, out.maxZ + d);
            }
            return out;
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
    }

    private static Reach flat(BoundingBox b) {
        return new Reach(b.minX(), b.maxX(), b.minZ(), b.maxZ());
    }

    /** 这个拼图块能不能接出子件：池或后备池里有一个不是空元素就算能。 */
    private static boolean canAttach(StructureTemplate.StructureBlockInfo j, Registry<StructureTemplatePool> pools) {
        if (j.nbt() == null) {
            return true;
        }
        ResourceLocation id = ResourceLocation.tryParse(j.nbt().getString("pool"));
        if (id == null) {
            return true;
        }
        Optional<Holder.Reference<StructureTemplatePool>> h = pools.getHolder(ResourceKey.create(Registries.TEMPLATE_POOL, id));
        if (h.isEmpty()) {
            return false;
        }
        StructureTemplatePool pool = h.get().value();
        return hasElement(pool) || hasElement(pool.getFallback().value());
    }

    private static boolean hasElement(StructureTemplatePool pool) {
        for (StructurePoolElement e : pool.getShuffledTemplates(RandomSource.create(0L))) {
            if (e != EmptyPoolElement.INSTANCE) {
                return true;
            }
        }
        return false;
    }
}
