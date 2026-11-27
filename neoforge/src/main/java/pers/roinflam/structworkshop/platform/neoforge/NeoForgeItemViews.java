package pers.roinflam.structworkshop.platform.neoforge;

import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import pers.roinflam.structworkshop.platform.ItemView;

final class NeoForgeItemViews {
    private NeoForgeItemViews() {
    }

    @Nullable
    static ItemView of(BlockEntity blockEntity, @Nullable Direction side) {
        // 1.21.1 的方块能力只能经世界查；还没放进世界的方块实体拿不到
        Level level = blockEntity.getLevel();
        if (level == null) {
            return null;
        }
        return wrap(level.getCapability(Capabilities.ItemHandler.BLOCK, blockEntity.getBlockPos(),
                blockEntity.getBlockState(), blockEntity, side));
    }

    @Nullable
    static ItemView of(Entity entity) {
        return wrap(entity.getCapability(Capabilities.ItemHandler.ENTITY, null));
    }

    @Nullable
    private static ItemView wrap(@Nullable IItemHandler h) {
        return h == null ? null : new Handler(h);
    }

    private record Handler(IItemHandler h) implements ItemView {
        @Override
        public int size() {
            return h.getSlots();
        }

        @Override
        public ItemStack get(int slot) {
            return h.getStackInSlot(slot);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            return h.extractItem(slot, count, false);
        }
    }
}
