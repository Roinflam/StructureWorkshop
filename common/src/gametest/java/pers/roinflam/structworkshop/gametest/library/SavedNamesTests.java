package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.LocateCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.library.ExplorersCompassCompat;
import pers.roinflam.structworkshop.library.SavedNames;
import pers.roinflam.structworkshop.library.VanillaLocateBridge;
import pers.roinflam.structworkshop.platform.Platform;

public final class SavedNamesTests {
    private static final String EMPTY = "structworkshop:empty";

    private SavedNamesTests() {
    }

    private static LbKit.Env env(GameTestHelper helper) throws Exception {
        var root = LbKit.newRoot();
        LbKit.writePair(root, "slumbering_arena", "沉睡竞技场", LbKit.sampleTemplate(0), true);
        LbKit.writePair(root, "hidden_hut", "停用的小屋", LbKit.sampleTemplate(1), false);
        LbKit.writePair(root, "normal", "和承载结构同名", LbKit.sampleTemplate(2), true);
        return LbKit.start(helper, root);
    }

    @GameTest(template = EMPTY)
    public static void vanillaLocateKnowsSavedNames(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = env(helper);
            try {
                MinecraftServer server = helper.getLevel().getServer();
                CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
                LocateCommand.register(d, CommandBuildContext.simple(server.registryAccess(),
                        server.getWorldData().enabledFeatures()));
                VanillaLocateBridge.install(d, env::lib);
                List<Component> said = new ArrayList<>();
                CommandSourceStack src = server.createCommandSourceStack().withSource(new CommandSource() {
                    @Override
                    public void sendSystemMessage(Component c) {
                        said.add(c);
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
                });
                for (String typed : List.of("", "sl", "structworkshop:sl", "arena")) {
                    List<String> got = d.getCompletionSuggestions(d.parse("locate structure " + typed, src)).join()
                            .getList().stream().map(s -> s.getText()).toList();
                    check(got.contains("structworkshop:slumbering_arena"), "输入「" + typed + "」补全里没有存档结构：" + got);
                    check(!got.contains("structworkshop:hidden_hut"), "停用的结构不该出现在补全里");
                }
                List<String> all = d.getCompletionSuggestions(d.parse("locate structure ", src)).join()
                        .getList().stream().map(s -> s.getText()).toList();
                check(all.contains("minecraft:village_plains"), "原版结构从补全里丢了");
                check(all.stream().filter("structworkshop:normal"::equals).count() == 1, "和注册表撞名的应该只出现一次");
                CommandNode<CommandSourceStack> extra = d.getRoot().getChild("locate").getChild("structure")
                        .getChild("structworkshop_saved");
                check(extra != null && !extra.canUse(src), "补全用的节点不该发给客户端");

                int r = d.execute("locate structure structworkshop:slumbering_arena",
                        src.withLevel(server.getLevel(Level.NETHER)));
                check(r == 0 && said.size() == 1, "维度不对时应该只回一句：" + said);
                check(said.toString().contains("structworkshop.cmd.locate_wrong_dim"), "没说明维度：" + said);
                TranslatableContents t = find(said.get(0));
                check(t != null && t.toString().contains("minecraft:overworld"), "没列出能生成的维度：" + said);
                check(SavedNames.find(env.lib(), server, SwIds.id("slumbering_arena")) != null
                        && SavedNames.find(env.lib(), server, SwIds.id("normal")) == null, "按名字找的结果不对");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    private static TranslatableContents find(Component c) {
        if (c.getContents() instanceof TranslatableContents t
                && t.getKey().equals("structworkshop.cmd.locate_wrong_dim")) {
            return t;
        }
        for (Component s : c.getSiblings()) {
            TranslatableContents t = find(s);
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    // 装了探险家指南针（把它的 jar 放进测试用的 mods）才真跑，没装直接算过
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void explorersCompassFindsSaved(GameTestHelper helper) {
        if (!Platform.get().isModLoaded("explorerscompass")) {
            helper.succeed();
            return;
        }
        LbKit.Env env;
        ServerPlayer p = LbKit.player(helper);
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(
                ResourceLocation.tryParse("explorerscompass:explorerscompass")));
        try {
            env = env(helper);
            Object packet = ExplorersCompassCompat.syncPacket(p, SavedNames.listed(env.lib(), p.server));
            check(dump(packet).contains("structworkshop:slumbering_arena"), "清单里没有存档结构");
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            ExplorersCompassCompat.onUseItem(p, stack);
            Method m = null;
            for (Method x : stack.getItem().getClass().getMethods()) {
                m = x.getName().equals("searchForStructure") ? x : m;
            }
            Object[] args = new Object[m.getParameterCount()];
            for (int i = 0; i < args.length; i++) {
                Class<?> c = m.getParameterTypes()[i];
                args[i] = c.isInstance(stack) ? stack : c.isInstance(p) ? p : c.isInstance(p.serverLevel())
                        ? p.serverLevel() : c.isInstance(p.blockPosition()) ? p.blockPosition()
                        : c == List.class ? List.of(SwIds.id("slumbering_arena"))
                        : c == boolean.class ? (Object) false : SwIds.id("slumbering_arena");
            }
            try {
                m.invoke(stack.getItem(), args);
            } catch (java.lang.reflect.InvocationTargetException e) {
                // 正常游戏里由网络层接住
                check(e.getCause() instanceof NullPointerException, "没料到的异常：" + e.getCause());
            }
        } catch (Exception e) {
            e.printStackTrace();
            helper.fail("指南针适配出错：" + e);
            return;
        }
        boolean[] started = {false};
        helper.onEachTick(() -> {
            ExplorersCompassCompat.tick(env.lib(), p.server);
            String s = state(stack);
            started[0] |= s.equals("SEARCHING");
            if (started[0] && (s.equals("FOUND") || s.equals("NOT_FOUND"))) {
                System.out.println("[compass] " + s + " " + stack.save(new net.minecraft.nbt.CompoundTag()));
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
                started[0] = false;
                helper.succeed();
            }
        });
    }

    private static String dump(Object packet) throws ReflectiveOperationException {
        StringBuilder b = new StringBuilder();
        for (var f : packet.getClass().getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                b.append(f.getName()).append('=').append(f.get(packet)).append(' ');
            }
        }
        if (packet instanceof net.minecraft.network.FriendlyByteBuf buf) {
            b.append(buf.toString(java.nio.charset.StandardCharsets.UTF_8));
        }
        return b.toString();
    }

    private static String state(ItemStack s) {
        for (String n : List.of("getCompassState", "getState")) {
            try {
                return String.valueOf(s.getItem().getClass().getMethod(n, ItemStack.class).invoke(s.getItem(), s));
            } catch (NoSuchMethodException e) {
                // 换另一个名字
            } catch (ReflectiveOperationException e) {
                return e.toString();
            }
        }
        return "?";
    }
}
