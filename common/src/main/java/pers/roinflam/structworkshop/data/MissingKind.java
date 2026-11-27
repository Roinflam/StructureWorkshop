package pers.roinflam.structworkshop.data;

import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 探测合并后的一种缺失方块（设计 15.5）：原名、一共几格、出现在几个文件 / 结构里、记住的处理。
 * action 是 REPLACE 时 to 非空，其余为空。
 */
public record MissingKind(String name, int blocks, int sources, RemapAction action, @Nullable ResourceLocation to) {
    public static final int MAX_NAME = RemapRule.MAX_NAME, MAX_ID = 256;

    public MissingKind {
        if ((action == RemapAction.REPLACE) != (to != null)) {
            throw new IllegalArgumentException("target must be set exactly for REPLACE");
        }
    }

    public static MissingKind of(String name, long blocks, int sources, @Nullable RemapRule remembered) {
        RemapRule r = remembered == null ? RemapRule.KEEP : remembered;
        return new MissingKind(name, Wire.clampInt(blocks), sources, r.action(), r.to());
    }

    public RemapRule remembered() {
        return new RemapRule(action, to);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(name, MAX_NAME);
        buf.writeVarInt(blocks);
        buf.writeVarInt(sources);
        buf.writeEnum(action);
        buf.writeBoolean(to != null);
        if (to != null) {
            buf.writeUtf(to.toString(), MAX_ID);
        }
    }

    public static MissingKind read(FriendlyByteBuf buf) {
        String name = buf.readUtf(MAX_NAME);
        int blocks = buf.readVarInt();
        int sources = buf.readVarInt();
        RemapAction action = Wire.readEnum(buf, RemapAction.class);
        ResourceLocation to = null;
        if (buf.readBoolean()) {
            String s = buf.readUtf(MAX_ID);
            to = ResourceLocation.tryParse(s);
            if (to == null) {
                throw new io.netty.handler.codec.DecoderException("bad block id: " + s);
            }
        }
        try {
            return new MissingKind(name, blocks, sources, action, to);
        } catch (IllegalArgumentException e) {
            throw new io.netty.handler.codec.DecoderException(e.getMessage());
        }
    }
}
