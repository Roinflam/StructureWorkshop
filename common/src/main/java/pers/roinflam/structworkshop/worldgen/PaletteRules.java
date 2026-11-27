package pers.roinflam.structworkshop.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.library.CommandStrip;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 一个 piece 的调色板预处理：每一项要不要跳过、是不是空气、受不受完整度 / 老化 / 替换影响，
 * 以及「模板某一格最后该放成什么」（设计 5.6 第 4 步）。放置（{@link Placer}）和事后清树（{@link RegrowthCleaner}）
 * 共用这一份判定，两边不会算出不同的结果。所有随机都由 (placementSeed, 模板格子序号, 用途) 算出。
 */
final class PaletteRules {
    final BlockState[] pal;
    private final boolean[] skip;
    private final boolean[] air;
    private final boolean[] integ;
    private final boolean[] ages;
    private final int[][] repl;
    private final Block[] replTo;
    private final List<StructureEntry.Replace> replace;
    private final long seed;
    private final float integrity;
    private final float aging;
    private final boolean protect;
    private final WaterlogMode waterlog;

    PaletteRules(SwTemplate t, PieceData d) {
        StructureEntry.BlockRules rules = d.blocks();
        this.pal = t.palette(d.rotation(), d.mirror());
        this.seed = d.seed();
        this.integrity = rules.integrity();
        this.aging = rules.aging();
        this.protect = rules.protectBlockEntities();
        this.waterlog = rules.waterlog();
        int n = pal.length;
        skip = new boolean[n];
        air = new boolean[n];
        integ = new boolean[n];
        ages = new boolean[n];
        repl = new int[n][];
        List<Predicate<BlockState>> ignore = new ArrayList<>();
        for (String s : rules.ignore()) {
            ignore.add(Placer.matcher(s));
        }
        List<Predicate<BlockState>> only = new ArrayList<>();
        for (String s : rules.integrityOnly()) {
            only.add(Placer.matcher(s));
        }
        replace = rules.replace();
        List<Predicate<BlockState>> replFrom = new ArrayList<>();
        replTo = new Block[replace.size()];
        boolean strip = CommandStrip.enabled();
        for (int i = 0; i < replace.size(); i++) {
            replTo[i] = BuiltInRegistries.BLOCK.get(replace.get(i).to());
            // 校验会拦下这种规则，这里再挡一次：旧条目、配置后来才打开的，不能借替换放出命令方块
            if (strip && CommandStrip.isCommandBlockId(BuiltInRegistries.BLOCK.getKey(replTo[i]).toString())) {
                replFrom.add(s -> false);
            } else {
                replFrom.add(Placer.matcher(replace.get(i).from()));
            }
        }
        for (int i = 0; i < n; i++) {
            BlockState raw = t.state(i);
            skip[i] = i == SwTemplate.VOID || t.missing(i) || raw.is(Blocks.STRUCTURE_VOID) || anyMatch(ignore, raw);
            air[i] = raw.isAir();
            integ[i] = only.isEmpty() || anyMatch(only, raw);
            ages[i] = AgingTable.ages(pal[i]);
            List<Integer> hits = null;
            for (int r = 0; r < replFrom.size(); r++) {
                if (replFrom.get(r).test(raw)) {
                    if (hits == null) {
                        hits = new ArrayList<>(1);
                    }
                    hits.add(r);
                }
            }
            if (hits != null) {
                repl[i] = hits.stream().mapToInt(Integer::intValue).toArray();
            }
        }
    }

    /** 空位（structure_void）、缺失方块、忽略的方块：放置时原样跳过，世界里那一格是什么就是什么。 */
    boolean skip(int idx) {
        return skip[idx];
    }

    boolean air(int idx) {
        return air[idx];
    }

    /**
     * 非空气格最后放成什么（含水另算，见 {@link #waterlogged}）。完整度把这一格「拿掉」时返回 null。
     *
     * @param lin         模板里的线性序号（随机用它）
     * @param hasBlockEnt 模板这一格带方块实体（保护方块实体时不受完整度影响）
     */
    @Nullable
    BlockState resolve(int lin, int idx, boolean hasBlockEnt) {
        if (integrity < 1f && integ[idx] && !(protect && hasBlockEnt)
                && Mix.unit(Mix.mix(seed, lin, Mix.C_INTEG)) >= integrity) {
            return null;
        }
        BlockState st = pal[idx];
        if (aging > 0f && ages[idx] && Mix.unit(Mix.mix(seed, lin, Mix.C_AGE)) < aging) {
            BlockState aged = AgingTable.age(st, Mix.mix(seed, lin, Mix.C_AGE_KIND));
            if (aged != null) {
                st = aged;
            }
        }
        int[] rr = repl[idx];
        if (rr != null) {
            for (int r : rr) {
                if (Mix.unit(Mix.mix(seed, lin, Mix.C_REPL + r)) < replace.get(r).chance()) {
                    st = replTo[r].withPropertiesOf(st);
                    break;
                }
            }
        }
        return st;
    }

    /** 含水：auto 按「原位是不是水源」，dry 一律不含水，template 照模板。 */
    BlockState waterlogged(BlockState st, BlockState cur) {
        if (st.hasProperty(BlockStateProperties.WATERLOGGED)) {
            if (waterlog == WaterlogMode.AUTO) {
                FluidState f = cur.getFluidState();
                return st.setValue(BlockStateProperties.WATERLOGGED, f.getType() == Fluids.WATER && f.isSource());
            }
            if (waterlog == WaterlogMode.DRY) {
                return st.setValue(BlockStateProperties.WATERLOGGED, false);
            }
        }
        return st;
    }

    private static boolean anyMatch(List<Predicate<BlockState>> list, BlockState s) {
        for (Predicate<BlockState> p : list) {
            if (p.test(s)) {
                return true;
            }
        }
        return false;
    }
}
