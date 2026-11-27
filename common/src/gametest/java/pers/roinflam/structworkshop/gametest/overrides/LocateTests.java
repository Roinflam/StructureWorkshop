package pers.roinflam.structworkshop.gametest.overrides;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.overrides.NativeLocate;

/** 分 tick、有时限的结构搜索（/locate structure 接管、/sw native locate）。 */
public final class LocateTests {
    private static final String EMPTY = "empty";

    private LocateTests() {
    }

    // 拆成一步一个候选以后，搜到的和原版一口气搜到的必须是同一处
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void splitSearchMatchesVanilla(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<HolderSet<Structure>> sets = new ArrayList<>();
        sets.add(HolderSet.direct(reg.getHolderOrThrow(key("mineshaft"))));
        sets.add(HolderSet.direct(reg.getHolderOrThrow(key("stronghold"))));
        reg.getTag(StructureTags.VILLAGE).ifPresent(sets::add);
        // 测试服主世界各加载器不一样（Forge 是普通地形，别的是超平坦），只搜这个世界生成得出来的
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        sets.removeIf(set -> set.stream().allMatch(h -> state.getPlacementsForStructure(h).isEmpty()));
        // 原版测试服（Fabric、NeoForge）建世界时关了结构生成：哪儿都起不了结构，两边都会把半径内的候选区块
        // 一个个生成到结构起点那一步，几千个区块，测试服内存撑不住。这种世界不比，比对留给 Forge 的普通地形世界
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            helper.succeed();
            return;
        }
        check(!sets.isEmpty(), "测试世界里一种可搜的结构都没有");
        BlockPos[] from = {new BlockPos(30000, 64, -20000), new BlockPos(-41000, 64, 17000)};
        for (HolderSet<Structure> set : sets) {
            for (BlockPos p : from) {
                NativeLocate.Search s = new NativeLocate.Search(level, set, p, NativeLocate.RADIUS, false);
                int steps = 0;
                // 截止时间早已过去，逼它每看一个候选就停下再接着搜
                while (!s.step(Long.MIN_VALUE)) {
                    steps++;
                    check(steps < 5_000_000, "搜不完：" + set);
                }
                Pair<BlockPos, Holder<Structure>> mine = s.result();
                Pair<BlockPos, Holder<Structure>> vanilla = level.getChunkSource().getGenerator()
                        .findNearestMapStructure(level, set, p, NativeLocate.RADIUS, false);
                check(vanilla != null, "原版在测试世界里应能找到：" + set);
                check(mine != null && mine.getFirst().equals(vanilla.getFirst())
                                && Objects.equals(mine.getSecond().unwrapKey(), vanilla.getSecond().unwrapKey()),
                        "和原版结果不同：" + set + " 从 " + p + "：" + (mine == null ? null : mine.getFirst())
                                + " / " + vanilla.getFirst());
            }
        }
        helper.succeed();
    }

    // 时限到了就停下，回超时提示和换位置的建议；正在搜时再发命令回「正忙」。两段放在一个用例里，免得并行的用例互相占着
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void locateCommandTimesOutAndBusy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CommandDispatcher<CommandSourceStack> d = level.getServer().getCommands().getDispatcher();
        Sink sink = new Sink();
        CommandSourceStack src = new CommandSourceStack(sink, new Vec3(52000.5, 80, -38000.5), Vec2.ZERO, level, 4,
                "locatetest", Component.literal("locatetest"), level.getServer(), null);
        check(!NativeLocate.busy(), "开测时已经有一次搜索在跑");
        // 原版测试服的超平坦世界没有林地府邸的落点，命令会直接回「找不到」，换成要塞（任何世界都有落点）
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        String target = level.getChunkSource().getGeneratorState()
                .getPlacementsForStructure(structures.getHolderOrThrow(key("mansion"))).isEmpty()
                ? "minecraft:stronghold" : "minecraft:mansion";
        // 时限 1 纳秒、命令里只看一个候选：看完就超时
        NativeLocate.limitOverride = 1L;
        NativeLocate.firstSliceOverride = 0L;
        int ret;
        try {
            ret = d.execute("locate structure " + target, src);
        } catch (Exception e) {
            throw new GameTestAssertException("命令出错：" + e);
        } finally {
            NativeLocate.limitOverride = null;
            NativeLocate.firstSliceOverride = null;
        }
        check(ret == 0, "超时应返回 0：" + ret);
        check(!NativeLocate.busy(), "超时后不应还在搜");
        check(sink.lines.size() == 2, "超时应回两行：" + sink.lines);
        check(hasKey(sink.lines.get(0), "structworkshop.native.locate.timeout")
                || hasKey(sink.lines.get(0), "structworkshop.native.locate.timeout_early"), "第一行应是超时");
        check(hasKey(sink.lines.get(1), "structworkshop.native.locate.timeout_hint"), "第二行应是提示");

        // 先放一次分到后面 tick 里的搜索（要塞只有有限个落点，一定搜得完），这时再发命令回正忙
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        boolean[] done = {false};
        NativeLocate.firstSliceOverride = 0L;
        NativeLocate.Start s;
        try {
            s = NativeLocate.search(level, HolderSet.direct(reg.getHolderOrThrow(key("stronghold"))),
                    new BlockPos(-52000, 64, 38000), 0L, (hit, timedOut, covered, took) -> done[0] = true);
        } finally {
            NativeLocate.firstSliceOverride = null;
        }
        check(s == NativeLocate.Start.PENDING, "只看一个候选时应转到之后的 tick：" + s);
        Sink other = new Sink();
        int ret2;
        try {
            ret2 = d.execute("locate structure " + target, src.withSource(other));
        } catch (Exception e) {
            throw new GameTestAssertException("第二次命令出错：" + e);
        }
        check(ret2 == 0 && other.lines.size() == 1
                && hasKey(other.lines.get(0), "structworkshop.native.locate.busy"), "应回正忙：" + other.lines);
        helper.succeedWhen(() -> check(done[0] && !NativeLocate.busy(), "分 tick 的那次还没搜完"));
    }

    private static ResourceKey<Structure> key(String path) {
        return ResourceKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath("minecraft", path));
    }

    private static boolean hasKey(Component c, String key) {
        if (c.getContents() instanceof TranslatableContents t) {
            if (t.getKey().equals(key)) {
                return true;
            }
            for (Object a : t.getArgs()) {
                if (a instanceof Component ac && hasKey(ac, key)) {
                    return true;
                }
            }
        }
        for (Component s : c.getSiblings()) {
            if (hasKey(s, key)) {
                return true;
            }
        }
        return false;
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    static final class Sink implements CommandSource {
        final List<Component> lines = new ArrayList<>();

        @Override
        public void sendSystemMessage(Component c) {
            lines.add(c);
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }
}
