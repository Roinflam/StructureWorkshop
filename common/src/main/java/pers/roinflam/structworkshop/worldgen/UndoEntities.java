package pers.roinflam.structworkshop.worldgen;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import pers.roinflam.structworkshop.platform.ItemView;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 撤销时收走当时放下的实体。运输矿车、运输船这类 discard 时会把里面的东西掉一地（DISCARDED 也算 shouldDestroy），
 * 所以放下时记一份物品、乘客、主人这些「有人动过才会变」的数据，撤销时一样的先清空再收，不一样的留着。
 */
final class UndoEntities {
    private static final String[] KEYS = {"Items", "Item", "ArmorItems", "HandItems", "SaddleItem", "ArmorItem",
            "DecorItem", "ChestedHorse", "Inventory", "Owner", "Tame", "CustomName", "Leash", "leash", "body_armor_item"};
    private static final String RIDERS = "structworkshop:riders";

    enum Outcome { OK, CHANGED, HOLDS_ITEMS, GONE }

    private UndoEntities() {
    }

    static String fingerprint(Entity e) {
        CompoundTag full = e.saveWithoutId(new CompoundTag());
        CompoundTag fp = new CompoundTag();
        for (String k : KEYS) {
            Tag v = full.get(k);
            if (v != null) {
                fp.put(k, v.copy());
            }
        }
        ListTag riders = new ListTag();
        for (Entity p : e.getPassengers()) {
            riders.add(StringTag.valueOf(p.getStringUUID()));
        }
        fp.put(RIDERS, riders);
        ItemView h = itemHandler(e);
        if (h != null) {
            ListTag items = new ListTag();
            for (int i = 0; i < h.size(); i++) {
                ItemStack s = h.get(i);
                // 空堆不能 save，占位用空表，槽位顺序照旧对得上
                items.add(s.isEmpty() ? new CompoundTag() : s.save(e.registryAccess()));
            }
            fp.put("structworkshop:items", items);
        }
        return fp.toString();
    }

    /**
     * 能不能收走。fingerprint 为 null 且 legacy 是旧记录：没法判断里面的东西是不是放下时那些，装着东西的一律留着，
     * 其余照旧收走。先把一批都判完再收，免得先收的乘客让坐骑的乘客列表对不上。
     * own 是同一条记录放出来的实体：乘客死了、下来了，或者换骑到同一批的别的载具上，载具都不算被动过，只有外来的乘客才算。
     */
    static Outcome check(@Nullable Entity e, @Nullable String fingerprint, boolean legacy, Set<UUID> own) {
        if (e == null || e.isRemoved()) {
            return Outcome.GONE;
        }
        if (legacy) {
            // 没打开过的战利品矿车物品栏是空的，discard 时照样会生成战利品掉出来，所以容器实体一律留着
            return e instanceof Container || holdsItems(e) ? Outcome.HOLDS_ITEMS : Outcome.OK;
        }
        return fingerprint != null && same(fingerprint, fingerprint(e), own) ? Outcome.OK : Outcome.CHANGED;
    }

    /** 清空再收走；清不掉的（只许放不许拿的物品槽之类）宁可留着，也不让 discard 把它掉出来多一份。 */
    static boolean take(Entity e) {
        if (e instanceof Container c) {
            c.clearContent();
        }
        ItemView h = itemHandler(e);
        if (h != null) {
            for (int i = 0; i < h.size(); i++) {
                ItemStack s = h.get(i);
                if (!s.isEmpty()) {
                    h.extract(i, s.getCount());
                }
            }
        }
        if (holdsItems(e)) {
            return false;
        }
        e.discard();
        return true;
    }

    private static boolean same(String stored, String now, Set<UUID> own) {
        if (stored.equals(now)) {
            return true;
        }
        try {
            return withoutOwnRiders(TagParser.parseTag(stored), own)
                    .equals(withoutOwnRiders(TagParser.parseTag(now), own));
        } catch (CommandSyntaxException ex) {
            return false;
        }
    }

    private static CompoundTag withoutOwnRiders(CompoundTag fp, Set<UUID> own) {
        fp.getList(RIDERS, Tag.TAG_STRING).removeIf(t -> {
            try {
                return own.contains(UUID.fromString(t.getAsString()));
            } catch (IllegalArgumentException ex) {
                return false;
            }
        });
        return fp;
    }

    private static boolean holdsItems(Entity e) {
        if (e instanceof Container c && !c.isEmpty()) {
            return true;
        }
        ItemView h = itemHandler(e);
        if (h != null) {
            for (int i = 0; i < h.size(); i++) {
                if (!h.get(i).isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 只给模组实体用。原版容器实体的物品栏读一下就会生成战利品，已经由 Items 键管着；
     * 生物的物品栏能力就是装备，discard 不掉装备，也已经由 ArmorItems / HandItems 管着。
     */
    @Nullable
    private static ItemView itemHandler(Entity e) {
        if (e instanceof Container || e instanceof LivingEntity) {
            return null;
        }
        return Platform.get().itemView(e);
    }
}
