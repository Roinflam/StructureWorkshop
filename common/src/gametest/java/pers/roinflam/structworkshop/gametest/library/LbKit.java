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

/**
 * 结构库测试的共用工具：每个测试在游戏目录下自己的临时文件夹里建一个独立的结构库（IO 同步执行、回调当场执行、
 * 发出去的包记下来），和正在跑的测试服互不影响；测完把文件夹删掉。
 */
final class LbKit {
    static final Path BASE = Path.of("structworkshop-lbtest");

    private LbKit() {
    }

    /** 把发给玩家的包记下来。 */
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

    /** 新建一个空的临时目录（还没起库，测试可以先往里放文件）。 */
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

    /** 一个小模板：石砖地板、一个带东西的箱子、一级台阶、上面一格空气。 */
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

    /** 往 structures/ 里写一对文件（手放的效果，开服或重载时读进来）。 */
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

    /** 把某个属性名改成别的方块属性的调色板条目（.nbt 样本用）。 */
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

    /** 测试里造出来的玩家；测试用的结构库按 UUID 从这里找人。 */
    static final Map<UUID, ServerPlayer> PLAYERS = new ConcurrentHashMap<>();

    /**
     * 造一个只在测试里用的玩家：有网络监听但连接没有通道，发给他的包只会排在队里。
     * 不进玩家列表——走 placeNewPlayer 会碰到 Forge 给连接打的通道标记，没有通道直接空指针。
     */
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

    /** 测试结束时把造出来的玩家拿掉。 */
    static void removePlayer(ServerPlayer p) {
        PLAYERS.remove(p.getUUID());
        p.discard();
    }

    static <T> long count(List<?> list, Predicate<Object> p) {
        return list.stream().filter(p).count();
    }
}
