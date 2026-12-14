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

public record SelectionBox(ResourceKey<Level> dim, @Nullable BlockPos p1, @Nullable BlockPos p2) {

    public boolean complete() {
        return p1 != null && p2 != null;
    }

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

    public SelectionBox withPoint(int which, BlockPos pos) {
        return which == 0 ? new SelectionBox(dim, pos, p2) : new SelectionBox(dim, p1, pos);
    }

    public SelectionBox expand(Direction dir, int n) {
        if (!complete() || n == 0) {
            return this;
        }
        return moveFace(dir, n);
    }

    public SelectionBox contract(Direction dir, int n) {
        if (!complete() || n == 0) {
            return this;
        }
        int span = axisValue(size(), dir.getAxis());
        return moveFace(dir, -Math.min(n, span - 1));
    }

    public SelectionBox shift(Direction dir, int n) {
        if (!complete() || n == 0) {
            return this;
        }
        BlockPos d = new BlockPos(dir.getStepX() * n, dir.getStepY() * n, dir.getStepZ() * n);
        return new SelectionBox(dim, p1.offset(d), p2.offset(d));
    }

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

    // 朝正方向的面属于该轴上较大的点（相等取点 2），负方向属于较小的点（相等取点 1）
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
