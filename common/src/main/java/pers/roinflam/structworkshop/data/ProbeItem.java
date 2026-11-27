package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 探测结果里一个文件 / 结构的概况（设计 15.5）：尺寸、非空气格数、缺失方块几种几格。读不出时 ok 为 false，
 * error 是语言键（不带 structworkshop. 前缀），其余为 0。
 */
public record ProbeItem(String name, boolean ok, String error, int sizeX, int sizeY, int sizeZ, int blocks,
                        int missingKinds, int missingBlocks) {
    public static final int MAX_NAME = 256, MAX_ERROR = 128;

    public static ProbeItem failed(String name, String error) {
        return new ProbeItem(Wire.clip(name, MAX_NAME), false, Wire.clip(error, MAX_ERROR), 0, 0, 0, 0, 0, 0);
    }

    /** 格数按 long 算，进包时夹到 int 上限（设计 15.9 的 3-9）。 */
    public static ProbeItem of(String name, int sx, int sy, int sz, long blocks, int missingKinds,
                               long missingBlocks) {
        return new ProbeItem(Wire.clip(name, MAX_NAME), true, "", sx, sy, sz, Wire.clampInt(blocks), missingKinds,
                Wire.clampInt(missingBlocks));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(name, MAX_NAME);
        buf.writeBoolean(ok);
        buf.writeUtf(error, MAX_ERROR);
        buf.writeVarInt(sizeX);
        buf.writeVarInt(sizeY);
        buf.writeVarInt(sizeZ);
        buf.writeVarInt(blocks);
        buf.writeVarInt(missingKinds);
        buf.writeVarInt(missingBlocks);
    }

    public static ProbeItem read(FriendlyByteBuf buf) {
        String name = buf.readUtf(MAX_NAME);
        boolean ok = buf.readBoolean();
        String error = buf.readUtf(MAX_ERROR);
        return new ProbeItem(name, ok, error, buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt());
    }
}
