package pers.roinflam.structworkshop.platform.fabric;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import pers.roinflam.structworkshop.platform.ItemView;

final class FabricItemViews {
    // 扫存盘数据找物品时的上限：防着个别模组实体把整片数据塞在自己身上
    private static final int MAX_DEPTH = 8;
    private static final int MAX_ITEMS = 256;

    private FabricItemViews() {
    }

    @Nullable
    static ItemView of(BlockEntity blockEntity, @Nullable Direction side) {
        Level level = blockEntity.getLevel();
        if (level == null) {
            return null;
        }
        Storage<ItemVariant> s = ItemStorage.SIDED.find(level, blockEntity.getBlockPos(), blockEntity.getBlockState(),
                blockEntity, side);
        // 只有按格的存储才能和 Forge 的物品能力一样逐格比对；整体式的存储拿不到格号，当没有
        return s instanceof SlottedStorage<ItemVariant> slotted ? new Slotted(slotted) : null;
    }

    /**
     * Fabric 没有实体的物品查找。容器实体包一层；别的模组实体看存盘数据里有没有物品，有就给一个取不出东西的只读视图，
     * 撤销时它就会被当成「身上有东西」留下来，宁可多留，也不让收走时把东西弄丢或掉出来多一份。
     */
    @Nullable
    static ItemView of(Entity entity) {
        if (entity instanceof Container c) {
            return new OfContainer(c);
        }
        if (EntityType.getKey(entity.getType()).getNamespace().equals("minecraft")) {
            return null;
        }
        List<ItemStack> found = new ArrayList<>();
        scan(entity.saveWithoutId(new CompoundTag()), 0, found, entity.registryAccess());
        return found.isEmpty() ? null : new Snapshot(found);
    }

    private static void scan(Tag tag, int depth, List<ItemStack> out, HolderLookup.Provider registries) {
        if (depth > MAX_DEPTH || out.size() >= MAX_ITEMS) {
            return;
        }
        if (tag instanceof CompoundTag c) {
            if (c.contains("id", Tag.TAG_STRING) && c.contains("count", Tag.TAG_ANY_NUMERIC)) {
                ItemStack s = ItemStack.parseOptional(registries, c);
                if (!s.isEmpty()) {
                    out.add(s);
                    return;
                }
            }
            for (String k : c.getAllKeys()) {
                scan(c.get(k), depth + 1, out, registries);
            }
        } else if (tag instanceof ListTag l) {
            for (Tag t : l) {
                scan(t, depth + 1, out, registries);
            }
        }
    }

    private record Slotted(SlottedStorage<ItemVariant> s) implements ItemView {
        @Override
        public int size() {
            return s.getSlotCount();
        }

        @Override
        public ItemStack get(int slot) {
            SingleSlotStorage<ItemVariant> v = s.getSlot(slot);
            if (v.isResourceBlank() || v.getAmount() <= 0) {
                return ItemStack.EMPTY;
            }
            return v.getResource().toStack((int) Math.min(v.getAmount(), Integer.MAX_VALUE));
        }

        @Override
        public ItemStack extract(int slot, int count) {
            SingleSlotStorage<ItemVariant> v = s.getSlot(slot);
            ItemVariant what = v.getResource();
            if (what.isBlank() || count <= 0) {
                return ItemStack.EMPTY;
            }
            try (Transaction tx = Transaction.openOuter()) {
                long got = v.extract(what, count, tx);
                tx.commit();
                return got <= 0 ? ItemStack.EMPTY : what.toStack((int) got);
            }
        }
    }

    private record OfContainer(Container c) implements ItemView {
        @Override
        public int size() {
            return c.getContainerSize();
        }

        @Override
        public ItemStack get(int slot) {
            return c.getItem(slot);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            return c.removeItem(slot, count);
        }
    }

    private record Snapshot(List<ItemStack> items) implements ItemView {
        @Override
        public int size() {
            return items.size();
        }

        @Override
        public ItemStack get(int slot) {
            return items.get(slot);
        }

        @Override
        public ItemStack extract(int slot, int count) {
            return ItemStack.EMPTY;
        }
    }
}
