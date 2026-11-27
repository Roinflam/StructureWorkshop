package pers.roinflam.structworkshop.data;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 容器清单里的一项（设计 15.3「容器清单」、15.5 第 40 号）：模板坐标、方块、能不能用战利品表、
 * Items 里几格、各格数量之和、模板里自带的战利品表（没有是空串）。
 * block 和 table 都是 ResourceLocation 写法（只有 ASCII），各不超过 {@link #MAX_ID} 个字符。
 */
public record ContainerInfo(BlockPos pos, ResourceLocation block, boolean lootable, int stacks, int count,
                            String table) {
    public static final int MAX_ID = 256;

    public ContainerInfo withLootable(boolean v) {
        return v == lootable ? this : new ContainerInfo(pos, block, v, stacks, count, table);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(pos.getX());
        buf.writeVarInt(pos.getY());
        buf.writeVarInt(pos.getZ());
        buf.writeUtf(block.toString(), MAX_ID);
        buf.writeBoolean(lootable);
        buf.writeVarInt(stacks);
        buf.writeVarInt(count);
        buf.writeUtf(table, MAX_ID);
    }

    public static ContainerInfo read(FriendlyByteBuf buf) {
        BlockPos pos = new BlockPos(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        String b = buf.readUtf(MAX_ID);
        ResourceLocation block = ResourceLocation.tryParse(b);
        if (block == null) {
            throw new io.netty.handler.codec.DecoderException("bad block id: " + b);
        }
        boolean lootable = buf.readBoolean();
        int stacks = buf.readVarInt();
        int count = buf.readVarInt();
        return new ContainerInfo(pos, block, lootable, stacks, count, buf.readUtf(MAX_ID));
    }
}
