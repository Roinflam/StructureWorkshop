package pers.roinflam.structworkshop.terrainfit;

import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.TerrainFit;

/**
 * 接别的模块的两处：游戏内结构的单设、自存结构的 terrain.fit。
 * 留成可换的字段是给测试用的，换完要换回 REAL_*。
 */
public final class FitHooks {
    public enum Choice {
        DEFAULT, ON, OFF
    }

    public static final Function<ResourceLocation, Choice> REAL_OVERRIDES = id ->
            switch (SwServices.overrides().terrainFit(id)) {
                case ON -> Choice.ON;
                case OFF -> Choice.OFF;
                default -> Choice.DEFAULT;
            };

    // 旧 piece 没有 fit 这个键，读出来就是 ON
    public static final Predicate<PieceData> REAL_OWN_FIT = data -> data.terrain().fit() != TerrainFit.OFF;

    public static volatile Function<ResourceLocation, Choice> overrides = REAL_OVERRIDES;

    public static volatile Predicate<PieceData> ownFit = REAL_OWN_FIT;

    private FitHooks() {
    }
}
