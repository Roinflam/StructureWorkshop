package pers.roinflam.structworkshop.platform.neoforge;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * 存在实体的 NeoForgeData 里，键名和 1.20.1 一样。1.20.1 存档里的怪标记在 ForgeData 下，NeoForge 读档时整个丢掉，
 * 实体进世界时已经拿不到了，所以老存档里这类怪不认（要认得在 Entity.load 上注入，没做）。
 */
final class NeoForgeEntityMarks {
    private NeoForgeEntityMarks() {
    }

    static void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos) {
        CompoundTag d = entity.getPersistentData();
        d.putBoolean(SwIds.FROM_SPAWNER, true);
        if (spawnerPos != null) {
            d.putLong(SwIds.SPAWNER_POS, spawnerPos.asLong());
        }
    }

    @Nullable
    static BlockPos spawnerPosOf(Entity entity) {
        CompoundTag d = entity.getPersistentData();
        return d.contains(SwIds.SPAWNER_POS, Tag.TAG_LONG) ? BlockPos.of(d.getLong(SwIds.SPAWNER_POS)) : null;
    }

    static boolean isSpawnerMob(Mob mob) {
        return mob.getSpawnType() == MobSpawnType.SPAWNER || mob.getPersistentData().getBoolean(SwIds.FROM_SPAWNER);
    }
}
