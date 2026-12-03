package pers.roinflam.structworkshop.template;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * 实体 NBT 里记成世界游戏时间的字段：村民上次睡觉、起床、在工作站干活的时间（Brain 记忆），上次补货、上次闲话衰减。
 * 放进游戏时间比抓取时小的世界，差值是负的，村民会被当成刚睡过（缺床也照样刷铁傀儡）、很久不补货。
 * 抓取时改记成相对抓取时刻的差值，实体根上挂 {@link #MARK}；放置时加上当前游戏时间。没有标记的旧模板原样放。
 */
public final class EntityTimes {
    public static final String MARK = "structworkshop:time";
    private static final List<String> MEMORIES = List.of("minecraft:last_slept", "minecraft:last_woken",
            "minecraft:last_worked_at_poi");
    private static final List<String> ROOT_KEYS = List.of("LastRestock", "LastGossipDecay");
    private static final int MAX_DEPTH = 8;

    private EntityTimes() {
    }

    /** 抓取：连同乘客把时间字段减去 now。返回改了几处。 */
    public static int toRelative(CompoundTag root, long now) {
        return shift(root, -now, true, 0);
    }

    /** 放置：带标记的实体（连同乘客）把时间字段加上 now，去掉标记。返回改了几处。 */
    public static int toWorld(CompoundTag root, long now) {
        return shift(root, now, false, 0);
    }

    private static int shift(CompoundTag e, long delta, boolean capture, int depth) {
        int n = 0;
        boolean marked = e.contains(MARK);
        e.remove(MARK);
        if (capture || marked) {
            for (String k : ROOT_KEYS) {
                if (e.contains(k, Tag.TAG_LONG)) {
                    e.putLong(k, e.getLong(k) + delta);
                    n++;
                }
            }
            if (e.contains("Brain", Tag.TAG_COMPOUND)) {
                CompoundTag mem = e.getCompound("Brain").getCompound("memories");
                for (String k : MEMORIES) {
                    if (mem.contains(k, Tag.TAG_COMPOUND)) {
                        CompoundTag m = mem.getCompound(k);
                        if (m.contains("value", Tag.TAG_LONG)) {
                            m.putLong("value", m.getLong("value") + delta);
                            n++;
                        }
                    }
                }
            }
            if (capture && n > 0) {
                e.putBoolean(MARK, true);
            }
        }
        if (depth < MAX_DEPTH && e.contains("Passengers", Tag.TAG_LIST)) {
            ListTag ps = e.getList("Passengers", Tag.TAG_COMPOUND);
            for (int i = 0; i < ps.size(); i++) {
                n += shift(ps.getCompound(i), delta, capture, depth + 1);
            }
        }
        return n;
    }
}
