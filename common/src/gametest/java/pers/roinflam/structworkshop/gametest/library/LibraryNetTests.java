package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.Teleports;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.LocateStatus;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.data.PickMode;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.data.TemplatePurpose;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.library.SaveService;
import pers.roinflam.structworkshop.library.ServerNetHandlerImpl;
import pers.roinflam.structworkshop.library.SwCommands;
import pers.roinflam.structworkshop.library.Transfers;
import pers.roinflam.structworkshop.library.VanillaLocateBridge;
import pers.roinflam.structworkshop.net.c2s.C2SBatchEdit;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SEntryAction;
import pers.roinflam.structworkshop.net.c2s.C2SEntryEdit;
import pers.roinflam.structworkshop.net.c2s.C2SEntryRequest;
import pers.roinflam.structworkshop.net.c2s.C2SEstimate;
import pers.roinflam.structworkshop.net.c2s.C2SListRequest;
import pers.roinflam.structworkshop.net.c2s.C2SLocate;
import pers.roinflam.structworkshop.net.c2s.C2SLookup;
import pers.roinflam.structworkshop.net.c2s.C2SPanel;
import pers.roinflam.structworkshop.net.c2s.C2SSaveRequest;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;
import pers.roinflam.structworkshop.net.c2s.C2SSetPoint;
import pers.roinflam.structworkshop.net.c2s.C2STemplateRequest;
import pers.roinflam.structworkshop.net.c2s.C2STestPlace;
import pers.roinflam.structworkshop.net.c2s.C2SUndo;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CEntryDetail;
import pers.roinflam.structworkshop.net.s2c.S2CHello;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryList;
import pers.roinflam.structworkshop.net.s2c.S2CLocateResult;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;
import pers.roinflam.structworkshop.net.s2c.S2CToast;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;

/**
 * 命令解析、权限节点的默认判定、权限位刷新、网络处理（无权限回 DENIED 且不改状态、限流、连接不可写时不发片）、
 * 分片上传的大补丁。
 */
public final class LibraryNetTests {
    private static final String EMPTY = "empty";

    private LibraryNetTests() {
    }

    private static void op(ServerPlayer p, int level) {
        p.server.getPlayerList().getOps().add(new ServerOpListEntry(p.getGameProfile(), level, false));
    }

    private static void deop(ServerPlayer p) {
        p.server.getPlayerList().getOps().remove(p.getGameProfile());
    }

    /** 原版 /locate 接管后挑最近一处：不按列表顺序、跳过空的和没搜成的、一样近时已生成的优先。 */
    @GameTest(template = EMPTY)
    public static void vanillaLocatePicksNearest(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LocateHit far = new LocateHit(new BlockPos(500, 64, 0), 500, true);
            LocateHit near = new LocateHit(new BlockPos(0, 64, 120), 120, false);
            LocateHit mid = new LocateHit(new BlockPos(300, 64, 0), 300, true);
            LocateHit tieDone = new LocateHit(new BlockPos(0, 64, -120), 120, true);
            check(VanillaLocateBridge.nearest(List.of()) == null, "没有结构时应该是 null");
            check(VanillaLocateBridge.nearest(Arrays.asList(List.of(), null, List.of())) == null,
                    "都没找到时应该是 null");
            VanillaLocateBridge.Pick p1 = VanillaLocateBridge.nearest(Arrays.asList(List.of(far), null,
                    List.of(mid, near)));
            check(p1 != null && p1.index() == 2 && p1.hit() == near, "应该挑第 3 个结构里没排在前面的那处：" + p1);
            VanillaLocateBridge.Pick p2 = VanillaLocateBridge.nearest(List.of(List.of(near), List.of(tieDone)));
            check(p2 != null && p2.index() == 1 && p2.hit() == tieDone, "一样近时应该挑已生成的：" + p2);
            VanillaLocateBridge.Pick p3 = VanillaLocateBridge.nearest(List.of(List.of(tieDone), List.of(near)));
            check(p3 != null && p3.index() == 0, "一样近时前面已生成的不该被后面预测的换掉：" + p3);
            // 后面的结构按当前最近距离剪半径：没找到用默认，找到了加长 + 宽 + 32，不超过默认
            check(VanillaLocateBridge.searchRadius(-1, new Vec3i(9, 5, 9)) == 6400, "还没找到时应该用默认半径");
            check(VanillaLocateBridge.searchRadius(300, new Vec3i(20, 5, 40)) == 392, "剪枝半径不对");
            check(VanillaLocateBridge.searchRadius(6390, new Vec3i(20, 5, 40)) == 6400, "剪枝半径不该超过默认");
            check(VanillaLocateBridge.searchRadius(Integer.MAX_VALUE, new Vec3i(20, 5, 40)) == 6400, "大距离不该溢出");
            // 存完没带实体的提示：先删再存，命令名用注册时装上的短名，名字和 ID 不同时带上名字
            String alias = SwConfig.COMMAND_ALIAS.get().trim();
            String cmd = "/" + (alias.isEmpty() ? "structworkshop" : alias);
            check(cmd.equals("/" + SwCommands.shortRoot()), "注册时记下的短命令名不对：" + SwCommands.shortRoot());
            String[] a = SwCommands.saveAgainHint("hut", "hut");
            check(a[0].equals(cmd + " delete hut") && a[1].equals(cmd + " save hut entities all_non_player"),
                    "重存提示不对：" + Arrays.toString(a));
            String[] b = SwCommands.saveAgainHint("hut", "海边 小屋");
            check(b[1].equals(cmd + " save hut entities all_non_player 海边 小屋"),
                    "名字和 ID 不同时重存要带名字：" + Arrays.toString(b));
            CommandDispatcher<CommandSourceStack> d = helper.getLevel().getServer().getCommands().getDispatcher();
            CommandSourceStack src = helper.getLevel().getServer().createCommandSourceStack();
            for (String c : new String[]{a[0], a[1], b[1]}) {
                ParseResults<CommandSourceStack> pr = d.parse(c.substring(1), src);
                check(!pr.getReader().canRead() && pr.getContext().getLastChild().getCommand() != null,
                        "提示里的命令解析不了：" + c);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void commandsParse(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            CommandDispatcher<CommandSourceStack> d = server.getCommands().getDispatcher();
            CommandSourceStack src = server.createCommandSourceStack();
            String alias = SwConfig.COMMAND_ALIAS.get();
            for (String cmd : List.of("enable *", "enable category:村落", "enable category:\"村落 小屋\" hut",
                    "save s1 海边 小屋", "save s1 entities all_non_player 海边 小屋", "save s1 entities decor",
                    "list 小屋", "list", "sel expand 5 vert", "set hut placement.spacing 40",
                    "set hut where.biomes add #minecraft:is_beach", "trash purge", "cache prune 30",
                    "place hut ~ ~ ~ clockwise_90 front_back force", "locate hut 3000 verify", "export hut schem",
                    "import 小屋 v2.schem", "panel save", "debug generate hut 3")) {
                for (String root : List.of("structworkshop", alias)) {
                    String full = root + " " + cmd;
                    ParseResults<CommandSourceStack> pr = d.parse(full, src);
                    check(!pr.getReader().canRead() && pr.getExceptions().isEmpty(), "解析失败：/" + full + " "
                            + pr.getExceptions());
                    check(pr.getContext().getLastChild().getCommand() != null, "解析到的节点不能执行：/" + full);
                }
            }
            // entities 开关后面的名字照样整段收进 name
            var named = d.parse("structworkshop save s1 entities named_or_leashed 海边 小屋", src).getContext().getLastChild();
            check("海边 小屋".equals(named.getArguments().get("name").getResult()), "entities 开关后的名字没收全");
            check(d.parse("structworkshop save s1 entities everything", src).getReader().canRead(),
                    "entities 只认四档");
            // 原版 /locate structure 被接管后，承载结构和普通结构都还能解析、能执行
            for (String cmd : List.of("locate structure structworkshop:late", "locate structure structworkshop:normal",
                    "locate structure minecraft:village_plains", "locate structure #minecraft:village")) {
                ParseResults<CommandSourceStack> pr = d.parse(cmd, src);
                check(!pr.getReader().canRead() && pr.getExceptions().isEmpty()
                        && pr.getContext().getLastChild().getCommand() != null, "解析失败：/" + cmd);
            }
            // 定位结果里点坐标填的传送命令
            for (String cmd : List.of(Teleports.command(Level.OVERWORLD, -1520, "~", 176),
                    Teleports.command(Level.NETHER, 12, "64", -30))) {
                ParseResults<CommandSourceStack> pr = d.parse(cmd.substring(1), src);
                check(!pr.getReader().canRead() && pr.getExceptions().isEmpty()
                        && pr.getContext().getLastChild().getCommand() != null, "传送命令解析失败：" + cmd);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void defaultPermissions(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            ServerPlayer p = LbKit.player(helper);
            boolean old = SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get();
            try {
                check(SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.getDefault(),
                        "单人房主免作弊默认应该开着");
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(false);
                check(SwPermissions.bits(p) == 0, "没 OP 的玩家什么都不该有");
                op(p, 2);
                check(SwPermissions.has(p, Perm.VIEW) && SwPermissions.has(p, Perm.EDIT)
                        && SwPermissions.has(p, Perm.PLACE) && !SwPermissions.has(p, Perm.ADMIN),
                        "OP 2 级应有 view / edit / place、没有 admin");
                op(p, 3);
                check(SwPermissions.bits(p) == 15, "OP 3 级应四项都有");
                deop(p);
                // 单人房主开关：测试服里谁都不是房主，开了也不该放行别人
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(true);
                check(!p.server.isSingleplayerOwner(p.getGameProfile()) && SwPermissions.bits(p) == 0,
                        "开关只放行单人房主");
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(false);
                check(SwPermissions.bits(p) == 0, "关着开关时 0 级玩家什么都不该有");
                check(SwPermissions.has(helper.getLevel().getServer().createCommandSourceStack(), Perm.ADMIN),
                        "控制台按等级判断，应有 admin");
            } finally {
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(old);
                deop(p);
                LbKit.removePlayer(p);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void permissionBitsRefresh(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            try {
                env.lib().subs().login(p);
                check(env.out().last(S2CHello.class).permBits() == 0, "登录时权限位应为 0");
                env.out().clear();
                // 直接改 ops 表（不发事件，和局域网开作弊、权限插件改节点一样）：靠每 40 tick 的比对发现
                op(p, 2);
                for (int t = 1; t <= 40; t++) {
                    env.lib().subs().tick(t);
                }
                List<S2CHello> hellos = env.out().of(S2CHello.class);
                check(!hellos.isEmpty() && (hellos.get(hellos.size() - 1).permBits() & Perm.VIEW.bit()) != 0,
                        "OP 之后 40 tick 内应重发 S2CHello 且带 view");
                env.lib().subs().setOpen(p, true);
                env.out().clear();
                env.lib().ops().setEnabled("hut", false, "T");
                env.lib().store().publish();
                check(!env.out().of(S2CLibraryChanged.class).isEmpty(), "有 view 时应收到变更推送");

                // 事件路径：记下来，下一 tick 再算
                deop(p);
                env.lib().subs().markDirty(p.getUUID());
                env.out().clear();
                env.lib().subs().tick(41);
                check(env.out().last(S2CHello.class).permBits() == 0, "失去权限后应重发权限位 0");
                check(!env.lib().subs().subscribed(p.getUUID()), "失去 view 应退订");
                env.out().clear();
                env.lib().ops().setEnabled("hut", true, "T");
                env.lib().store().publish();
                check(env.out().of(S2CLibraryChanged.class).isEmpty(), "失去 view 后不该再收到变更推送");
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void deniedWithoutPermission(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            try {
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                long version = env.lib().store().version();
                int rev = env.lib().store().entry("hut").revision();
                String hash = env.lib().store().get("hut").fileHash();
                LbKit.Rec out = env.out();
                BlockPos pos = p.blockPosition();

                h.handle(p, new C2SSetPoint(0, pos, PickMode.FEET));
                check(out.last(S2CToast.class) != null && env.lib().selections().get(p.getUUID()) == null,
                        "设点：无权限应只提示、不设选区");
                h.handle(p, new C2SSelectionOp(SelOp.EXPAND, Direction.UP, 1));
                check(env.lib().selections().get(p.getUUID()) == null, "伸缩：无权限不该有选区");
                h.handle(p, new C2SPanel(true));
                check(!env.lib().subs().subscribed(p.getUUID()), "无 view 不该订阅");

                h.handle(p, new C2SListRequest(1));
                deniedFailed(out, 1);
                h.handle(p, new C2SEntryRequest(2, "hut"));
                deniedFailed(out, 2);
                h.handle(p, new C2SEntryEdit(3, "hut", rev, false, "{\"placement.spacing\": 40}", 0));
                check(out.last(S2CEditResult.class).status() == EditStatus.DENIED, "修改应回 DENIED");
                h.handle(p, new C2SEntryAction(4, EntryAction.DELETE, List.of("hut"), ""));
                check(out.last(S2CEditResult.class).status() == EditStatus.DENIED, "删除应回 DENIED");
                h.handle(p, new C2SEntryAction(5, EntryAction.PURGE, List.of(), ""));
                check(out.last(S2CEditResult.class).status() == EditStatus.DENIED, "彻底删除应回 DENIED");
                h.handle(p, new C2SBatchEdit(6, List.of("hut"), "{\"enabled\": false}"));
                check(out.last(S2CEditResult.class).status() == EditStatus.DENIED, "批量修改应回 DENIED");
                h.handle(p, new C2SSaveRequest(7, SaveService.commandForm("x", "x")));
                check(out.last(S2CSaveResult.class).status() == SaveStatus.DENIED, "保存应回 DENIED");
                h.handle(p, new C2STemplateRequest(8, "hut", hash, TemplatePurpose.PREVIEW));
                deniedFailed(out, 8);
                h.handle(p, new C2STestPlace(9, "hut", rev, null, pos, null, null, PlaceMode.FORCE, true));
                check(out.last(S2CPlaceResult.class).outcome().status() == PlaceStatus.DENIED, "试放应回 DENIED");
                h.handle(p, new C2SUndo(10));
                check(out.last(S2CPlaceResult.class).outcome().status() == PlaceStatus.DENIED, "撤销应回 DENIED");
                h.handle(p, new C2SLocate(11, "hut", 1000, false));
                check(out.last(S2CLocateResult.class).status() == LocateStatus.DENIED, "定位应回 DENIED");
                h.handle(p, new C2SEstimate(12, "hut", rev, null, 2048, false));
                deniedFailed(out, 12);
                h.handle(p, new C2SLookup(13, LookupKind.TRASH));
                deniedFailed(out, 13);
                h.handle(p, new C2SUploadBegin(14, 1, UploadKind.EDIT, "p.json", 10, "0".repeat(40)));
                deniedFailed(out, 14);
                h.handle(p, new C2SUploadPart(1, 0, new byte[10]));
                h.handle(p, new C2SCancel(99));

                check(env.lib().store().version() == version && env.lib().store().entry("hut").revision() == rev
                        && env.lib().store().entry("hut").enabled() && env.lib().trash().listNow().isEmpty(),
                        "无权限的请求不该改动任何状态");
                check(env.lib().transfers().queued(p.getUUID()) == 0, "无权限不该排传输");
                check(env.lib().transfers().takeText(p.getUUID(), 1) == null, "无权限不该收上传");
            } finally {
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 只有 place 没有 edit：带草稿的试放回 DENIED，按已存参数的照常往下走（这里远到回 TOO_FAR）。 */
    @GameTest(template = EMPTY)
    public static void testPlaceDraftNeedsEdit(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            op(p, 2);
            int oldEdit = SwConfig.PERM_EDIT.get();
            boolean oldOwner = SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get();
            try {
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(false);
                SwConfig.PERM_EDIT.set(3);
                check(SwPermissions.has(p, Perm.PLACE) && !SwPermissions.has(p, Perm.EDIT), "应该只有 place 没有 edit");
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                LbKit.Rec out = env.out();
                int rev = env.lib().store().entry("hut").revision();
                BlockPos far = p.blockPosition().offset(100000, 0, 0);
                h.handle(p, new C2STestPlace(1, "hut", rev, "{\"blocks.integrity\": 0.5}", far, null, null,
                        PlaceMode.FORCE, true));
                S2CPlaceResult r1 = out.last(S2CPlaceResult.class);
                check(r1 != null && r1.reqId() == 1 && r1.outcome().status() == PlaceStatus.DENIED,
                        "没 edit 带草稿试放应回 DENIED：" + r1);
                h.handle(p, new C2STestPlace(2, "hut", rev, "not json", far, null, null, PlaceMode.FORCE, true));
                S2CPlaceResult r2 = out.last(S2CPlaceResult.class);
                check(r2.reqId() == 2 && r2.outcome().status() == PlaceStatus.DENIED, "解析不了的草稿也算改动：" + r2);
                h.handle(p, new C2STestPlace(3, "hut", rev, "{}", far, null, null, PlaceMode.FORCE, true));
                S2CPlaceResult r3 = out.last(S2CPlaceResult.class);
                check(r3.reqId() == 3 && r3.outcome().status() == PlaceStatus.TOO_FAR, "空草稿不需要 edit：" + r3);

                SwConfig.PERM_EDIT.set(oldEdit);
                h.handle(p, new C2STestPlace(4, "hut", rev, "{\"blocks.integrity\": 0.5}", far, null, null,
                        PlaceMode.FORCE, true));
                S2CPlaceResult r4 = out.last(S2CPlaceResult.class);
                check(r4.reqId() == 4 && r4.outcome().status() == PlaceStatus.TOO_FAR, "有 edit 时草稿照旧：" + r4);
            } finally {
                SwConfig.PERM_EDIT.set(oldEdit);
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(oldOwner);
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    private static void deniedFailed(LbKit.Rec out, int reqId) {
        S2CRequestFailed f = out.last(S2CRequestFailed.class);
        check(f.reqId() == reqId && f.error() == ReqError.DENIED, "请求 " + reqId + " 应回 DENIED：" + f);
    }

    @GameTest(template = EMPTY)
    public static void rateLimitAnswersBusy(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            op(p, 2);
            try {
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                for (int i = 1; i <= 90; i++) {
                    h.handle(p, new C2SListRequest(i));
                }
                long busy = env.out().of(S2CRequestFailed.class).stream().filter(f -> f.error() == ReqError.BUSY).count();
                long ok = env.out().of(S2CLibraryList.class).size();
                check(busy >= 1 && ok >= 60 && ok + busy == 90, "限流应在突发 60 个之后回 BUSY：ok " + ok + " busy " + busy);
                // 正常请求：详情
                h.resetLimits(p.getUUID());
                h.handle(p, new C2SEntryRequest(500, "nope"));
                check(env.out().last(S2CRequestFailed.class).reqId() == 500, "找不到的结构应回失败而不是不回");
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void transferWaitsForWritableConnection(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            try {
                boolean[] writable = {false};
                Transfers tr = env.lib().transfers();
                tr.setWritable(x -> writable[0]);
                byte[] data = new byte[200_000];
                for (int i = 0; i < data.length; i++) {
                    data[i] = (byte) (i * 31);
                }
                tr.enqueue(p, 7, "0123456789abcdef", TransferKind.TEMPLATE, "a.swt", data, new Vec3i(3, 3, 3));
                tr.pump(p);
                check(env.out().of(S2CTransferBegin.class).isEmpty() && env.out().of(S2CTransferPart.class).isEmpty(),
                        "连接不可写时这一 tick 一片都不该发");
                writable[0] = true;
                tr.pump(p);
                int budget = SwConfig.NETWORK_PREVIEW_BYTES_PER_TICK.get();
                int firstTick = env.out().of(S2CTransferPart.class).stream().mapToInt(x -> x.data().length).sum();
                check(env.out().of(S2CTransferBegin.class).size() == 1 && firstTick > 0 && firstTick <= budget,
                        "可写时按预算发：" + firstTick);
                for (int i = 0; i < 100 && tr.queued(p.getUUID()) > 0; i++) {
                    tr.pump(p);
                }
                java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
                for (S2CTransferPart part : env.out().of(S2CTransferPart.class)) {
                    all.write(part.data());
                }
                S2CTransferBegin b = env.out().last(S2CTransferBegin.class);
                check(Arrays.equals(all.toByteArray(), data) && b.parts() == env.out().of(S2CTransferPart.class).size()
                        && b.totalBytes() == data.length, "分片拼回来应和原数据一样");
            } finally {
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void uploadedPatchApplies(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            op(p, 2);
            try {
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                String desc = "长".repeat(200);
                byte[] json = ("{\"meta.description\": \"" + desc + "\"}").getBytes(StandardCharsets.UTF_8);
                h.handle(p, new C2SUploadBegin(1, 5, UploadKind.EDIT, "patch.json", json.length, Transfers.sha1(json)));
                // 每片 100 字节，走多片拼接
                for (int i = 0, idx = 0; i < json.length; i += 100, idx++) {
                    h.handle(p, new C2SUploadPart(5, idx, Arrays.copyOfRange(json, i, Math.min(json.length, i + 100))));
                }
                int rev = env.lib().store().entry("hut").revision();
                h.handle(p, new C2SEntryEdit(2, "hut", rev, false, "", 5));
                S2CEditResult r = env.out().last(S2CEditResult.class);
                check(r.status() == EditStatus.OK && env.lib().store().entry("hut").meta().description().equals(desc),
                        "分片上传的补丁应能应用：" + r.status() + " " + r.errors());
                // 详情回包带整份 JSON
                h.handle(p, new C2SEntryRequest(3, "hut"));
                check(env.out().last(S2CEntryDetail.class).json().contains("长长长"), "详情应带最新 JSON");
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }
}
