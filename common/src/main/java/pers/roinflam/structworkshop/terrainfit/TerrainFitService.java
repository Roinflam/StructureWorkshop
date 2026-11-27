package pers.roinflam.structworkshop.terrainfit;

import com.mojang.logging.LogUtils;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;
import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;
import pers.roinflam.structworkshop.service.TerrainFitApi;

/** TerrainFitApi 的实现：默认结论、57 号包、给开着结构库的人推 58（DESIGN 19.10）。 */
public final class TerrainFitService implements TerrainFitApi {
    private static final Logger LOGGER = LogUtils.getLogger();

    @FunctionalInterface
    public interface Out {
        void send(Collection<ServerPlayer> to, S2CTerrainFitState msg);
    }

    private final Out out;
    private final Supplier<List<ServerPlayer>> subscribers;
    // 只在主线程读写
    @Nullable
    private S2CTerrainFitState lastPushed;

    public TerrainFitService() {
        this(SwNetwork::toPlayers, TerrainFitService::librarySubscribers);
    }

    public TerrainFitService(Out out, Supplier<List<ServerPlayer>> subscribers) {
        this.out = out;
        this.subscribers = subscribers;
    }

    /** 装在 SwServices 里的那个；测试换了替身时为 null。 */
    @Nullable
    public static TerrainFitService active() {
        return SwServices.terrainFit() instanceof TerrainFitService s ? s : null;
    }

    private static List<ServerPlayer> librarySubscribers() {
        Library lib = LibraryModule.current();
        return lib == null ? List.of() : lib.subs().subscribers();
    }

    public static boolean enabledInConfig() {
        return TerrainFitConfig.read(TerrainFitConfig.ENABLED, true);
    }

    public static S2CTerrainFitState state() {
        TerrainFitSelfCheck.Result r = TerrainFitSelfCheck.result();
        return new S2CTerrainFitState(enabledInConfig(), r.available(), r.reasonCode());
    }

    /** 快照还没建（开服之前）时临时按当前配置建一份，不存。 */
    @Nullable
    static FitRules rules(@Nullable MinecraftServer server) {
        FitRules r = FitRules.current();
        if (r == null && server != null) {
            r = FitRules.build(server.registryAccess(), FitRules.Settings.fromConfig(), w -> {
            });
        }
        return r;
    }

    @Override
    public FitDefault defaultFor(Holder<Structure> structure) {
        FitRules r = rules(SwServer.get());
        if (r == null) {
            return new FitDefault(false, FitReason.NO_ID.code());
        }
        FitReason reason = r.verdict(structure.value()).reason();
        return new FitDefault(reason.handled(), reason.code());
    }

    @Override
    public void handleSet(ServerPlayer sender, C2STerrainFitSet msg) {
        if (msg.what() != C2STerrainFitSet.WHAT_ENABLED) {
            return;
        }
        // 没权限或没变化也回一个，界面上的开关好弹回去
        if (!SwPermissions.has(sender, Perm.ADMIN) || msg.value() == enabledInConfig()
                || !setEnabled(sender.server, msg.value(), sender.getGameProfile().getName())) {
            out.send(List.of(sender), state());
            return;
        }
        if (!subscribers.get().contains(sender)) {
            out.send(List.of(sender), state());
        }
    }

    @Override
    public void onSubscribe(ServerPlayer player) {
        S2CTerrainFitState s = state();
        if (lastPushed == null) {
            lastPushed = s;
        }
        out.send(List.of(player), s);
    }

    /**
     * 改总开关：写配置文件、重建快照、推 58。配置还没读进来时返回 false。
     * 文件监视线程之后还会发一次 Reloading，那次和上次推的一样，不会重推。
     */
    public boolean setEnabled(MinecraftServer server, boolean value, String by) {
        if (TerrainFitConfig.ENABLED == null || !SwConfig.SPEC.isLoaded()) {
            return false;
        }
        TerrainFitConfig.ENABLED.set(value);
        SwConfig.SPEC.save();
        FitRules.rebuild(server);
        LOGGER.info("Terrain fitting turned {} by {}", value ? "on" : "off", by);
        pushIfChanged();
        return true;
    }

    public void pushIfChanged() {
        S2CTerrainFitState s = state();
        if (s.equals(lastPushed)) {
            return;
        }
        lastPushed = s;
        List<ServerPlayer> to = subscribers.get();
        if (!to.isEmpty()) {
            out.send(to, s);
        }
    }

    void reset() {
        lastPushed = null;
    }

    // 排到下一轮再跑：/reload 在主线程上，execute 会当场跑，那时自检可能还没重做
    private static void later(MinecraftServer server) {
        server.tell(new TickTask(server.getTickCount(), () -> {
            TerrainFitService s = active();
            if (s != null) {
                s.pushIfChanged();
            }
        }));
    }

    // 手改配置文件后热重载；命令和 57 号包自己写文件后也会走到这里
    public static void onCommonConfigReloaded() {
        MinecraftServer server = SwServer.get();
        if (server != null) {
            later(server);
        }
    }

    public static void onTagsLoaded(RegistryAccess registries) {
        MinecraftServer server = SwServer.get();
        if (server != null) {
            later(server);
        }
    }

    public static void onStopped(MinecraftServer server) {
        TerrainFitService s = active();
        if (s != null) {
            s.reset();
        }
    }
}
