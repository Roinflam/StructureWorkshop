package pers.roinflam.structworkshop.platform.fabric;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Fabric 没有实体持久数据，标记记成原版实体标签（原版就存盘）。坐标编进标签名，一只怪只留一个坐标标签。
 * 标签名定了就不能改：存档里已经刷出的守关怪靠它认。
 */
final class FabricEntityMarks {
    static final String FROM_SPAWNER = "structworkshop.from_spawner";
    static final String SPAWNER_POS = "structworkshop.spawner_pos.";

    private FabricEntityMarks() {
    }

    static void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos) {
        entity.addTag(FROM_SPAWNER);
        if (spawnerPos != null) {
            entity.getTags().removeIf(t -> t.startsWith(SPAWNER_POS));
            entity.addTag(SPAWNER_POS + spawnerPos.asLong());
        }
    }

    @Nullable
    static BlockPos spawnerPosOf(Entity entity) {
        for (String t : entity.getTags()) {
            if (t.startsWith(SPAWNER_POS)) {
                try {
                    return BlockPos.of(Long.parseLong(t.substring(SPAWNER_POS.length())));
                } catch (NumberFormatException ignored) {
                    // 别人手动加的同前缀标签，当没有
                }
            }
        }
        return null;
    }

    // Fabric 不记实体的刷出方式，只认自己的标记
    static boolean isSpawnerMob(Mob mob) {
        return mob.getTags().contains(FROM_SPAWNER);
    }
}
