package pers.roinflam.structworkshop.platform;

import net.minecraft.world.item.ItemStack;

public interface ItemView {
    int size();

    /** 只读，不要改返回的堆。 */
    ItemStack get(int slot);

    ItemStack extract(int slot, int count);
}
