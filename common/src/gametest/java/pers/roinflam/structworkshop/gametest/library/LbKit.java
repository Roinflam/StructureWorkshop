package pers.roinflam.structworkshop.gametest.library;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.core.Direction;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.FileLayout;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.library.Outbox;
import pers.roinflam.structworkshop.library.ServerValidationContext;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

// 库建在游戏目录下的临时文件夹里，和正在跑的测试服互不影响，测完删掉；IO、回调都同步执行。
final class LbKit {
    static final Path BASE = Path.of("structworkshop-lbtest");

    private LbKit() {
    }

    static final class Rec implements Outbox {
        final List<Object> sent = new ArrayList<>();
        final List<ServerPlayer> to = new ArrayList<>();

        @Override
        public synchronized void send(ServerPlayer player, Object message) {
            to.add(player);
            sent.add(message);
        }

        synchronized <T> List<T> of(Class<T> type) {
            List<T> out = new ArrayList<>();
            for (Object o : sent) {
                if (type.isInstance(o)) {
                    out.add(type.cast(o));
                }
            }
            return out;
        }

        synchronized <T> T last(Class<T> type) {
            List<T> l = of(type);
            check(!l.isEmpty(), "没有收到 " + type.getSimpleName() + "，实际收到 " + sent);
            return l.get(l.size() - 1);
        }

        synchronized void clear() {
            sent.clear();
            to.clear();
        }
    }

    record Env(Library lib, Rec out, Path root) {
    }

    @FunctionalInterface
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

    static Path newRoot() throws IOException {
        Files.createDirectories(BASE);
        return Files.createTempDirectory(BASE.toAbsolutePath(), "t");
    }

    static Env start(GameTestHelper helper, Path root) {
        return start(helper.getLevel().getServer(), root);
    }

    static Env start(MinecraftServer server, Path root) {
        Rec out = new Rec();
        Library lib = new Library(server, new FileLayout(root, root.resolve("world")), IoExecutor.direct(), Runnable::run,
                out, ServerValidationContext.lenient(), false);
        lib.setPlayers(PLAYERS::get, PLAYERS::values);
        lib.start();
        return new Env(lib, out, root);
    }

    static Env start(GameTestHelper helper) throws IOException {
        return start(helper, newRoot());
    }

    static void cleanup(Env env) {
        try {
            env.lib().stopping();
            env.lib().stopped();
            IoExecutor.deleteTree(env.root());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    static SwTemplate sampleTemplate(int salt) {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 3, 3));
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                b.set(x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
        b.set(1, 1, 1, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST));
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putString("LootTable", "minecraft:chests/simple_dungeon");
        b.blockEntity(1, 1, 1, chest);
        b.set(0, 1, 0, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        b.set(2, 2, 2, Blocks.AIR.defaultBlockState());
        if (salt > 0) {
            b.set(2, 1, 0, Blocks.WHITE_WOOL.defaultBlockState());
        }
        if (salt > 1) {
            b.set(0, 2, 0, Blocks.GLOWSTONE.defaultBlockState());
        }
        if (salt > 2) {
            b.set(2, 2, 0, Blocks.GOLD_BLOCK.defaultBlockState());
        }
        return b.build();
    }

    static StructureEntry writePair(Path root, String id, String name, SwTemplate t, boolean enabled)
            throws IOException {
        SwTemplateIO.Written w = SwTemplateIO.write(t);
        Path dir = root.resolve("structures");
        Files.createDirectories(dir);
        Files.write(dir.resolve(id + ".swt"), w.gzip());
        StructureEntry e = StructureEntry.defaults(id, LibraryStore.infoOf(t.withHash(w.hash()), CaptureAir.SMART, 0),
                Level.OVERWORLD, "Roinflam", Instant.parse("2026-10-31T10:00:00Z"));
        StructureEntry.Meta m = e.meta();
        e = e.withEnabled(enabled).withMeta(new StructureEntry.Meta(name, m.description(), m.category(), m.tags(),
                m.author(), m.notes(), m.created(), m.modified(), m.modifiedBy()));
        Files.writeString(dir.resolve(id + ".json"), EntryCodecs.writeJson(e, null), StandardCharsets.UTF_8);
        return e;
    }

    static CompoundTag paletteEntry(String name, String... props) {
        CompoundTag c = new CompoundTag();
        c.putString("Name", name);
        if (props.length > 0) {
            CompoundTag p = new CompoundTag();
            for (int i = 0; i + 1 < props.length; i += 2) {
                p.put(props[i], StringTag.valueOf(props[i + 1]));
            }
            c.put("Properties", p);
        }
        return c;
    }

    static ListTag ints(int... v) {
        ListTag l = new ListTag();
        for (int i : v) {
            l.add(net.minecraft.nbt.IntTag.valueOf(i));
        }
        return l;
    }

    static final Map<UUID, ServerPlayer> PLAYERS = new ConcurrentHashMap<>();

    // 不进玩家列表：走 placeNewPlayer 会碰到加载器给连接打的通道标记，这里的连接没有通道，会直接空指针。
    static ServerPlayer player(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "lbtest"),
                ClientInformation.createDefault()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return true;
            }
        };
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false));
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(0, 1, 0));
        p.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        PLAYERS.put(p.getUUID(), p);
        return p;
    }

    static void removePlayer(ServerPlayer p) {
        PLAYERS.remove(p.getUUID());
        p.discard();
    }

    static <T> long count(List<?> list, Predicate<Object> p) {
        return list.stream().filter(p).count();
    }
}
