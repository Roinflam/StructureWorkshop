package pers.roinflam.structworkshop.template;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 实体 NBT 里的绝对方块坐标（设计 6.2 第 5 步、5.6 第 7 步）。
 * <p>
 * 不少生物把位置记成绝对坐标：拴绳 Leash 的 X/Y/Z、海龟 HomePosX… / TravelPosX…、蜜蜂 HivePos / FlowerPos、
 * Brain 记忆里的 GlobalPos（home / job_site / meeting_point）、模组 boss 的「家」（灾变 HomePosX/Y/Z + DimensionType）。
 * 结构换个地方生成后这些坐标还指着抓取时的位置，boss 会被拉回原地、蜜蜂找不到蜂巢。
 * <p>
 * 抓取时把「看起来是方块坐标、且落在抓取盒外扩 {@link #MARGIN} 格以内」的值改记成相对模板最小角的坐标，
 * 并在实体 NBT 根上挂一张标记表 {@link #MARK}（每项记路径和写法）；放置时按标记表用同样的旋转 / 镜像变换回世界坐标，
 * 再把标记表去掉。没有标记表的旧模板、导入的模板不受影响。认的写法：
 * <ul>
 *   <li>同一个复合标签里 int 类型的 {@code <前缀>X / <前缀>Y / <前缀>Z}（前缀可空，{X,Y,Z} 是 1.20.4 及以前 NbtUtils.writeBlockPos 的写法）；</li>
 *   <li>长度 3 的 int 数组（BlockPos 的 codec、GlobalPos 的 pos，1.20.5 起的 NbtUtils.writeBlockPos）；</li>
 *   <li>键名含 pos 或 home 的 long（BlockPos.asLong 打包）——随便一个 long 都能解成某个坐标，不看键名分不清，所以只认这两种名字。</li>
 * </ul>
 * 和坐标同在一个复合标签里、键名含 dim、值正好是抓取维度的字符串（GlobalPos 的 dimension、灾变的 DimensionType）
 * 一并记下，放置时换成实际生成的维度。不在盒子附近的坐标原样不动（多半指着别处，或者根本不是坐标）。
 */
public final class EntityCoords {
    /** 实体 NBT 根上的标记表键名；带命名空间，不会和原版 / 模组的键撞。 */
    public static final String MARK = "structworkshop:rel";
    /** 抓取盒向外扩几格以内的坐标算「结构里的」：家、巡逻点常在建筑边上一点。 */
    public static final int MARGIN = 8;
    /** 递归深度上限：防止病态的深层 NBT。 */
    private static final int MAX_DEPTH = 24;

    private static final String KIND_XYZ = "xyz";
    private static final String KIND_INTS = "ints";
    private static final String KIND_LONG = "long";

    private EntityCoords() {
    }

    /** 放置时把模板相对坐标（原地改写 xyz[0..2]）换成世界坐标。 */
    @FunctionalInterface
    public interface Mapper {
        void map(int[] xyz);
    }

    // ================================================================ 抓取

    /**
     * 抓取：把 root 里落在 box（外扩 {@link #MARGIN}）里的绝对坐标改成相对 box 最小角，挂上标记表。
     *
     * @param dim 抓取所在维度的 id（如 minecraft:overworld），用来认同一处的维度字符串
     * @return 改了几处
     */
    public static int toRelative(CompoundTag root, BoundingBox box, String dim) {
        root.remove(MARK);
        Scan s = new Scan(box.inflatedBy(MARGIN), new BlockPos(box.minX(), box.minY(), box.minZ()), dim);
        s.compound(root, new ArrayList<>(), 0);
        if (!s.marks.isEmpty()) {
            root.put(MARK, s.marks);
        }
        return s.marks.size();
    }

    private static final class Scan {
        final BoundingBox area;
        final BlockPos min;
        final String dim;
        final ListTag marks = new ListTag();

        Scan(BoundingBox area, BlockPos min, String dim) {
            this.area = area;
            this.min = min;
            this.dim = dim;
        }

        boolean inside(int x, int y, int z) {
            return area.isInside(x, y, z);
        }

        void compound(CompoundTag c, List<String> path, int depth) {
            if (depth > MAX_DEPTH) {
                return;
            }
            // 前缀 + X/Y/Z 三个 int
            for (String k : List.copyOf(c.getAllKeys())) {
                if (k.isEmpty() || k.charAt(k.length() - 1) != 'X' || !c.contains(k, Tag.TAG_INT)) {
                    continue;
                }
                String pre = k.substring(0, k.length() - 1);
                if (!c.contains(pre + "Y", Tag.TAG_INT) || !c.contains(pre + "Z", Tag.TAG_INT)) {
                    continue;
                }
                int x = c.getInt(pre + "X");
                int y = c.getInt(pre + "Y");
                int z = c.getInt(pre + "Z");
                if (!inside(x, y, z)) {
                    continue;
                }
                c.putInt(pre + "X", x - min.getX());
                c.putInt(pre + "Y", y - min.getY());
                c.putInt(pre + "Z", z - min.getZ());
                mark(path, pre, KIND_XYZ, c);
            }
            for (String k : List.copyOf(c.getAllKeys())) {
                if (depth == 0 && k.equals(MARK)) {
                    continue;
                }
                Tag t = c.get(k);
                List<String> sub = child(path, "." + k);
                if (t instanceof IntArrayTag ia) {
                    int[] v = ia.getAsIntArray();
                    if (v.length == 3 && inside(v[0], v[1], v[2])) {
                        c.putIntArray(k, new int[]{v[0] - min.getX(), v[1] - min.getY(), v[2] - min.getZ()});
                        mark(sub, null, KIND_INTS, c);
                    }
                } else if (t instanceof LongTag lt && longKey(k)) {
                    BlockPos p = BlockPos.of(lt.getAsLong());
                    if (inside(p.getX(), p.getY(), p.getZ())) {
                        c.putLong(k, p.subtract(min).asLong());
                        mark(sub, null, KIND_LONG, c);
                    }
                } else if (t instanceof CompoundTag cc) {
                    compound(cc, sub, depth + 1);
                } else if (t instanceof ListTag lt) {
                    list(lt, sub, depth + 1);
                }
            }
        }

        void list(ListTag l, List<String> path, int depth) {
            if (depth > MAX_DEPTH) {
                return;
            }
            for (int i = 0; i < l.size(); i++) {
                Tag t = l.get(i);
                List<String> sub = child(path, "#" + i);
                if (t instanceof IntArrayTag ia) {
                    int[] v = ia.getAsIntArray();
                    if (v.length == 3 && inside(v[0], v[1], v[2])) {
                        l.set(i, new IntArrayTag(new int[]{v[0] - min.getX(), v[1] - min.getY(), v[2] - min.getZ()}));
                        mark(sub, null, KIND_INTS, null);
                    }
                } else if (t instanceof CompoundTag cc) {
                    compound(cc, sub, depth + 1);
                } else if (t instanceof ListTag ll) {
                    list(ll, sub, depth + 1);
                }
            }
        }

        /** 记一处：路径（xyz 指向复合标签本身，其余指向值）、写法、同处要换的维度键。 */
        void mark(List<String> path, @Nullable String prefix, String kind, @Nullable CompoundTag holder) {
            CompoundTag m = new CompoundTag();
            ListTag p = new ListTag();
            for (String seg : path) {
                p.add(StringTag.valueOf(seg));
            }
            m.put("p", p);
            m.putString("t", kind);
            if (prefix != null) {
                m.putString("k", prefix);
            }
            if (holder != null) {
                ListTag d = new ListTag();
                for (String k : holder.getAllKeys()) {
                    if (holder.contains(k, Tag.TAG_STRING) && k.toLowerCase(Locale.ROOT).contains("dim")
                            && holder.getString(k).equals(dim)) {
                        d.add(StringTag.valueOf(k));
                    }
                }
                if (!d.isEmpty()) {
                    m.put("d", d);
                }
            }
            marks.add(m);
        }
    }

    private static boolean longKey(String k) {
        String l = k.toLowerCase(Locale.ROOT);
        return l.contains("pos") || l.contains("home");
    }

    private static List<String> child(List<String> path, String seg) {
        List<String> out = new ArrayList<>(path.size() + 1);
        out.addAll(path);
        out.add(seg);
        return out;
    }

    // ================================================================ 放置

    /**
     * 放置：按标记表把相对坐标换回世界坐标、维度字符串换成 dim，再去掉标记表。没有标记表直接返回 0。
     * 标记指的位置不在了（数据修复改了结构）就跳过那一处，不报错。
     *
     * @return 换了几处
     */
    public static int toWorld(CompoundTag root, Mapper mapper, String dim) {
        if (!root.contains(MARK, Tag.TAG_LIST)) {
            return 0;
        }
        ListTag marks = root.getList(MARK, Tag.TAG_COMPOUND);
        root.remove(MARK);
        int n = 0;
        int[] v = new int[3];
        for (int i = 0; i < marks.size(); i++) {
            CompoundTag m = marks.getCompound(i);
            ListTag pl = m.getList("p", Tag.TAG_STRING);
            List<String> path = new ArrayList<>(pl.size());
            for (int j = 0; j < pl.size(); j++) {
                path.add(pl.getString(j));
            }
            String kind = m.getString("t");
            CompoundTag holder;
            if (KIND_XYZ.equals(kind)) {
                if (!(resolve(root, path) instanceof CompoundTag c)) {
                    continue;
                }
                String pre = m.getString("k");
                if (!c.contains(pre + "X", Tag.TAG_INT) || !c.contains(pre + "Y", Tag.TAG_INT)
                        || !c.contains(pre + "Z", Tag.TAG_INT)) {
                    continue;
                }
                v[0] = c.getInt(pre + "X");
                v[1] = c.getInt(pre + "Y");
                v[2] = c.getInt(pre + "Z");
                mapper.map(v);
                c.putInt(pre + "X", v[0]);
                c.putInt(pre + "Y", v[1]);
                c.putInt(pre + "Z", v[2]);
                holder = c;
            } else {
                if (path.isEmpty()) {
                    continue;
                }
                Tag parent = resolve(root, path.subList(0, path.size() - 1));
                String last = path.get(path.size() - 1);
                Tag cur = step(parent, last);
                if (KIND_INTS.equals(kind) && cur instanceof IntArrayTag ia && ia.size() == 3) {
                    int[] a = ia.getAsIntArray();
                    v[0] = a[0];
                    v[1] = a[1];
                    v[2] = a[2];
                    mapper.map(v);
                    IntArrayTag out = new IntArrayTag(new int[]{v[0], v[1], v[2]});
                    if (parent instanceof CompoundTag pc) {
                        pc.put(last.substring(1), out);
                    } else if (parent instanceof ListTag pl2) {
                        pl2.set(Integer.parseInt(last.substring(1)), out);
                    }
                } else if (KIND_LONG.equals(kind) && cur instanceof LongTag lt && parent instanceof CompoundTag pc) {
                    BlockPos p = BlockPos.of(lt.getAsLong());
                    v[0] = p.getX();
                    v[1] = p.getY();
                    v[2] = p.getZ();
                    mapper.map(v);
                    pc.putLong(last.substring(1), BlockPos.asLong(v[0], v[1], v[2]));
                } else {
                    continue;
                }
                holder = parent instanceof CompoundTag pc ? pc : null;
            }
            n++;
            if (holder != null) {
                ListTag d = m.getList("d", Tag.TAG_STRING);
                for (int j = 0; j < d.size(); j++) {
                    if (holder.contains(d.getString(j), Tag.TAG_STRING)) {
                        holder.putString(d.getString(j), dim);
                    }
                }
            }
        }
        return n;
    }

    // ================================================================ 旧模板升级

    /** 原版在这个数据版本（BlockPosFormatAndRenamesFix）把下面几个坐标键改了名、从 {X,Y,Z} 改成 int 数组。 */
    public static final int POS_FORMAT_VERSION = 3813;
    private static final Set<String> PATROLLING = Set.of("minecraft:witch", "minecraft:ravager",
            "minecraft:pillager", "minecraft:illusioner", "minecraft:evoker", "minecraft:vindicator");

    /**
     * 低于 {@link #POS_FORMAT_VERSION} 的模板，在 DataFixer 改实体之前把标记表里指向这几个旧键的项改成新键、按 int 数组记，
     * 不然升级后标记找不到位置，拴绳结、蜂巢、巡逻目标就停在相对坐标上（指向世界原点附近）。
     * 改名表照原版 BlockPosFormatAndRenamesFix 抄，只管实体；乘客（Passengers 下）按各自的 id 判。
     */
    public static void upgradeMarks(CompoundTag root) {
        if (!root.contains(MARK, Tag.TAG_LIST)) {
            return;
        }
        ListTag marks = root.getList(MARK, Tag.TAG_COMPOUND);
        for (int i = 0; i < marks.size(); i++) {
            CompoundTag m = marks.getCompound(i);
            if (!KIND_XYZ.equals(m.getString("t")) || !m.getString("k").isEmpty()) {
                continue;
            }
            ListTag pl = m.getList("p", Tag.TAG_STRING);
            if (pl.isEmpty()) {
                continue;
            }
            List<String> path = new ArrayList<>(pl.size());
            for (int j = 0; j < pl.size(); j++) {
                path.add(pl.getString(j));
            }
            String last = path.get(path.size() - 1);
            if (!(resolve(root, path.subList(0, path.size() - 1)) instanceof CompoundTag owner)) {
                continue;
            }
            String renamed = renamedPosKey(owner.getString("id"), last);
            if (renamed == null) {
                continue;
            }
            ListTag np = new ListTag();
            for (int j = 0; j < path.size() - 1; j++) {
                np.add(StringTag.valueOf(path.get(j)));
            }
            np.add(StringTag.valueOf("." + renamed));
            m.put("p", np);
            m.putString("t", KIND_INTS);
            m.remove("k");
        }
    }

    @Nullable
    private static String renamedPosKey(String id, String seg) {
        return switch (seg) {
            case ".Leash" -> "leash";
            case ".HivePos" -> id.equals("minecraft:bee") ? "hive_pos" : null;
            case ".FlowerPos" -> id.equals("minecraft:bee") ? "flower_pos" : null;
            case ".BeamTarget" -> id.equals("minecraft:end_crystal") ? "beam_target" : null;
            case ".WanderTarget" -> id.equals("minecraft:wandering_trader") ? "wander_target" : null;
            case ".PatrolTarget" -> PATROLLING.contains(id) ? "patrol_target" : null;
            default -> null;
        };
    }

    @Nullable
    private static Tag resolve(Tag root, List<String> path) {
        Tag cur = root;
        for (String seg : path) {
            cur = step(cur, seg);
            if (cur == null) {
                return null;
            }
        }
        return cur;
    }

    @Nullable
    private static Tag step(@Nullable Tag cur, String seg) {
        if (seg.isEmpty() || cur == null) {
            return null;
        }
        if (seg.charAt(0) == '.' && cur instanceof CompoundTag c) {
            return c.get(seg.substring(1));
        }
        if (seg.charAt(0) == '#' && cur instanceof ListTag l) {
            try {
                int i = Integer.parseInt(seg.substring(1));
                return i >= 0 && i < l.size() ? l.get(i) : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
