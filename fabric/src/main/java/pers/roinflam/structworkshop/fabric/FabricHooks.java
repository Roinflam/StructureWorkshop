package pers.roinflam.structworkshop.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;

import javax.annotation.Nullable;
import java.util.function.BiConsumer;

/**
 * 服务端 mixin 的落脚点：这里把参数整理成和 Forge 事件一样的含义，再交给入口在初始化时挂上的处理。
 * 没挂上时什么都不做，和没装这个模组一样。
 */
public final class FabricHooks {
    public static BiConsumer<Entity, BlockPos> spawnerSpawned = (entity, spawnerPos) -> {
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

    /** 试炼刷怪笼刷出实体、加入世界之前；和 NeoForge 一样记刷怪笼坐标。 */
    public static void onTrialSpawnerSpawned(ServerLevel level, BlockPos pos, Entity entity) {
        if (entity instanceof Mob) {
            spawnerSpawned.accept(entity, pos.immutable());
        }
    }
}
