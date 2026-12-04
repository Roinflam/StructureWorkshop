package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.template.EntityCoords;

/**
 * 机械动力（Create）的方块实体照它自己的蓝图炮放置的做法载入，全反射，没装时什么都不做。
 * <p>
 * 动力方块存着带方向的转速、动力源的绝对坐标和网络编号，换个位置或转个方向载入后，
 * 动力网络重算时会判成转速冲突把发电方块弹掉，或者因为动力源坐标指空而整条线停转。
 * 蓝图炮的做法是载入前调 {@code warnOfMovement()}，让它不读这些运行时数据，第一次 tick 时自己重新连网络；
 * 放置有旋转 / 镜像时再用 {@code StructureTransform.apply(BlockEntity)} 转动力臂点位这类相对坐标。
 * 发电方块另有记住「已经启动过」的数据，原样留着就不会再启动，载入前一并去掉。
 */
public final class CreateCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PKG = "com.simibubi.create.";
    private static final String KINETIC = PKG + "content.kinetics.base.KineticBlockEntity";
    private static final String GENERATING = PKG + "content.kinetics.base.GeneratingKineticBlockEntity";
    private static final String WATER_WHEEL = PKG + "content.kinetics.waterwheel.WaterWheelBlockEntity";
    private static final String POWERED_SHAFT = PKG + "content.kinetics.steamEngine.PoweredShaftBlockEntity";
    private static final String TRANSFORM = PKG + "content.contraptions.StructureTransform";
    private static final String TRANSFORMABLE_BE = PKG + "api.contraption.transformable.TransformableBlockEntity";
    private static final String TRANSFORMERS = PKG + "api.contraption.transformable.MovedBlockTransformerRegistries";

    private static final ClassValue<Hooks> HOOKS = new ClassValue<>() {
        @Override
        protected Hooks computeValue(Class<?> type) {
            return Hooks.of(type);
        }
    };

    private static volatile boolean warned;
    @Nullable
    private static volatile Transformer transformer;
    private static volatile boolean transformerTried;

    private CreateCompat() {
    }

    /** {@code be.load(nbt)} 之前调；nbt 是要载入的那份拷贝，会被改。 */
    public static void beforeLoad(BlockEntity be, CompoundTag nbt) {
        Hooks h = HOOKS.get(be.getClass());
        if (!h.create) {
            return;
        }
        try {
            if (h.waterWheel) {
                nbt.remove("FlowScore");
            }
            if (h.poweredShaft) {
                nbt.remove("EnginePos");
                nbt.remove("EnginePower");
                nbt.remove("Direction");
            }
            if (h.warnOfMovement != null) {
                h.warnOfMovement.invoke(be);
            }
        } catch (Throwable e) {
            warn(e);
        }
    }

    /** {@code be.load(nbt)} 之后调。 */
    public static void afterLoad(BlockEntity be, Rotation rot, Mirror mir) {
        Hooks h = HOOKS.get(be.getClass());
        if (!h.create) {
            return;
        }
        try {
            if (h.reActivateSource != null) {
                h.reActivateSource.setBoolean(be, true);
            }
            if (rot != Rotation.NONE || mir != Mirror.NONE) {
                Transformer t = transformer(be.getClass().getClassLoader());
                if (t != null) {
                    t.apply.invoke(t.create.newInstance(BlockPos.ZERO, Direction.Axis.Y, rot, mir), be);
                }
            }
        } catch (Throwable e) {
            warn(e);
        }
    }

    /**
     * 挂在轴承、活塞这类控制方块上的装置实体：读档时按 {@code ControllerRelative + 所在格} 找控制方块，找不到就整个删掉。
     * 它的位置在格子的角上，按点旋转会落到隔壁一格，所以按格子换算，并把这个偏移和 Contraption.Anchor 一起转过去。
     * 先用 {@link #isControlledContraption} 判断；nbt 会被改，传拷贝。
     */
    public static boolean isControlledContraption(CompoundTag nbt) {
        return readPos(nbt, "ControllerRelative") != null;
    }

    public static Vec3 reanchorContraption(CompoundTag nbt, BlockPos localCell, Vec3 localPos, EntityCoords.Mapper toWorld) {
        int[] rel = readPos(nbt, "ControllerRelative");
        int[] cell = {localCell.getX(), localCell.getY(), localCell.getZ()};
        toWorld.map(cell);
        int[] ctrl = {localCell.getX() + rel[0], localCell.getY() + rel[1], localCell.getZ() + rel[2]};
        toWorld.map(ctrl);
        writePos(nbt, "ControllerRelative", ctrl[0] - cell[0], ctrl[1] - cell[1], ctrl[2] - cell[2]);
        ListTag oldPos = nbt.getList("Pos", Tag.TAG_DOUBLE);
        // 结构工坊自己抓的模板里 Anchor 已记成相对坐标，放置时由 EntityCoords 换算
        if (!nbt.contains(EntityCoords.MARK) && nbt.contains("Contraption", Tag.TAG_COMPOUND) && oldPos.size() == 3) {
            CompoundTag c = nbt.getCompound("Contraption");
            int[] anchor = readPos(c, "Anchor");
            if (anchor != null) {
                int[] a = {
                        localCell.getX() + anchor[0] - Mth.floor(oldPos.getDouble(0)),
                        localCell.getY() + anchor[1] - Mth.floor(oldPos.getDouble(1)),
                        localCell.getZ() + anchor[2] - Mth.floor(oldPos.getDouble(2))};
                toWorld.map(a);
                writePos(c, "Anchor", a[0], a[1], a[2]);
            }
        }
        // 水平方向的小数部分丢掉：控制方块每 tick 会把装置挪回自己算的位置
        return new Vec3(cell[0], cell[1] + (localPos.y - localCell.getY()), cell[2]);
    }

    /**
     * 装置实体自己存着一份方块列表，坐标相对锚点、方向是组装时的方向，载入后不会再按世界里的方块重算，
     * 所以结构旋转 / 镜像放置时要整份跟着转：方块位置和状态、方块实体数据、座位 / 存储 / 胶水范围等相对坐标，
     * 以及轴承 Facing、活塞 Orientation、转轴 Axis 和角度、矿车装置的 InitialOrientation 和偏航。乘客里的装置一起转。
     * nbt 会被改，传拷贝。
     */
    public static void turnContraptions(CompoundTag entity, Rotation rot, Mirror mir, HolderLookup.Provider registries) {
        if (rot == Rotation.NONE && mir == Mirror.NONE) {
            return;
        }
        Turn t = new Turn(rot, mir, registries);
        HolderGetter<Block> blocks = registries.lookupOrThrow(Registries.BLOCK);
        if (entity.contains("Contraption", Tag.TAG_COMPOUND)) {
            CompoundTag c = entity.getCompound("Contraption");
            if (c.contains("Blocks") && c.contains("Anchor")) {
                try {
                    turnContraption(c, t, blocks);
                    turnEntity(entity, t);
                } catch (Throwable e) {
                    warn(e);
                }
            }
        }
        if (entity.contains("Passengers", Tag.TAG_LIST)) {
            ListTag riders = entity.getList("Passengers", Tag.TAG_COMPOUND);
            for (int i = 0; i < riders.size(); i++) {
                turnContraptions(riders.getCompound(i), rot, mir, registries);
            }
        }
    }

    private static void turnContraption(CompoundTag c, Turn t, HolderGetter<Block> blocks) {
        Tag b = c.get("Blocks");
        if (b instanceof CompoundTag paletted) {
            ListTag pal = paletted.getList("Palette", Tag.TAG_COMPOUND);
            BlockState[] states = new BlockState[pal.size()];
            for (int i = 0; i < pal.size(); i++) {
                BlockState old = NbtUtils.readBlockState(blocks, pal.getCompound(i));
                if (old.isAir() && !pal.getCompound(i).getString("Name").equals("minecraft:air")) {
                    // 读不出来的方块（缺模组）原样留着
                    continue;
                }
                states[i] = t.state(old);
                pal.set(i, NbtUtils.writeBlockState(states[i]));
            }
            ListTag list = paletted.getList("BlockList", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag e = list.getCompound(i);
                BlockPos p = t.cell(BlockPos.of(e.getLong("Pos")));
                e.putLong("Pos", p.asLong());
                int s = e.getInt("State");
                turnBlockData(e, s >= 0 && s < states.length ? states[s] : null, p, t);
            }
        } else if (b instanceof ListTag legacy) {
            for (int i = 0; i < legacy.size(); i++) {
                CompoundTag e = legacy.getCompound(i);
                turnPosIn(e, "Pos", t);
                BlockState st = null;
                if (e.contains("Block", Tag.TAG_COMPOUND)) {
                    BlockState old = NbtUtils.readBlockState(blocks, e.getCompound("Block"));
                    if (!old.isAir()) {
                        st = t.state(old);
                        e.put("Block", NbtUtils.writeBlockState(st));
                    }
                }
                turnBlockData(e, st, BlockPos.ZERO, t);
            }
        }
        for (CompoundTag m : compounds(c, "CapturedMultiblocks")) {
            turnPosIn(m, "Controller", t);
            ListTag parts = m.getList("Parts", Tag.TAG_COMPOUND);
            for (int i = 0; i < parts.size(); i++) {
                CompoundTag part = parts.getCompound(i);
                if (part.contains("Pos")) {
                    turnPosIn(part, "Pos", t);
                } else {
                    parts.set(i, turnPos(part, t));
                }
            }
        }
        for (String key : new String[]{"Actors", "Interactors"}) {
            for (CompoundTag e : compounds(c, key)) {
                turnPosIn(e, "Pos", t);
            }
        }
        ListTag seats = c.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < seats.size(); i++) {
            CompoundTag s = seats.getCompound(i);
            if (s.contains("Pos")) {
                turnPosIn(s, "Pos", t);
            } else {
                seats.set(i, turnPos(s, t));
            }
        }
        for (CompoundTag e : compounds(c, "SubContraptions")) {
            if (e.contains("Location", Tag.TAG_COMPOUND)) {
                CompoundTag loc = e.getCompound("Location");
                turnPosIn(loc, "Pos", t);
                turnDirName(loc, "Face", t);
            }
        }
        for (CompoundTag g : compounds(c, "Superglue")) {
            turnBox(g, t);
        }
        if (c.contains("BoundsFront", Tag.TAG_LIST)) {
            ListTag bb = c.getList("BoundsFront", Tag.TAG_FLOAT);
            if (bb.size() == 6) {
                double[] box = t.box(bb.getFloat(0), bb.getFloat(1), bb.getFloat(2),
                        bb.getFloat(3), bb.getFloat(4), bb.getFloat(5));
                for (int i = 0; i < 6; i++) {
                    bb.set(i, FloatTag.valueOf((float) box[i]));
                }
            }
        }
        for (String key : new String[]{"items", "fluids"}) {
            for (CompoundTag e : compounds(c, key)) {
                turnPosIn(e, "pos", t);
            }
        }
        for (String key : new String[]{"Storage", "FluidStorage"}) {
            for (CompoundTag e : compounds(c, key)) {
                turnPosIn(e, "Pos", t);
            }
        }
        if (c.contains("interactable_positions", Tag.TAG_LIST)) {
            ListTag l = c.getList("interactable_positions", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                l.set(i, turnPos(l.getCompound(i), t));
            }
        }
        // 轴承 / 稳定轴承 / 龙门是 Facing，发条轴承是小写 facing，活塞是 Orientation，都是 3D 方向编号
        for (String key : new String[]{"Facing", "facing", "Orientation"}) {
            if (c.contains(key, Tag.TAG_INT)) {
                c.putInt(key, t.dir(Direction.from3DDataValue(c.getInt(key))).get3DDataValue());
            }
        }
    }

    /** 装置实体本身：转轴和角度（轴承类），起始朝向和偏航（矿车类）。 */
    private static void turnEntity(CompoundTag e, Turn t) {
        if (e.contains("Axis", Tag.TAG_STRING)) {
            Direction.Axis axis = Direction.Axis.byName(e.getString("Axis").toLowerCase(Locale.ROOT));
            if (axis != null) {
                Direction pos = t.dir(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE));
                e.putString("Axis", pos.getAxis().name());
                // 转角绕新轴的正方向量；新轴反了或者镜像了，角度取反
                int sign = pos.getAxisDirection() == Direction.AxisDirection.POSITIVE ? t.det : -t.det;
                if (e.contains("Angle")) {
                    e.putFloat("Angle", sign * e.getFloat("Angle"));
                }
            }
        }
        boolean oriented = e.contains("InitialOrientation", Tag.TAG_STRING) || e.contains("Yaw");
        if (oriented) {
            Direction init = e.contains("InitialOrientation", Tag.TAG_STRING)
                    ? Direction.byName(e.getString("InitialOrientation").toLowerCase(Locale.ROOT)) : null;
            float initYaw = (init != null && init.getAxis().isHorizontal() ? init : Direction.SOUTH).toYRot();
            float newInitYaw = initYaw;
            if (init != null && init.getAxis().isHorizontal()) {
                Direction turned = t.dir(init);
                e.putString("InitialOrientation", turned.name());
                newInitYaw = turned.toYRot();
            }
            // 画面上的朝向是 initYaw - yaw；新的起始朝向下保持它（镜像时取反）
            for (String key : new String[]{"Yaw", "ForceYaw"}) {
                if (e.contains(key)) {
                    float yaw = e.getFloat(key);
                    e.putFloat(key, Mth.wrapDegrees(newInitYaw - t.det * (initYaw - yaw)));
                }
            }
            if (e.contains("Pitch")) {
                e.putFloat("Pitch", t.det * e.getFloat("Pitch"));
            }
            if (e.contains("CachedMotion", Tag.TAG_LIST)) {
                ListTag m = e.getList("CachedMotion", Tag.TAG_DOUBLE);
                if (m.size() == 3) {
                    double[] v = t.vec(m.getDouble(0), m.getDouble(2));
                    m.set(0, DoubleTag.valueOf(v[0]));
                    m.set(2, DoubleTag.valueOf(v[1]));
                }
            }
        }
    }

    /**
     * 装置里的方块实体数据：机械动力拆装置时会先按新状态载入、再调 {@code StructureTransform.apply} 转动力臂点位、
     * 仿制方块材质这类方向数据，所以只对它会转的那些方块实体照做一遍，别的原样留着。
     */
    private static void turnBlockData(CompoundTag entry, @Nullable BlockState state, BlockPos at, Turn t) {
        if (state == null || !entry.contains("Data", Tag.TAG_COMPOUND)) {
            return;
        }
        Transformer tf = transformer(CreateCompat.class.getClassLoader());
        if (tf == null) {
            return;
        }
        try {
            CompoundTag data = entry.getCompound("Data");
            BlockEntity be = BlockEntity.loadStatic(at, state, data.copy(), t.registries);
            if (be == null || !tf.transforms(be)) {
                return;
            }
            tf.apply.invoke(t.create(tf), be);
            CompoundTag out = be.saveWithFullMetadata(t.registries);
            for (String k : new String[]{"x", "y", "z"}) {
                if (!data.contains(k)) {
                    out.remove(k);
                }
            }
            entry.put("Data", out);
            if (entry.contains("UpdateTag", Tag.TAG_COMPOUND)) {
                entry.put("UpdateTag", be.getUpdateTag(t.registries));
            }
        } catch (Throwable e) {
            warn(e);
        }
    }

    private static Iterable<CompoundTag> compounds(CompoundTag c, String key) {
        ListTag l = c.getList(key, Tag.TAG_COMPOUND);
        List<CompoundTag> out = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) {
            out.add(l.getCompound(i));
        }
        return out;
    }

    private static void turnPosIn(CompoundTag holder, String key, Turn t) {
        Tag p = holder.get(key);
        if (p != null) {
            holder.put(key, turnPos(p, t));
        }
    }

    /** 坐标可能是 {X,Y,Z}（1.20.1）或三个整数的数组（1.21.1），原样什么格式就写回什么格式。 */
    private static Tag turnPos(Tag p, Turn t) {
        if (p instanceof IntArrayTag a && a.size() == 3) {
            int[] v = a.getAsIntArray();
            BlockPos r = t.cell(new BlockPos(v[0], v[1], v[2]));
            return new IntArrayTag(new int[]{r.getX(), r.getY(), r.getZ()});
        }
        if (p instanceof CompoundTag c && c.contains("X") && c.contains("Z")) {
            BlockPos r = t.cell(new BlockPos(c.getInt("X"), c.getInt("Y"), c.getInt("Z")));
            CompoundTag out = c.copy();
            out.putInt("X", r.getX());
            out.putInt("Y", r.getY());
            out.putInt("Z", r.getZ());
            return out;
        }
        return p;
    }

    private static void turnDirName(CompoundTag holder, String key, Turn t) {
        if (holder.contains(key, Tag.TAG_STRING)) {
            Direction d = Direction.byName(holder.getString(key).toLowerCase(Locale.ROOT));
            if (d != null) {
                holder.putString(key, t.dir(d).name());
            }
        }
    }

    private static void turnBox(CompoundTag g, Turn t) {
        ListTag from = g.getList("From", Tag.TAG_DOUBLE);
        ListTag to = g.getList("To", Tag.TAG_DOUBLE);
        if (from.size() != 3 || to.size() != 3) {
            return;
        }
        double[] box = t.box(from.getDouble(0), from.getDouble(1), from.getDouble(2),
                to.getDouble(0), to.getDouble(1), to.getDouble(2));
        for (int i = 0; i < 3; i++) {
            from.set(i, DoubleTag.valueOf(box[i]));
            to.set(i, DoubleTag.valueOf(box[i + 3]));
        }
    }

    /** 绕原点那一格的旋转 / 镜像，先镜像后旋转，和结构其余部分一样。 */
    private static final class Turn {
        final Rotation rot;
        final Mirror mir;
        final int det;
        final HolderLookup.Provider registries;

        Turn(Rotation rot, Mirror mir, HolderLookup.Provider registries) {
            this.rot = rot;
            this.mir = mir;
            this.det = mir == Mirror.NONE ? 1 : -1;
            this.registries = registries;
        }

        BlockPos cell(BlockPos p) {
            double[] v = vec(p.getX(), p.getZ());
            return new BlockPos((int) v[0], p.getY(), (int) v[1]);
        }

        double[] vec(double x, double z) {
            if (mir == Mirror.LEFT_RIGHT) {
                z = -z;
            } else if (mir == Mirror.FRONT_BACK) {
                x = -x;
            }
            return switch (rot) {
                case CLOCKWISE_90 -> new double[]{-z, x};
                case CLOCKWISE_180 -> new double[]{-x, -z};
                case COUNTERCLOCKWISE_90 -> new double[]{z, -x};
                default -> new double[]{x, z};
            };
        }

        /** 格子坐标的盒子：格 0 占 [0,1]，按格 0 的中心转，再取最小 / 最大。 */
        double[] box(double x0, double y0, double z0, double x1, double y1, double z1) {
            double[] a = vec(x0 - 0.5, z0 - 0.5);
            double[] b = vec(x1 - 0.5, z1 - 0.5);
            return new double[]{Math.min(a[0], b[0]) + 0.5, y0, Math.min(a[1], b[1]) + 0.5,
                    Math.max(a[0], b[0]) + 0.5, y1, Math.max(a[1], b[1]) + 0.5};
        }

        Direction dir(Direction d) {
            return rot.rotate(mir.mirror(d));
        }

        @Nullable
        private Object create;

        /** 机械动力的变换：它给轨道、底盘之类登记了自己的转法，没装时按原版转。 */
        @Nullable
        Object create(Transformer tf) throws ReflectiveOperationException {
            if (create == null) {
                create = tf.create.newInstance(BlockPos.ZERO, Direction.Axis.Y, rot, mir);
            }
            return create;
        }

        BlockState state(BlockState s) {
            Transformer tf = transformer(CreateCompat.class.getClassLoader());
            if (tf != null && tf.applyState != null) {
                try {
                    return (BlockState) tf.applyState.invoke(create(tf), s);
                } catch (Throwable e) {
                    warn(e);
                }
            }
            return s.mirror(mir).rotate(rot);
        }
    }

    @Nullable
    private static int[] readPos(CompoundTag tag, String key) {
        if (tag.contains(key, Tag.TAG_COMPOUND)) {
            CompoundTag p = tag.getCompound(key);
            return new int[]{p.getInt("X"), p.getInt("Y"), p.getInt("Z")};
        }
        if (tag.contains(key, Tag.TAG_INT_ARRAY)) {
            int[] a = tag.getIntArray(key);
            return a.length == 3 ? a.clone() : null;
        }
        return null;
    }

    private static void writePos(CompoundTag tag, String key, int x, int y, int z) {
        if (tag.contains(key, Tag.TAG_INT_ARRAY)) {
            tag.putIntArray(key, new int[]{x, y, z});
            return;
        }
        CompoundTag p = new CompoundTag();
        p.putInt("X", x);
        p.putInt("Y", y);
        p.putInt("Z", z);
        tag.put(key, p);
    }

    private static void warn(Throwable e) {
        if (!warned) {
            warned = true;
            LOGGER.warn("Failed to adjust a Create block entity for structure placement; it may need to be rebuilt by hand", e);
        }
    }

    @Nullable
    private static Transformer transformer(ClassLoader loader) {
        if (!transformerTried) {
            synchronized (CreateCompat.class) {
                if (!transformerTried) {
                    try {
                        Class<?> c = Class.forName(TRANSFORM, true, loader);
                        Method applyState = null;
                        Class<?> transformable = null;
                        Object registry = null;
                        Method lookup = null;
                        try {
                            applyState = c.getMethod("apply", BlockState.class);
                            transformable = Class.forName(TRANSFORMABLE_BE, false, loader);
                            Field field = Class.forName(TRANSFORMERS, true, loader).getField("BLOCK_ENTITY_TRANSFORMERS");
                            registry = field.get(null);
                            // 实现类不是 public，从它身上取的方法在 NeoForge 的模块里调不动，要从接口上取
                            lookup = field.getType().getMethod("get", Object.class);
                        } catch (Throwable e) {
                            LOGGER.warn("Create's contraption transform API was not found; blocks inside rotated contraptions keep their saved facing", e);
                        }
                        transformer = new Transformer(
                                c.getConstructor(BlockPos.class, Direction.Axis.class, Rotation.class, Mirror.class),
                                c.getMethod("apply", BlockEntity.class), applyState, transformable, registry, lookup);
                    } catch (ClassNotFoundException e) {
                        // 没装机械动力
                    } catch (Throwable e) {
                        LOGGER.warn("Create is installed but its StructureTransform was not found; rotated Create machines keep their saved offsets", e);
                    }
                    transformerTried = true;
                }
            }
        }
        return transformer;
    }

    private record Transformer(Constructor<?> create, Method apply, @Nullable Method applyState,
                               @Nullable Class<?> transformable, @Nullable Object registry, @Nullable Method lookup) {
        boolean transforms(BlockEntity be) throws ReflectiveOperationException {
            if (transformable != null && transformable.isInstance(be)) {
                return true;
            }
            return registry != null && lookup != null && lookup.invoke(registry, be.getType()) != null;
        }
    }

    private record Hooks(boolean create, @Nullable Method warnOfMovement, @Nullable Field reActivateSource,
                         boolean waterWheel, boolean poweredShaft) {
        static final Hooks NONE = new Hooks(false, null, null, false, false);

        static Hooks of(Class<?> type) {
            boolean create = false;
            boolean kinetic = false;
            boolean generating = false;
            boolean wheel = false;
            boolean shaft = false;
            for (Class<?> c = type; c != null && c != BlockEntity.class; c = c.getSuperclass()) {
                String n = c.getName();
                if (n.startsWith(PKG)) {
                    create = true;
                }
                kinetic |= n.equals(KINETIC);
                generating |= n.equals(GENERATING);
                wheel |= n.equals(WATER_WHEEL);
                shaft |= n.equals(POWERED_SHAFT);
            }
            if (!create) {
                return NONE;
            }
            Method warn = null;
            Field reactivate = null;
            try {
                if (kinetic) {
                    warn = type.getMethod("warnOfMovement");
                }
                if (generating) {
                    reactivate = type.getField("reActivateSource");
                }
            } catch (Throwable e) {
                LOGGER.warn("Create block entity {} does not look like the version this was written for", type.getName(), e);
            }
            return new Hooks(true, warn, reactivate, wheel, shaft);
        }
    }
}
