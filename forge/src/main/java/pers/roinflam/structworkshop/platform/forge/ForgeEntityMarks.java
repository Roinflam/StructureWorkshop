package pers.roinflam.structworkshop.platform.forge;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import pers.roinflam.structworkshop.core.SwIds;

/** 存在实体的 ForgeData 里，键名和旧版一样，已存盘的怪照样认。 */
final class ForgeEntityMarks {
    private ForgeEntityMarks() {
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
