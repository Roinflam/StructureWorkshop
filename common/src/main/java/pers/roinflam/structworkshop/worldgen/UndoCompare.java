package pers.roinflam.structworkshop.worldgen;

import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import pers.roinflam.structworkshop.platform.ItemView;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 撤销时判断「放下以后有没有人动过」：方块实体自己会走的计时（熔炉烧着、漏斗冷却、蜂进出……）不算动过。
 * 原版方块实体比完整 NBT，去掉下表里的键；别的模组的方块实体只比物品栏（放置时另存一份在 {@link #INV}）。
 */
final class UndoCompare {
    /** 放置后样子里给模组方块实体另存的物品栏。旧快照没有这个键，照完整 NBT 比。 */
    static final String INV = "structworkshop:inv";
    private static final Set<String> ALL = Set.of("*");
    /** 方块实体类型 → 自己会变的键。要加新的往这里加；ALL 表示只比方块。 */
    private static final Map<String, Set<String>> SELF_CHANGING = Map.ofEntries(
            Map.entry("minecraft:furnace", Set.of("BurnTime", "CookTime", "CookTimeTotal")),
            Map.entry("minecraft:blast_furnace", Set.of("BurnTime", "CookTime", "CookTimeTotal")),
            Map.entry("minecraft:smoker", Set.of("BurnTime", "CookTime", "CookTimeTotal")),
            Map.entry("minecraft:hopper", Set.of("TransferCooldown")),
            Map.entry("minecraft:beehive", Set.of("Bees", "FlowerPos", "bees", "flower_pos")),
            Map.entry("minecraft:brewing_stand", Set.of("BrewTime", "Fuel")),
            Map.entry("minecraft:campfire", Set.of("CookingTimes", "CookingTotalTimes")),
            Map.entry("minecraft:end_gateway", Set.of("Age")),
            Map.entry("minecraft:beacon", Set.of("Levels")),
            Map.entry("minecraft:comparator", Set.of("OutputSignal")),
            Map.entry("minecraft:jukebox", Set.of("TickCount", "RecordStartTick", "IsPlaying", "ticks_since_song_started")),
            Map.entry("minecraft:conduit", Set.of("Target")),
            Map.entry("minecraft:lectern", Set.of("Page")),
            Map.entry("minecraft:sculk_sensor", Set.of("listener", "last_vibration_frequency")),
            Map.entry("minecraft:calibrated_sculk_sensor", Set.of("listener", "last_vibration_frequency")),
            Map.entry("minecraft:sculk_catalyst", Set.of("cursors")),
            Map.entry("minecraft:sculk_shrieker", Set.of("listener", "warning_level")),
            Map.entry("minecraft:mob_spawner", ALL),
            // 玩家走近就激活、记下玩家和刷出的怪、进冷却；宝库记着附近的玩家和开过的人，配置都来自结构
            Map.entry("minecraft:trial_spawner", ALL),
            Map.entry("minecraft:vault", ALL));
    /** 物品栏超过这么多格就不另存，退回比完整 NBT（大仓库、网络接口这类，比物品栏也太大）。 */
    private static final int MAX_SLOTS = 1024;

    /** 放下以后自己会换成别的方块的：草被压成泥土、泥土长草、冰化雪融。不算有人动过，不然每次撤销都剩几格。 */
    private static final Map<Block, Set<Block>> TURNS_INTO = Map.of(
            Blocks.GRASS_BLOCK, Set.of(Blocks.DIRT),
            Blocks.MYCELIUM, Set.of(Blocks.DIRT),
            Blocks.FARMLAND, Set.of(Blocks.DIRT),
            Blocks.DIRT_PATH, Set.of(Blocks.DIRT),
            Blocks.DIRT, Set.of(Blocks.GRASS_BLOCK, Blocks.MYCELIUM),
            Blocks.ICE, Set.of(Blocks.WATER),
            Blocks.SNOW, Set.of(Blocks.AIR),
            Blocks.FIRE, Set.of(Blocks.AIR));

    private UndoCompare() {
    }

    static boolean sameBlock(Block placed, Block now) {
        if (placed == now) {
            return true;
        }
        Set<Block> s = TURNS_INTO.get(placed);
        return s != null && s.contains(now);
    }

    /** 放置后样子里存的方块实体数据。 */
    static CompoundTag record(BlockEntity be) {
        CompoundTag t = be.saveWithoutMetadata(be.getLevel().registryAccess());
        if (!vanilla(be)) {
            ListTag inv = inventory(be);
            if (inv != null) {
                t.put(INV, inv);
            }
        }
        return t;
    }

    /** stored 是 {@link #record} 存下的（或旧快照的完整 NBT），live 是现在这格的方块实体。 */
    static boolean same(@Nullable CompoundTag stored, @Nullable BlockEntity live) {
        if (stored == null || live == null) {
            return stored == null && live == null;
        }
        if (live instanceof SpawnerBlockEntity) {
            return true;
        }
        if (stored.contains(INV)) {
            return stored.get(INV).equals(inventory(live));
        }
        CompoundTag cur = live.saveWithoutMetadata(live.getLevel().registryAccess());
        Set<String> skip = SELF_CHANGING.get(key(live));
        if (skip == null) {
            return stored.equals(cur);
        }
        if (skip == ALL) {
            return true;
        }
        CompoundTag a = stored.copy();
        for (String k : skip) {
            a.remove(k);
            cur.remove(k);
        }
        return a.equals(cur);
    }

    private static boolean vanilla(BlockEntity be) {
        String k = key(be);
        return k != null && k.startsWith("minecraft:");
    }

    @Nullable
    private static String key(BlockEntity be) {
        ResourceLocation id = BlockEntityType.getKey(be.getType());
        return id != null ? id.toString() : null;
    }

    /** 物品栏：实现 Container 的按格读，否则读无朝向的物品能力。都没有返回空表，太大返回 null。 */
    @Nullable
    private static ListTag inventory(BlockEntity be) {
        ListTag out = new ListTag();
        HolderLookup.Provider registries = be.getLevel().registryAccess();
        if (be instanceof Container c) {
            if (c.getContainerSize() > MAX_SLOTS) {
                return null;
            }
            for (int i = 0; i < c.getContainerSize(); i++) {
                add(out, i, c.getItem(i), registries);
            }
            return out;
        }
        ItemView h = Platform.get().itemView(be, null);
        if (h == null) {
            return out;
        }
        if (h.size() > MAX_SLOTS) {
            return null;
        }
        for (int i = 0; i < h.size(); i++) {
            add(out, i, h.get(i), registries);
        }
        return out;
    }

    private static void add(ListTag out, int slot, ItemStack s, HolderLookup.Provider registries) {
        if (!s.isEmpty()) {
            CompoundTag t = (CompoundTag) s.save(registries);
            t.putInt("Slot", slot);
            out.add(t);
        }
    }
}
