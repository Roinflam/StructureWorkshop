package pers.roinflam.structworkshop.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import javax.annotation.Nullable;
import java.util.function.BiConsumer;

/**
 * 服务端 mixin 的落脚点：这里把参数整理成和 Forge 事件一样的含义，再交给入口在初始化时挂上的处理。
 * 没挂上时什么都不做，和没装这个模组一样。
 */
public final class FabricHooks {
    public static BiConsumer<Entity, BlockPos> spawnerSpawned = (entity, spawnerPos) -> {
    };
    public static ChunkLoad chunkLoaded = (level, chunk, isNew) -> {
    };

    private FabricHooks() {
    }

    /** 刷怪笼刷出实体、加入世界之前。 */
    public static void onSpawnerSpawned(BaseSpawner spawner, ServerLevel level, BlockPos pos, Entity entity) {
        // Forge 的 FinalizeSpawn 只对 Mob 发；坐标只在刷怪笼方块刷出时给，刷怪笼矿车给 null
        if (!(entity instanceof Mob)) {
            return;
        }
        @Nullable BlockPos spawnerPos = level.getBlockEntity(pos) instanceof SpawnerBlockEntity be && be.getSpawner() == spawner
                ? pos.immutable() : null;
        spawnerSpawned.accept(entity, spawnerPos);
    }

    /** 区块成为完整区块、方块实体和计划刻都登记进世界之后；一个区块在内存里只有这一次。 */
    public static void onChunkLoaded(ServerLevel level, LevelChunk chunk, boolean isNew) {
        chunkLoaded.accept(level, chunk, isNew);
    }

    @FunctionalInterface
    public interface ChunkLoad {
        /** isNew：这个区块是刚生成的，不是从存档读出的完整区块。 */
        void accept(ServerLevel level, LevelChunk chunk, boolean isNew);
    }
}
