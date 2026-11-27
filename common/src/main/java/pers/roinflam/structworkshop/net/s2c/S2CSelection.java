package pers.roinflam.structworkshop.net.s2c;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.SelectionBox;

/** 选区变化、登录、换维度时下发当前选区；两个点都可能没设。 */
public record S2CSelection(ResourceKey<Level> dim, @Nullable BlockPos p1, @Nullable BlockPos p2) {
    public void write(FriendlyByteBuf buf) {
        buf.writeResourceKey(dim);
        buf.writeNullable(p1, (b, p) -> b.writeBlockPos(p));
        buf.writeNullable(p2, (b, p) -> b.writeBlockPos(p));
    }

    public static S2CSelection read(FriendlyByteBuf buf) {
        ResourceKey<Level> dim = buf.readResourceKey(Registries.DIMENSION);
        BlockPos p1 = buf.readNullable(b -> b.readBlockPos());
        BlockPos p2 = buf.readNullable(b -> b.readBlockPos());
        return new S2CSelection(dim, p1, p2);
    }

    /** 转成选区对象。 */
    public SelectionBox toBox() {
        return new SelectionBox(dim, p1, p2);
    }

    /** 客户端收到：直接交给接收接口。 */
    public void handle() {
        SwClientServices.selection().onSelection(this);
    }
}
