package pers.roinflam.structworkshop.platform;

import net.minecraft.world.item.ItemStack;

/** 加载器物品能力的最小视图：撤销比对时按格读、收走实体身上的东西。 */
public interface ItemView {
    int size();

    /** 只读，不要改返回的堆。 */
    ItemStack get(int slot);

    /** 真的取出，返回取到的。 */
    ItemStack extract(int slot, int count);
}
