package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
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
                Transformer t = transformer(be.getClass());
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
    private static Transformer transformer(Class<?> beClass) {
        if (!transformerTried) {
            synchronized (CreateCompat.class) {
                if (!transformerTried) {
                    try {
                        Class<?> c = Class.forName(TRANSFORM, true, beClass.getClassLoader());
                        transformer = new Transformer(
                                c.getConstructor(BlockPos.class, Direction.Axis.class, Rotation.class, Mirror.class),
                                c.getMethod("apply", BlockEntity.class));
                    } catch (Throwable e) {
                        LOGGER.warn("Create is installed but its StructureTransform was not found; rotated Create machines keep their saved offsets", e);
                    }
                    transformerTried = true;
                }
            }
        }
        return transformer;
    }

    private record Transformer(Constructor<?> create, Method apply) {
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
