package pers.roinflam.structworkshop.gametest.terrainfit;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;
import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.SubRule;
import pers.roinflam.structworkshop.service.OverridesApi;
import pers.roinflam.structworkshop.service.TerrainFitApi;
import pers.roinflam.structworkshop.terrainfit.FitHooks;
import pers.roinflam.structworkshop.terrainfit.FitReason;
import pers.roinflam.structworkshop.terrainfit.FitRules;
import pers.roinflam.structworkshop.terrainfit.TerrainFitConfig;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;
import pers.roinflam.structworkshop.terrainfit.TerrainFitSelfCheck;
import pers.roinflam.structworkshop.terrainfit.TerrainFitService;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/** 地形贴合的接入（DESIGN 19.11 第 12、16 条，外加 57 号包和 /sw terrain）。 */
public final class TerrainFitApiTests {
    private static final String EMPTY = "empty";
    private static final int SEA = 63;

    private TerrainFitApiTests() {
    }

    interface Body {
        void run() throws Exception;
    }

    static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        helper.succeed();
    }

    static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    // ---- 12 自存结构的放法规则

    @GameTest(template = EMPTY)
    public static void ownPlacementDecides(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            check(FitHooks.ownFit == FitHooks.REAL_OWN_FIT, "ownFit 应是真的实现，别的测试换了没换回");
            StructureEntry.TerrainRules auto = StructureEntry.TerrainRules.DEFAULT;
            StructureEntry.BlockRules blocks = StructureEntry.BlockRules.DEFAULT;
            StructureEntry.BlockRules fluids = new StructureEntry.BlockRules(PlaceAir.KEEP_FLUIDS, blocks.overwrite(),
                    blocks.integrity(), blocks.integrityOnly(), blocks.protectBlockEntities(), blocks.aging(),
                    blocks.waterlog(), blocks.ignore(), blocks.replace());
            StructureEntry.Foundation noFoundation = new StructureEntry.Foundation(FoundationMode.NONE,
                    auto.foundation().block(), auto.foundation().maxDepth());

            expectOwn(server, terrain(auto, auto.adapt(), auto.foundation(), TerrainFit.OFF), blocks,
                    FitReason.OWN_FIT_OFF);
            expectOwn(server, auto, fluids, FitReason.OWN_WATER);
            expectOwn(server, terrain(auto, TerrainAdjustment.BURY, noFoundation, TerrainFit.ON), blocks,
                    FitReason.OWN_BURY);
            expectOwn(server, terrain(auto, TerrainAdjustment.NONE, noFoundation, TerrainFit.ON), blocks,
                    FitReason.OWN_NO_BLEND);
            // 「自动垫平」= beard_thin + 地形材料地基
            check(auto.adapt() == TerrainAdjustment.BEARD_THIN && auto.foundation().mode() == FoundationMode.TERRAIN,
                    "默认地形规则应是自动垫平");
            expectOwn(server, auto, blocks, null);
            // 只关地基、融合还开着，照样补裙边
            expectOwn(server, terrain(auto, TerrainAdjustment.BEARD_THIN, noFoundation, TerrainFit.ON), blocks, null);
        });
    }

    private static StructureEntry.TerrainRules terrain(StructureEntry.TerrainRules base, TerrainAdjustment adapt,
                                                       StructureEntry.Foundation foundation, TerrainFit fit) {
        return new StructureEntry.TerrainRules(adapt, base.stage(), foundation, base.clear(), fit);
    }

    private static void expectOwn(MinecraftServer server, StructureEntry.TerrainRules terrain,
                                  StructureEntry.BlockRules blocks, @Nullable FitReason want) {
        PieceData data = new PieceData(SwIds.PIECE_VERSION, "t", "h", new Vec3i(12, 6, 12), new BlockPos(2, 70, 2),
                Rotation.NONE, Mirror.NONE, 0L, 1, terrain, blocks, StructureEntry.EntityRules.DEFAULT,
                StructureEntry.LootRules.DEFAULT);
        FitReason got = TerrainFitFeature.ownReason(data);
        check(got == want, "放法 " + terrain + " / " + blocks.air() + " 应是 " + want + "，实际 " + got);

        Structure late = server.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "late"));
        check(late != null, "找不到 structworkshop:late");
        StructureStart st = new StructureStart(late, new ChunkPos(0, 0), 0, new PiecesContainer(
                Arrays.asList(new WorkshopPiece(data, data.box()))));
        FitReason[] seen = {null};
        boolean[] called = {false};
        TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(st), defaults(server), new ChunkPos(0, 0),
                SEA, (box, groundTop) -> 0, (s, piece, skipped) -> {
                    called[0] = true;
                    seen[0] = skipped;
                }, null);
        check(called[0] && seen[0] == want, "collect 报的原因应是 " + want + "，实际 " + seen[0]);
        check(c.fits().size() == (want == null ? 1 : 0), "补不补和原因对不上：fits " + c.fits().size());
    }

    // ---- 16 defaultFor

    @GameTest(template = EMPTY)
    public static void defaultForIgnoresOverrides(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            TerrainFitApi api = new TerrainFitService((to, m) -> {
            }, List::of);
            expectDefault(api, server, BuiltinStructures.VILLAGE_PLAINS, true, FitReason.DEFAULT_ON);
            expectDefault(api, server, BuiltinStructures.STRONGHOLD, false, FitReason.BURY);
            expectDefault(api, server, BuiltinStructures.MINESHAFT, false, FitReason.UNDERGROUND_STEP);
            expectDefault(api, server, ResourceKey.create(Registries.STRUCTURE,
                    ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "late")), true, FitReason.OWN);
            expectDefault(api, server, ResourceKey.create(Registries.STRUCTURE,
                    ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "normal")), true, FitReason.OWN);

            OverridesApi old = SwServices.overrides();
            try {
                SwServices.setOverrides(fakeOverrides(BuiltinStructures.VILLAGE_PLAINS.location(), FitChoice.OFF));
                check(FitHooks.REAL_OVERRIDES.apply(BuiltinStructures.VILLAGE_PLAINS.location())
                        == FitHooks.Choice.OFF, "单设的桩应读 SwServices.overrides()");
                check(FitHooks.REAL_OVERRIDES.apply(BuiltinStructures.DESERT_PYRAMID.location())
                        == FitHooks.Choice.DEFAULT, "没单设的应是 DEFAULT");
                // 「跟随默认」显示的是默认结论，不看单设
                expectDefault(api, server, BuiltinStructures.VILLAGE_PLAINS, true, FitReason.DEFAULT_ON);
            } finally {
                SwServices.setOverrides(old);
            }
            check(SwServices.overrides().terrainFit(BuiltinStructures.VILLAGE_PLAINS.location()) != null,
                    "改动表的 terrainFit 不该返回 null");
        });
    }

    private static void expectDefault(TerrainFitApi api, MinecraftServer server, ResourceKey<Structure> key,
                                      boolean on, FitReason reason) {
        Holder<Structure> h = server.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        TerrainFitApi.FitDefault d = api.defaultFor(h);
        check(d.on() == on && d.reason() == reason.code(),
                key.location() + " 应是 (" + on + ", " + reason + ")，实际 (" + d.on() + ", " + d.reason() + ")");
    }

    // ---- 57 号包

    @GameTest(template = EMPTY)
    public static void setPacketChecksAdminAndPushes(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Rec out = new Rec();
            ServerPlayer sender = player(helper, "tfsender");
            ServerPlayer other = player(helper, "tfother");
            List<ServerPlayer> subs = new ArrayList<>(List.of(sender, other));
            TerrainFitService svc = new TerrainFitService(out, () -> List.copyOf(subs));
            boolean oldEnabled = TerrainFitService.enabledInConfig();
            boolean oldOwner = SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get();
            try {
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(false);
                svc.onSubscribe(sender);
                check(out.sent.size() == 1 && out.sent.get(0).to().equals(List.of(sender))
                        && out.sent.get(0).msg().equals(TerrainFitService.state()), "订阅时应只给本人发一次当前状态");
                out.sent.clear();

                svc.handleSet(sender, new C2STerrainFitSet((byte) 7, !oldEnabled));
                check(out.sent.isEmpty() && TerrainFitService.enabledInConfig() == oldEnabled, "未知的 what 应忽略");

                svc.handleSet(sender, new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, !oldEnabled));
                check(TerrainFitService.enabledInConfig() == oldEnabled, "没有 admin 不该改配置");
                check(out.sent.size() == 1 && out.sent.get(0).to().equals(List.of(sender))
                        && out.sent.get(0).msg().enabled() == oldEnabled, "没有 admin 应只给发送者回原状态：" + out.sent);
                out.sent.clear();

                server.getPlayerList().getOps().add(new ServerOpListEntry(sender.getGameProfile(), 4, false));
                svc.handleSet(sender, new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, oldEnabled));
                check(out.sent.size() == 1 && out.sent.get(0).to().equals(List.of(sender)),
                        "值没变时应只给发送者回一个：" + out.sent);
                out.sent.clear();

                svc.handleSet(sender, new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, !oldEnabled));
                check(TerrainFitService.enabledInConfig() == !oldEnabled, "有 admin 应改配置");
                FitRules rules = FitRules.current();
                check(rules != null && rules.enabled() == !oldEnabled, "改完应重建快照");
                check(out.sent.size() == 1 && out.sent.get(0).to().containsAll(List.of(sender, other))
                        && out.sent.get(0).msg().enabled() == !oldEnabled, "应给所有订阅者推一次新状态：" + out.sent);
                out.sent.clear();

                svc.pushIfChanged();
                check(out.sent.isEmpty(), "状态没变不该重推");

                subs.remove(sender);
                svc.handleSet(sender, new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, oldEnabled));
                check(out.sent.size() == 2 && out.sent.get(1).to().equals(List.of(sender)),
                        "发送者没订阅时也要单独回一个：" + out.sent);
            } finally {
                restoreEnabled(server, oldEnabled);
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(oldOwner);
                server.getPlayerList().getOps().remove(sender.getGameProfile());
                sender.discard();
                other.discard();
            }
        });
    }

    // ---- /sw terrain

    @GameTest(template = EMPTY)
    public static void terrainCommands(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            boolean oldEnabled = TerrainFitService.enabledInConfig();
            try {
                Sink sink = new Sink();
                CommandSourceStack src = source(helper, sink);

                check(!TerrainFitConfig.CUT_ENABLED.getDefault() && !TerrainFitConfig.CUT_DEFAULT,
                        "削高的配置默认应是关");
                exec(server, src, "sw terrain status");
                check(sink.lines.size() >= 6, "status 至少六行：" + sink.lines.size());
                boolean cutOn = TerrainFitConfig.CUT_ENABLED.get();
                check(sink.lines.stream().anyMatch(l -> hasKey(l, cutOn ? "terrainfit.cmd.status.cut_on"
                        : "terrainfit.cmd.status.cut_off")), "status 的削高那行应和配置一致");
                check(sink.lines.stream().anyMatch(l -> hasKey(l, "terrainfit.cmd.status.cut")), "status 应列出削了多少");
                check(hasKey(sink.lines.get(0), oldEnabled ? "terrainfit.cmd.status.enabled"
                        : "terrainfit.cmd.status.disabled"), "第一行应是总开关");
                // 测试服的主世界是普通地形，自检能过；换成不开装饰的超平坦时应列出原因
                TerrainFitSelfCheck.Result self = TerrainFitSelfCheck.result();
                if (self.available()) {
                    check(sink.lines.stream().anyMatch(l -> hasKey(l, "terrainfit.cmd.status.active")), "自检通过时应写已挂上");
                } else {
                    check(sink.lines.stream().anyMatch(l -> hasKey(l, "terrainfit.unavailable." + self.reasonCode())),
                            "应列出自检原因");
                }

                sink.lines.clear();
                exec(server, src, "sw terrain why minecraft:village_plains");
                check(hasKey(last(sink), oldEnabled ? "terrainfit.reason.default_on" : "terrainfit.reason.global_off"),
                        "平原村庄的结论不对");
                if (oldEnabled) {
                    check(sink.lines.stream().anyMatch(l -> hasKey(l, "terrainfit.cmd.why.step.10")),
                            "平原村庄应一路走到第 10 条");
                    check(sink.lines.stream().anyMatch(l -> hasKey(l, "terrainfit.cmd.why.cut_on")
                            || hasKey(l, "terrainfit.cmd.why.cut_off")), "管的结构应列出削高");
                }

                setEnabled(server, true);
                sink.lines.clear();
                exec(server, src, "sw terrain why minecraft:stronghold");
                check(hasKey(last(sink), "terrainfit.cmd.why.result_off") && hasKey(last(sink),
                        "terrainfit.reason.bury"), "要塞应停在第 8 条（埋入）");
                check(sink.lines.stream().noneMatch(l -> hasKey(l, "terrainfit.cmd.why.step.9")), "命中后不该再往下列");
                check(sink.lines.stream().noneMatch(l -> hasKey(l, "terrainfit.cmd.why.cut_on")
                        || hasKey(l, "terrainfit.cmd.why.cut_off")), "不管的结构不列削高");
                sink.lines.clear();
                exec(server, src, "sw terrain why structworkshop:late");
                check(hasKey(last(sink), "terrainfit.cmd.why.result_own"), "承载结构应交给自存结构的条目判");
                sink.lines.clear();
                exec(server, src, "sw terrain why structworkshop:no_such_structure");
                check(sink.lines.size() == 1 && hasKey(sink.lines.get(0), "terrainfit.cmd.why.unknown"),
                        "不存在的结构应报错：" + sink.lines);

                sink.lines.clear();
                exec(server, src, "sw terrain off");
                check(!TerrainFitService.enabledInConfig() && hasKey(last(sink), "terrainfit.cmd.turned_off"),
                        "off 应关掉总开关");
                FitRules rules = FitRules.current();
                check(rules != null && !rules.enabled(), "off 之后快照应是关的");
                sink.lines.clear();
                exec(server, src, "sw terrain off");
                check(hasKey(last(sink), "terrainfit.cmd.already_off"), "重复 off 应提示已关闭");
                sink.lines.clear();
                exec(server, src, "sw terrain why minecraft:village_plains");
                check(hasKey(last(sink), "terrainfit.reason.global_off"), "总开关关了应停在第 1 条");

                sink.lines.clear();
                exec(server, src, "sw terrain here");
                check(!sink.lines.isEmpty() && hasKey(sink.lines.get(0), "terrainfit.cmd.here.header"),
                        "here 第一行应是区块标题：" + sink.lines);
                check(hasKey(last(sink), "terrainfit.cmd.here.nothing") || hasKey(last(sink),
                        "terrainfit.cmd.here.columns") || hasKey(last(sink), "terrainfit.cmd.here.unknown"),
                        "here 最后一行应是补了多少列");

                sink.lines.clear();
                exec(server, src, "sw terrain on");
                check(TerrainFitService.enabledInConfig() && hasKey(last(sink), "terrainfit.cmd.turned_on"),
                        "on 应打开总开关");
            } finally {
                restoreEnabled(server, oldEnabled);
            }
        });
    }

    // ---- 工具

    record Sent(List<ServerPlayer> to, S2CTerrainFitState msg) {
    }

    static final class Rec implements TerrainFitService.Out {
        final List<Sent> sent = new ArrayList<>();

        @Override
        public void send(java.util.Collection<ServerPlayer> to, S2CTerrainFitState msg) {
            sent.add(new Sent(List.copyOf(to), msg));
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

    private static CommandSourceStack source(GameTestHelper helper, Sink sink) {
        ServerLevel level = helper.getLevel();
        Vec3 pos = Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO));
        return new CommandSourceStack(sink, pos, Vec2.ZERO, level, 4, "tftest", Component.literal("tftest"),
                level.getServer(), null);
    }

    private static void exec(MinecraftServer server, CommandSourceStack src, String cmd) throws Exception {
        server.getCommands().getDispatcher().execute(cmd, src);
    }

    private static Component last(Sink sink) {
        check(!sink.lines.isEmpty(), "命令没有任何回复");
        return sink.lines.get(sink.lines.size() - 1);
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

    private static void setEnabled(MinecraftServer server, boolean on) {
        TerrainFitConfig.ENABLED.set(on);
        FitRules.rebuild(server);
    }

    private static void restoreEnabled(MinecraftServer server, boolean on) {
        if (TerrainFitService.enabledInConfig() != on) {
            TerrainFitConfig.ENABLED.set(on);
            SwConfig.SPEC.save();
        }
        FitRules.rebuild(server);
    }

    private static FitRules defaults(MinecraftServer server) {
        return FitRules.build(server.registryAccess(), FitRules.Settings.defaults(), w -> {
        });
    }

    // 不进玩家列表：placeNewPlayer 会碰到 Forge 给连接打的通道标记，没有通道直接空指针
    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), name),
                ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false));
        return p;
    }

    private static OverridesApi fakeOverrides(ResourceLocation id, FitChoice choice) {
        OverridesApi base = OverridesApi.NOOP;
        return new OverridesApi() {
            @Override
            public FitChoice terrainFit(ResourceLocation structureId) {
                return structureId.equals(id) ? choice : FitChoice.DEFAULT;
            }

            @Override
            public OverridesSnapshot snapshot() {
                return base.snapshot();
            }

            @Override
            public float setScale(ResourceLocation setId) {
                return base.setScale(setId);
            }

            @Override
            public float ownScale(float entryScale) {
                return base.ownScale(entryScale);
            }

            @Override
            public boolean ringsScaled() {
                return base.ringsScaled();
            }

            @Override
            public @Nullable SubRule substituteRule(Holder<Structure> carrier) {
                return base.substituteRule(carrier);
            }

            @Override
            public EditResult submit(ServerPlayer by, NativeKind kind, ResourceLocation id2, long baseRev,
                                     boolean force, JsonObject changes) {
                return base.submit(by, kind, id2, baseRev, force, changes);
            }

            @Override
            public EditResult submitInternal(NativeKind kind, ResourceLocation id2, JsonObject changes) {
                return base.submitInternal(kind, id2, changes);
            }
        };
    }
}
