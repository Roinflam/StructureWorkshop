package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.block.Blocks;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.library.EntryOps;
import pers.roinflam.structworkshop.library.SaveService;
import pers.roinflam.structworkshop.template.SwTemplate;

/** 保存失败时分得清是哪一步、带着原因，失败后不留读不回的残片。 */
public final class LibrarySaveFailTests {
    private static final String EMPTY = "empty";

    private LibrarySaveFailTests() {
    }

    /** 能写出去、读回时超过原版 512 层嵌套上限的模板（层数深的方块实体数据就会这样）。 */
    private static SwTemplate tooDeep() {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 1));
        b.set(0, 0, 0, Blocks.CHEST.defaultBlockState());
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "minecraft:chest");
        CompoundTag cur = nbt;
        for (int i = 0; i < 520; i++) {
            CompoundTag next = new CompoundTag();
            cur.put("n", next);
            cur = next;
        }
        b.blockEntity(0, 0, 0, nbt);
        return b.build();
    }

    @GameTest(template = EMPTY)
    public static void readbackFailureIsReportedAndCleaned(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                Path swt = root.resolve("structures/deep.swt");
                try {
                    env.lib().ops().writePair("deep", tooDeep(), false, w -> null);
                    check(false, "读不回的模板应该报错");
                } catch (EntryOps.ReadbackException e) {
                    // 1.20.1 抛的是 RuntimeException，1.21 起是它的子类 NbtAccounterException
                    check(e.getMessage().matches("(RuntimeException|NbtAccounterException): .*")
                                    && e.getMessage().contains("512"),
                            "原因应去掉包名并保留原消息：" + e.getMessage());
                    check(SaveService.describe(e).equals(e.getMessage()), "读回失败的原因原样给出：" + SaveService.describe(e));
                }
                check(!Files.exists(swt), "新建失败不该留下读不回的 .swt");

                // 覆盖保存读不回：原来的模板放回原处，结构照常可读
                Path hut = root.resolve("structures/hut.swt");
                byte[] before = Files.readAllBytes(hut);
                try {
                    env.lib().ops().writePair("hut", tooDeep(), true, w -> null);
                    check(false, "覆盖时读不回也应该报错");
                } catch (EntryOps.ReadbackException expected) {
                    // 下面核文件
                }
                check(java.util.Arrays.equals(before, Files.readAllBytes(hut)), "覆盖失败后应换回原来的模板");
                check(env.lib().store().probe(hut).ok(), "换回的模板应能读");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void failureLineNamesStepAndReason(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            String d = SaveService.describe(new IllegalStateException("outer",
                    new NullPointerException("Cannot invoke \"Object.toString()\"")));
            check(d.equals("IllegalStateException: outer <- NullPointerException: Cannot invoke \"Object.toString()\""),
                    "应带上根因：" + d);
            check(SaveService.describe(new NullPointerException()).equals("NullPointerException"), "没消息时只写类型");
            String denied = SaveService.describe(new java.nio.file.AccessDeniedException(
                    "C:\\srv\\config\\structworkshop\\structures\\hut.swt.tmp"));
            check(denied.equals("AccessDeniedException: hut.swt.tmp"), "文件系统异常只留文件名：" + denied);
            String longMsg = SaveService.describe(new RuntimeException("x".repeat(500)));
            check(longMsg.length() == 160 && longMsg.endsWith("…"), "长消息应截到 160 个字：" + longMsg.length());

            String[][] cases = {{"CAPTURE", "capture"}, {"WRITE", "write"}, {"READBACK", "readback"}};
            for (String[] c : cases) {
                SaveService.Outcome o = new SaveService.Outcome(SaveStatus.IO_ERROR, "hut", "",
                        java.util.List.of(), SaveService.FailStep.valueOf(c[0]), "IOException: disk full");
                String key = "structworkshop.msg.save_failed." + c[1];
                Component line = SaveService.failureLine(o);
                check(line != null && line.getContents() instanceof TranslatableContents t
                        && t.getKey().equals(key) && t.getFallback() != null
                        && t.getArgs().length == 2 && "hut".equals(t.getArgs()[0])
                        && "IOException: disk full".equals(t.getArgs()[1]), c[0] + " 的提示不对：" + line);
                // 包里状态仍是 IO_ERROR，步骤和原因走 errors，老客户端解得开
                java.util.List<FieldError> wire = o.wireErrors();
                check(wire.size() == 1 && wire.get(0).langKey().equals(key)
                        && wire.get(0).args().equals(java.util.List.of("hut", "IOException: disk full")),
                        c[0] + " 发给客户端的原因不对：" + wire);
            }
            SaveService.Outcome busy = new SaveService.Outcome(SaveStatus.BUSY, "hut", "", java.util.List.of());
            check(SaveService.failureLine(busy) == null && busy.wireErrors().isEmpty(), "别的状态不该有这一行");
        });
    }
}
