package pers.roinflam.structworkshop.service;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;

/** 地形贴合。实现在模组构造时装上。 */
public interface TerrainFitApi {
    record FitDefault(boolean on, byte reason) {
    }

    /** 主线程。 */
    FitDefault defaultFor(Holder<Structure> structure);

    void handleSet(ServerPlayer sender, C2STerrainFitSet msg);

    /** 有人订阅结构库时调（只在这次打开之前没订阅时）。 */
    default void onSubscribe(ServerPlayer player) {
    }

    TerrainFitApi NOOP = new TerrainFitApi() {
        @Override
        public FitDefault defaultFor(Holder<Structure> structure) {
            return new FitDefault(false, (byte) 0);
        }

        @Override
        public void handleSet(ServerPlayer sender, C2STerrainFitSet msg) {
        }
    };
}
