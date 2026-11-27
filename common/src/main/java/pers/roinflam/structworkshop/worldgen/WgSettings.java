package pers.roinflam.structworkshop.worldgen;

import javax.annotation.Nullable;
import net.minecraftforge.common.ForgeConfigSpec;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.SubstituteOverlap;

/**
 * 世界生成模块读的配置项，外加测试覆盖值。
 * <p>
 * 测试里不许用 ConfigValue.set 改真配置（服务端配置会自动存盘，文件监视还会把值冲回去），
 * 要换值就设这里的覆盖字段，测完设回 null。配置还没加载（极早期、某些测试环境）时取默认值，不抛异常。
 */
public final class WgSettings {
    @Nullable
    public static volatile Integer undoPerPlayer;
    @Nullable
    public static volatile Integer maxUndoVolume;
    @Nullable
    public static volatile Integer tickBudgetMs;
    @Nullable
    public static volatile Integer maxTestDistance;
    @Nullable
    public static volatile Integer chunkWaitSeconds;
    @Nullable
    public static volatile Integer estimateMaxCandidates;
    @Nullable
    public static volatile SubstituteOverlap substituteOverlap;

    private WgSettings() {
    }

    public static int undoPerPlayer() {
        return pick(undoPerPlayer, SwConfig.PLACEMENT_UNDO_PER_PLAYER, 5);
    }

    public static int maxUndoVolume() {
        return pick(maxUndoVolume, SwConfig.PLACEMENT_MAX_UNDO_VOLUME, 8388608);
    }

    public static int tickBudgetMs() {
        return pick(tickBudgetMs, SwConfig.PLACEMENT_TICK_BUDGET_MS, 4);
    }

    public static int maxTestDistance() {
        return pick(maxTestDistance, SwConfig.PLACEMENT_MAX_TEST_DISTANCE, 128);
    }

    public static int chunkWaitSeconds() {
        return pick(chunkWaitSeconds, SwConfig.CAPTURE_CHUNK_WAIT_SECONDS, 30);
    }

    public static int estimateMaxCandidates() {
        return pick(estimateMaxCandidates, SwConfig.WORLDGEN_ESTIMATE_MAX_CANDIDATES, 2000);
    }

    public static SubstituteOverlap substituteOverlap() {
        SubstituteOverlap o = substituteOverlap;
        if (o != null) {
            return o;
        }
        try {
            return SwConfig.WORLDGEN_SUBSTITUTE_OVERLAP.get();
        } catch (IllegalStateException e) {
            return SubstituteOverlap.ORIGINAL;
        }
    }

    public static boolean logPlacements() {
        try {
            return SwConfig.WORLDGEN_LOG_PLACEMENTS.get();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private static int pick(@Nullable Integer override, ForgeConfigSpec.IntValue value, int def) {
        if (override != null) {
            return override;
        }
        try {
            return value.get();
        } catch (IllegalStateException e) {
            return def;
        }
    }

    /** 测试收尾：清掉所有覆盖值。 */
    public static void clearOverrides() {
        undoPerPlayer = null;
        maxUndoVolume = null;
        tickBudgetMs = null;
        maxTestDistance = null;
        chunkWaitSeconds = null;
        estimateMaxCandidates = null;
        substituteOverlap = null;
    }
}
