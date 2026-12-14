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

// 拴绳、蜜蜂 HivePos、Brain 记忆里的 GlobalPos 这类绝对坐标，换地方生成后还指着抓取时的位置。
// 抓取时把抓取盒外扩 MARGIN 格内的坐标改记成相对模板最小角并挂标记表 MARK，放置时变换回世界坐标；long 只认键名含 pos 或 home 的（随便一个 long 都能解成坐标）。
public final class EntityCoords {
    public static final String MARK = "structworkshop:rel";
    /** 抓取盒向外扩几格以内的坐标算「结构里的」：家、巡逻点常在建筑边上一点。 */
    public static final int MARGIN = 8;
    private static final int MAX_DEPTH = 24;

    private static final String KIND_XYZ = "xyz";
    private static final String KIND_INTS = "ints";
    private static final String KIND_LONG = "long";

    private EntityCoords() {
    }

    @FunctionalInterface
    public interface Mapper {
        void map(int[] xyz);
    }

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

    // 标记指的位置不在了（数据修复改了结构）就跳过那一处，不报错。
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
