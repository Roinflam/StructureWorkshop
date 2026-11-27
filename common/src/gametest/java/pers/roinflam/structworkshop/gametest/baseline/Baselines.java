package pers.roinflam.structworkshop.gametest.baseline;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Rotation;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.gametest.core.CoreCodecTests;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Consumer;

/**
 * 多加载器改造前后对照用的基准导出：带 -Dstructworkshop.baseline=<目录> 起测试服时，登记类只交出这些任务，
 * 不跑正常的测试。每份写成一行一条的文本，直接拿 diff 比。
 */
public final class Baselines {
    public static final String PROPERTY = SwIds.MODID + ".baseline";

    private Baselines() {
    }

    public static boolean enabled() {
        String dir = System.getProperty(PROPERTY);
        return dir != null && !dir.isBlank();
    }

    public static Path dir() {
        return Path.of(System.getProperty(PROPERTY));
    }

    public static TestFunction task(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("baseline", "baseline." + name, SwIds.MODID + ":empty", Rotation.NONE, 200, 0L,
                true, false, 1, 1, true, helper -> {
            body.accept(helper);
            helper.succeed();
        });
    }

    public static List<TestFunction> common() {
        List<TestFunction> out = new ArrayList<>();
        out.add(task("packets", h -> write("packets.txt", packets())));
        out.add(task("commands", h -> {
            MinecraftServer server = h.getLevel().getServer();
            write("commands.txt", commandTree(server.getCommands().getDispatcher(), server,
                    List.of("structworkshop", "sw", "locate")));
        }));
        return out;
    }

    // 一个样本一行：包名、字节数、SHA-256；4 KB 以内的再带上完整的十六进制，大的只比摘要
    private static List<String> packets() {
        List<String> out = new ArrayList<>();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String line : CoreCodecTests.packetSampleBytes()) {
                int sp = line.indexOf(' ');
                String hex = line.substring(sp + 1);
                byte[] bytes = HexFormat.of().parseHex(hex);
                String head = line.substring(0, sp) + " " + bytes.length + " "
                        + HexFormat.of().formatHex(md.digest(bytes));
                out.add(bytes.length <= 4096 ? head + " " + hex : head);
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    public static void write(String file, List<String> lines) {
        try {
            Path dir = dir();
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(file), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 补全树：每个节点一行，缩进表示层级；标出能不能执行、有没有自定义补全、转向哪个节点，
     * 以及权限等级 0～4 的命令源里哪几级能用（requires 是个谓词，只能这样比）。
     */
    public static List<String> commandTree(CommandDispatcher<CommandSourceStack> dispatcher, MinecraftServer server,
                                           List<String> roots) {
        List<CommandSourceStack> sources = new ArrayList<>();
        for (int level = 0; level <= 4; level++) {
            sources.add(server.createCommandSourceStack().withPermission(level));
        }
        List<String> out = new ArrayList<>();
        for (String name : roots) {
            CommandNode<CommandSourceStack> node = dispatcher.getRoot().getChild(name);
            if (node == null) {
                out.add(name + " (absent)");
                continue;
            }
            walk(node, 0, sources, out);
        }
        return out;
    }

    private static void walk(CommandNode<CommandSourceStack> node, int depth, List<CommandSourceStack> sources,
                             List<String> out) {
        StringBuilder sb = new StringBuilder("  ".repeat(depth));
        if (node instanceof LiteralCommandNode<?> lit) {
            sb.append(lit.getLiteral());
        } else if (node instanceof ArgumentCommandNode<?, ?> arg) {
            sb.append('<').append(arg.getName()).append(':').append(typeName(arg.getType())).append('>');
            if (arg.getCustomSuggestions() != null) {
                sb.append(" suggest");
            }
        } else {
            sb.append(node.getName());
        }
        if (node.getCommand() != null) {
            sb.append(" exec");
        }
        if (node.getRedirect() != null) {
            sb.append(" => ").append(node.getRedirect().getName().isEmpty() ? "(root)" : node.getRedirect().getName());
            if (node.isFork()) {
                sb.append(" fork");
            }
        }
        StringBuilder levels = new StringBuilder();
        for (int i = 0; i < sources.size(); i++) {
            boolean ok;
            try {
                ok = node.canUse(sources.get(i));
            } catch (RuntimeException e) {
                ok = false;
            }
            if (ok) {
                levels.append(i);
            }
        }
        sb.append(" perm=").append(levels.length() == 0 ? "-" : levels);
        out.add(sb.toString());
        for (CommandNode<CommandSourceStack> child : node.getChildren()) {
            walk(child, depth + 1, sources, out);
        }
    }

    private static String typeName(ArgumentType<?> type) {
        String s = type.toString();
        return s.contains("@") ? type.getClass().getSimpleName() : s;
    }
}
