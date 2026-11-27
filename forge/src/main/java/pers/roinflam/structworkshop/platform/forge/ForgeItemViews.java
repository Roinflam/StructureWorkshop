package pers.roinflam.structworkshop.platform.forge;

import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import pers.roinflam.structworkshop.platform.ItemView;

final class ForgeItemViews {
    private ForgeItemViews() {
    }

    @Nullable
    static ItemView of(BlockEntity blockEntity, @Nullable Direction side) {
        return wrap(blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, side).resolve().orElse(null));
    }

    @Nullable
    static ItemView of(Entity entity) {
        return wrap(entity.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null));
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
