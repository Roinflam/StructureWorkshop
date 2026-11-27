package pers.roinflam.structworkshop.data;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 一个玩家的选区：所在维度加两个对角点（都可能还没设）。
 * 伸缩 / 平移都保留「点 1 / 点 2」各自是哪个角，只改被动到的那个面所在的点；选区不完整时这些操作原样返回。
 */
public record SelectionBox(ResourceKey<Level> dim, @Nullable BlockPos p1, @Nullable BlockPos p2) {

    public boolean complete() {
        return p1 != null && p2 != null;
    }

    /** 包含两个点的最小包围盒（含边界方块）；选区不完整时抛异常。 */
    public BoundingBox box() {
        if (p1 == null || p2 == null) {
            throw new IllegalStateException("selection incomplete");
        }
        return BoundingBox.fromCorners(p1, p2);
    }

    public Vec3i size() {
        BoundingBox b = box();
        return new Vec3i(b.getXSpan(), b.getYSpan(), b.getZSpan());
    }

    public long volume() {
        Vec3i s = size();
        return (long) s.getX() * s.getY() * s.getZ();
    }

    /** which 为 0 设点 1，为 1 设点 2。 */
    public SelectionBox withPoint(int which, BlockPos pos) {
        return which == 0 ? new SelectionBox(dim, pos, p2) : new SelectionBox(dim, p1, pos);
    }

    /** 把朝 dir 的那个面向外推 n 格。 */
    public SelectionBox expand(Direction dir, int n) {
        if (!complete() || n == 0) {
            return this;
        }
        return moveFace(dir, n);
    }

    /** 把朝 dir 的那个面向里收 n 格，最多收到只剩一格厚。 */
    public SelectionBox contract(Direction dir, int n) {
        if (!complete() || n == 0) {
            return this;
        }
        int span = axisValue(size(), dir.getAxis());
        return moveFace(dir, -Math.min(n, span - 1));
    }

    /** 整个选区朝 dir 平移 n 格。 */
    public SelectionBox shift(Direction dir, int n) {
        if (!complete() || n == 0) {
            return this;
        }
        BlockPos d = new BlockPos(dir.getStepX() * n, dir.getStepY() * n, dir.getStepZ() * n);
        return new SelectionBox(dim, p1.offset(d), p2.offset(d));
    }

    /** 竖直方向直接扩到 [minY, maxY]（下面那个点放 minY，上面那个点放 maxY）。 */
    public SelectionBox expandVertical(int minY, int maxY) {
        if (!complete()) {
            return this;
        }
        boolean p1Lower = p1.getY() <= p2.getY();
        BlockPos low = p1Lower ? p1 : p2;
        BlockPos high = p1Lower ? p2 : p1;
        low = new BlockPos(low.getX(), minY, low.getZ());
        high = new BlockPos(high.getX(), maxY, high.getZ());
        return p1Lower ? new SelectionBox(dim, low, high) : new SelectionBox(dim, high, low);
    }

    private static int axisValue(Vec3i v, Direction.Axis axis) {
        return axis.choose(v.getX(), v.getY(), v.getZ());
    }

    /** 朝正方向的面属于该轴上较大的点（相等取点 2），负方向属于较小的点（相等取点 1）；amount 为负是收缩。 */
    private SelectionBox moveFace(Direction dir, int amount) {
        Direction.Axis axis = dir.getAxis();
        boolean positive = dir.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        int a1 = axisValue(p1, axis), a2 = axisValue(p2, axis);
        boolean moveP1 = positive ? a1 > a2 : a1 <= a2;
        int delta = positive ? amount : -amount;
        BlockPos d = new BlockPos(axis == Direction.Axis.X ? delta : 0, axis == Direction.Axis.Y ? delta : 0,
                axis == Direction.Axis.Z ? delta : 0);
        return moveP1 ? new SelectionBox(dim, p1.offset(d), p2) : new SelectionBox(dim, p1, p2.offset(d));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceKey(dim);
        buf.writeNullable(p1, FriendlyByteBuf::writeBlockPos);
        buf.writeNullable(p2, FriendlyByteBuf::writeBlockPos);
    }

    public static SelectionBox read(FriendlyByteBuf buf) {
        ResourceKey<Level> dim = buf.readResourceKey(Registries.DIMENSION);
        BlockPos p1 = buf.readNullable(FriendlyByteBuf::readBlockPos);
        BlockPos p2 = buf.readNullable(FriendlyByteBuf::readBlockPos);
        return new SelectionBox(dim, p1, p2);
    }
}
