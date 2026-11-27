package pers.roinflam.structworkshop.template;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapRule;

/**
 * 按规则处理模板里的缺失方块（设计 15.4「在哪做、怎么做」）。{@link #apply} 是纯函数，不碰世界、不写文件，
 * 任意线程都能调；只有 {@link #containerSeeds} 会新建方块实体，要在服务端主线程上调。
 *
 * <ul>
 *   <li>只动调色板里缺失的项；规则写了认得的方块 ID、或模板里没有的 ID，不理它。</li>
 *   <li>清空：这些格的调色板号改成 0（空位）。</li>
 *   <li>换成：目标取默认状态，再把原始 Properties 里同名、值也合法的属性抄过去；和已有的某项相同就并到那一项。</li>
 *   <li>被处理的格上的方块实体数据丢掉，保留的格原样不动。目标是箱子这类会抽战利品的容器时补一份空的方块实体数据
 *       （{@code {id, Items: []}}），让它和抓取来的空箱子一样算作容器，整体的战利品设置管得到它。</li>
 *   <li>实体、作者、创建时间、来源原样；缺失方块清单、非空气数、每列高度重算。</li>
 *   <li>一条规则都没生效时返回原模板本身。结果是新模板，哈希为空，写出时才有。</li>
 * </ul>
 */
public final class PaletteRemap {
    private PaletteRemap() {
    }

    /**
     * 处理结果。replaced / voided 是换掉、清空的缺失方块原名，replacedBlocks / voidedBlocks 按格数；
     * 没有规则生效时 out 就是传进来的模板。
     */
    public record Result(SwTemplate out, Set<String> replaced, Set<String> voided, long replacedBlocks,
                         long voidedBlocks) {
        public Result {
            replaced = Set.copyOf(replaced);
            voided = Set.copyOf(voided);
        }

        public int replacedKinds() {
            return replaced.size();
        }

        public int voidedKinds() {
            return voided.size();
        }

        public boolean changed(SwTemplate src) {
            return out != src;
        }

        /** 处理之后还剩几种缺失方块。 */
        public int keptKinds() {
            return out.meta().missingBlocks().size();
        }
    }

    /** 不补容器数据的处理（测试和不关心容器的调用方用）。 */
    public static Result apply(SwTemplate src, Map<String, RemapRule> rules) {
        return apply(src, rules, Map.of());
    }

    /**
     * 按规则处理缺失方块。seeds 是「目标方块 → 补给它的方块实体数据」，由 {@link #containerSeeds} 在主线程上算好；
     * 换成的目标在 seeds 里没有就不补。目标方块不在注册表里的规则当没有（调用方应先校验，这里只兜底）。
     */
    public static Result apply(SwTemplate src, Map<String, RemapRule> rules, Map<Block, CompoundTag> seeds) {
        int n = src.paletteSize();
        // 每个调色板项处理成什么：null = 不动；VOID / REPLACE 记在 decided 里
        BlockState[] target = new BlockState[n];
        boolean[] voided = new boolean[n];
        boolean any = false;
        Set<String> replacedNames = new HashSet<>();
        Set<String> voidedNames = new HashSet<>();
        for (int i = 1; i < n; i++) {
            if (!src.missing(i)) {
                continue;
            }
            RemapRule r = rules.get(src.rawName(i));
            if (r == null || r.action() == RemapAction.KEEP) {
                continue;
            }
            if (r.action() == RemapAction.VOID) {
                voided[i] = true;
                voidedNames.add(src.rawName(i));
                any = true;
                continue;
            }
            Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(r.to());
            if (block.isEmpty()) {
                continue;
            }
            target[i] = withProperties(block.get().defaultBlockState(), src.paletteEntry(i));
            replacedNames.add(src.rawName(i));
            any = true;
        }
        if (!any) {
            return new Result(src, Set.of(), Set.of(), 0, 0);
        }

        // 新调色板：不动的项按原顺序排在前面，换成的新状态和已有的认得的项相同就并过去，否则追加
        List<BlockState> states = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<CompoundTag> missingEntries = new ArrayList<>();
        List<Boolean> missingFlags = new ArrayList<>();
        Reference2IntOpenHashMap<BlockState> known = new Reference2IntOpenHashMap<>();
        known.defaultReturnValue(-1);
        int[] map = new int[n];
        boolean[] touched = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (voided[i] || target[i] != null) {
                continue;
            }
            map[i] = states.size();
            states.add(src.state(i));
            names.add(src.rawName(i));
            boolean miss = src.missing(i);
            missingEntries.add(miss ? src.paletteEntry(i) : null);
            missingFlags.add(miss);
            if (!miss && known.getInt(src.state(i)) < 0) {
                known.put(src.state(i), map[i]);
            }
        }
        for (int i = 0; i < n; i++) {
            if (voided[i]) {
                map[i] = SwTemplate.VOID;
                touched[i] = true;
            } else if (target[i] != null) {
                BlockState s = target[i];
                int p = known.getInt(s);
                if (p < 0) {
                    p = states.size();
                    states.add(s);
                    names.add(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString());
                    missingEntries.add(null);
                    missingFlags.add(false);
                    known.put(s, p);
                }
                map[i] = p;
                touched[i] = true;
            }
        }

        int m = states.size();
        int volume = (int) src.volume();
        SimpleBitStorage storage = new SimpleBitStorage(Math.max(1, Mth.ceillog2(m)), volume);
        long replacedBlocks = 0, voidedBlocks = 0;
        Int2ObjectMap<CompoundTag> bes = new Int2ObjectOpenHashMap<>();
        for (int lin = 0; lin < volume; lin++) {
            int old = src.indexAt(lin);
            int now = map[old];
            if (now != 0) {
                storage.set(lin, now);
            }
            if (touched[old]) {
                if (voided[old]) {
                    voidedBlocks++;
                } else {
                    replacedBlocks++;
                    CompoundTag seed = seeds.get(target[old].getBlock());
                    if (seed != null) {
                        bes.put(lin, seed.copy());
                    }
                }
            } else {
                CompoundTag be = src.blockEntityAt(lin);
                if (be != null) {
                    bes.put(lin, be.copy());
                }
            }
        }

        BlockState[] st = states.toArray(new BlockState[0]);
        String[] nm = names.toArray(new String[0]);
        CompoundTag[] me = missingEntries.toArray(new CompoundTag[0]);
        boolean[] mf = new boolean[m];
        LinkedHashSet<String> missingNames = new LinkedHashSet<>();
        for (int i = 0; i < m; i++) {
            mf[i] = missingFlags.get(i);
            if (mf[i]) {
                missingNames.add(nm[i]);
            }
        }
        TemplateMeta meta = src.meta().withMissingBlocks(List.copyOf(missingNames));
        SwTemplate out = SwTemplate.assemble(src.size(), st, nm, me, mf, storage, bes, src.entities(), meta, "");
        return new Result(out, replacedNames, voidedNames, replacedBlocks, voidedBlocks);
    }

    /** 目标默认状态上抄原始条目里同名、值也合法的属性。 */
    static BlockState withProperties(BlockState base, CompoundTag entry) {
        if (!entry.contains("Properties", Tag.TAG_COMPOUND)) {
            return base;
        }
        CompoundTag props = entry.getCompound("Properties");
        BlockState s = base;
        for (Property<?> p : base.getProperties()) {
            if (props.contains(p.getName(), Tag.TAG_STRING)) {
                s = set(s, p, props.getString(p.getName()));
            }
        }
        return s;
    }

    private static <T extends Comparable<T>> BlockState set(BlockState s, Property<T> p, String value) {
        Optional<T> v = p.getValue(value);
        return v.isPresent() ? s.setValue(p, v.get()) : s;
    }

    /**
     * 规则里换成的目标中，会抽战利品的容器（箱子、木桶、漏斗这类）各自要补的方块实体数据 {@code {id, Items: []}}。
     * 判断要新建一个方块实体（会触发 Forge 的能力附加事件），只在服务端主线程上调。
     */
    public static Map<Block, CompoundTag> containerSeeds(Collection<RemapRule> rules) {
        Map<Block, CompoundTag> out = new HashMap<>();
        Set<ResourceLocation> seen = new HashSet<>();
        for (RemapRule r : rules) {
            if (r.action() != RemapAction.REPLACE || !seen.add(r.to())) {
                continue;
            }
            Block b = BuiltInRegistries.BLOCK.getOptional(r.to()).orElse(null);
            CompoundTag seed = b == null ? null : seedOf(b.defaultBlockState());
            if (seed != null) {
                out.put(b, seed);
            }
        }
        return out;
    }

    private static @Nullable CompoundTag seedOf(BlockState state) {
        if (!(state.getBlock() instanceof EntityBlock eb)) {
            return null;
        }
        BlockEntity be = eb.newBlockEntity(BlockPos.ZERO, state);
        if (!(be instanceof RandomizableContainer)) {
            return null;
        }
        ResourceLocation type = BlockEntityType.getKey(be.getType());
        if (type == null) {
            return null;
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("id", type.toString());
        if (be instanceof RandomizableContainerBlockEntity) {
            tag.put("Items", new ListTag());
        }
        return tag;
    }
}
