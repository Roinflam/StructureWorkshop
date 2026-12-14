package pers.roinflam.structworkshop.library;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.template.SwTemplate;

// 纯看 NBT、不碰注册表，缺了那个模组也认得出；IO 线程上调用也安全（不新建方块实体）
public final class ContainerScan {
    private ContainerScan() {
    }

    public static boolean isContainer(@Nullable CompoundTag nbt) {
        return nbt != null && (nbt.contains("Items", Tag.TAG_LIST) || nbt.contains("LootTable", Tag.TAG_STRING)
                || potItem(nbt) != null);
    }

    // 装饰陶罐只装一件，存在 item 下（空的时候没有这个键）
    @Nullable
    private static CompoundTag potItem(CompoundTag nbt) {
        return nbt.contains("item", Tag.TAG_COMPOUND) && "minecraft:decorated_pot".equals(nbt.getString("id"))
                ? nbt.getCompound("item") : null;
    }

    // 先 y、再 z、再 x，和 template.containers 的顺序一致
    public static List<BlockPos> positions(SwTemplate t) {
        int[] keys = t.blockEntities().keySet().toIntArray();
        Arrays.sort(keys);
        List<BlockPos> out = new ArrayList<>();
        int sx = t.sizeX(), sz = t.sizeZ();
        for (int lin : keys) {
            if (isContainer(t.blockEntityAt(lin))) {
                out.add(new BlockPos(lin % sx, lin / (sx * sz), (lin / sx) % sz));
            }
        }
        return List.copyOf(out);
    }

    // items 只列前 MAX_ITEMS 个，lootable 先填 false，由主线程补
    public record Listing(int total, List<ContainerInfo> items) {
        public static final Listing EMPTY = new Listing(0, List.of());
    }

    // 方块缺失（调色板认不出、放置时整格跳过）和方块 ID 不合 ResourceLocation 写法的格子不列，所以 total 可以比 template.containers 少。
    // 只看 NBT，IO 线程上可调；lootable 要新建方块实体，留给主线程按方块补。
    public static Listing list(SwTemplate t) {
        int[] keys = t.blockEntities().keySet().toIntArray();
        Arrays.sort(keys);
        List<ContainerInfo> out = new ArrayList<>();
        int total = 0;
        int sx = t.sizeX(), sz = t.sizeZ();
        for (int lin : keys) {
            CompoundTag nbt = t.blockEntityAt(lin);
            if (!isContainer(nbt)) {
                continue;
            }
            int idx = t.indexAt(lin);
            if (t.missing(idx)) {
                continue;
            }
            String raw = t.rawName(idx);
            ResourceLocation block = raw == null || raw.length() > ContainerInfo.MAX_ID ? null
                    : ResourceLocation.tryParse(raw);
            if (block == null) {
                continue;
            }
            total++;
            if (out.size() >= S2CContainers.MAX_ITEMS) {
                continue;
            }
            ListTag items = nbt.getList("Items", Tag.TAG_COMPOUND);
            CompoundTag pot = potItem(nbt);
            if (pot != null) {
                items = new ListTag();
                items.add(pot);
            }
            long count = 0;
            for (int i = 0; i < items.size(); i++) {
                // 1.20.5 起物品栈的数量键是小写 count；旧模板读进来时 DataFixer 已经换过
                CompoundTag it = items.getCompound(i);
                if (it.contains("count", Tag.TAG_ANY_NUMERIC)) {
                    count += Math.max(0, it.getInt("count"));
                } else if (it.contains("Count", Tag.TAG_ANY_NUMERIC)) {
                    count += Math.max(0, it.getInt("Count"));
                } else if (it.contains("id", Tag.TAG_STRING)) {
                    count++;
                }
            }
            String table = nbt.getString("LootTable");
            if (table.length() > ContainerInfo.MAX_ID || ResourceLocation.tryParse(table) == null) {
                // 不是合法的表 ID 就当没有（界面只拿它显示，放置时照原样写回 NBT）
                table = "";
            }
            out.add(new ContainerInfo(new BlockPos(lin % sx, lin / (sx * sz), (lin / sx) % sz), block, false,
                    items.size(), (int) Math.min(Integer.MAX_VALUE, count), table));
        }
        return new Listing(total, List.copyOf(out));
    }

    // 要新建方块实体实例，只能在主线程上调：别的线程上会触发 Forge 的能力附加事件。
    // 方块不存在、不带方块实体、构造抛异常都当 false。
    public static boolean lootable(ResourceLocation id) {
        if (!BuiltInRegistries.BLOCK.containsKey(id)) {
            return false;
        }
        Block b = BuiltInRegistries.BLOCK.get(id);
        if (!(b instanceof EntityBlock eb)) {
            return false;
        }
        try {
            BlockEntity be = eb.newBlockEntity(BlockPos.ZERO, b.defaultBlockState());
            // 装饰陶罐也能带战利品表，但不继承 RandomizableContainerBlockEntity
            return be instanceof RandomizableContainer;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
