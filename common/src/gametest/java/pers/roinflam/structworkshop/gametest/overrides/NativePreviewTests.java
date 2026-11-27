package pers.roinflam.structworkshop.gametest.overrides;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import pers.roinflam.structworkshop.overrides.content.NativePreview;
import pers.roinflam.structworkshop.overrides.content.NativePreview.Limits;
import pers.roinflam.structworkshop.overrides.content.NativePreview.Result;
import pers.roinflam.structworkshop.overrides.content.NativePreview.Status;
import pers.roinflam.structworkshop.overrides.content.NativePreviewService;

/** 设计 17.19：游戏内结构现算预览。 */
public final class NativePreviewTests {
    private static final String EMPTY = "empty";

    private NativePreviewTests() {
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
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

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static ResourceLocation mc(String path) {
        return ResourceLocation.fromNamespaceAndPath("minecraft", path);
    }

    private static String show(Result r) {
        return r.status() + " size=" + r.size() + " pieces=" + r.pieces() + " failed=" + r.failedPieces()
                + (r.template() != null ? " blocks=" + r.template().nonAirCount() : "");
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void villageComposes(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Result a = NativePreview.structure(server, mc("village_plains"), 0, Limits.DEFAULT);
            check(a.status() == Status.OK, "平原村庄应能合成预览：" + show(a));
            check(a.template() != null && a.template().nonAirCount() > 500, "村庄方块太少：" + show(a));
            check(a.pieces() > 5 && a.size().getX() > 20 && a.size().getZ() > 20, "村庄应有多块、占地较大：" + show(a));
            check(a.bytes() != null && a.hash().length() == 16, "应已编码好：" + show(a));
            Result again = NativePreview.structure(server, mc("village_plains"), 0, Limits.DEFAULT);
            check(again.hash().equals(a.hash()), "同一种子两次结果应相同");
            Result b = NativePreview.structure(server, mc("village_plains"), 1, Limits.DEFAULT);
            check(b.status() == Status.OK && !b.hash().equals(a.hash()), "换一种应得到不同的村庄：" + show(b));
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void singleTemplateComposes(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Result igloo = NativePreview.structure(server, mc("igloo"), 0, Limits.DEFAULT);
            check(igloo.status() == Status.OK && igloo.template().nonAirCount() > 50, "雪屋应能合成：" + show(igloo));
            Result house = NativePreview.template(server, mc("village/plains/houses/plains_small_house_1"));
            check(house.status() == Status.OK && house.template().nonAirCount() > 30, "单个模板应能读出：" + show(house));
            Result missing = NativePreview.template(server, mc("no/such/template"));
            check(missing.status() == Status.NOT_FOUND, "没有的模板应回 NOT_FOUND：" + show(missing));
            check(NativePreview.structure(server, mc("no_such_structure"), 0, Limits.DEFAULT).status()
                    == Status.NOT_FOUND, "没有的结构应回 NOT_FOUND");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void codeStructuresDoNotCrash(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            List<String> notes = new ArrayList<>();
            for (String id : List.of("stronghold", "mineshaft", "fortress", "desert_pyramid", "monument",
                    "jungle_pyramid", "swamp_hut", "end_city", "mansion", "ruined_portal", "shipwreck")) {
                Result r = NativePreview.structure(server, mc(id), 0, Limits.DEFAULT);
                notes.add(id + ": " + show(r));
                check(r.status() != Status.ERROR, id + " 不应出错：" + show(r));
                if (r.status() == Status.OUTLINE) {
                    check(r.size() != null, id + " 只发外框时应带尺寸");
                }
            }
            System.out.println("[structworkshop] native preview of code-built structures:\n  "
                    + String.join("\n  ", notes));
            for (String id : List.of("desert_pyramid", "fortress", "stronghold")) {
                Result r = NativePreview.structure(server, mc(id), 0, Limits.DEFAULT);
                check(r.status() == Status.OK || r.status() == Status.OUTLINE, id + " 应能在内存里放出来：" + show(r));
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void limitsFallBackToOutline(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Result fewPieces = NativePreview.structure(server, mc("village_plains"), 0,
                    new Limits(2, 4_000_000, 8_388_608L, 8_000L));
            check(fewPieces.status() == Status.OUTLINE && fewPieces.size() != null, "块数超限应只给外框：" + show(fewPieces));
            Result fewCells = NativePreview.structure(server, mc("village_plains"), 0,
                    new Limits(4096, 100, 8_388_608L, 8_000L));
            check(fewCells.status() == Status.OUTLINE, "格数超限应只给外框：" + show(fewCells));
            Result noTime = NativePreview.structure(server, mc("village_plains"), 0,
                    new Limits(4096, 4_000_000, 8_388_608L, 0L));
            check(noTime.status() == Status.TIMEOUT, "超时应回 TIMEOUT：" + show(noTime));
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void requestsAreLimitedAndShared(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            NativePreviewService.reset();
            UUID player = UUID.randomUUID();
            CompletableFuture<Result> first = NativePreviewService.obtain(server, player, mc("igloo"), null, 0);
            CompletableFuture<Result> same = NativePreviewService.obtain(server, UUID.randomUUID(), mc("igloo"), null,
                    0);
            check(first != null && first == same, "同一份预览应只算一次");
            first.get(30, TimeUnit.SECONDS);
            // 命中缓存不扣次数：桶里还剩 5 次
            for (int i = 0; i < 5; i++) {
                check(NativePreviewService.admit(player), "第 " + (i + 2) + " 次新算应放行");
            }
            check(!NativePreviewService.admit(player), "连续 7 次新算应被限流");
            check(NativePreviewService.obtain(server, player, mc("swamp_hut"), null, 0) == null,
                    "被限流时应拿不到");
            check(NativePreviewService.obtain(server, player, mc("igloo"), null, 0) == first,
                    "被限流时命中缓存的照常给");
            NativePreviewService.reset();
        });
    }
}
