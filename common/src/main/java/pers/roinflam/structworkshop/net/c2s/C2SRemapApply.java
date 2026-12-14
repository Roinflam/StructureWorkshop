package pers.roinflam.structworkshop.net.c2s;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

// names 和 rulesJson 合计超过 MAX_INLINE_BYTES 时写端不发：规则表先分片上传（UploadKind.EDIT），这里 rulesJson 留空、uploadId 填上传号。
// 界面列出的每一种规则都要带上，保留的写 null。
public record C2SRemapApply(int reqId, RemapSource source, List<String> names, String rulesJson, int uploadId) {
    public static final int MAX_NAMES = C2SRemapProbe.MAX_NAMES, MAX_NAME_BYTES = C2SRemapProbe.MAX_NAME_BYTES;
    public static final int MAX_INLINE_BYTES = 30000;

    public C2SRemapApply {
        names = List.copyOf(names);
    }

    public static int inlineBytes(List<String> names, String rulesJson) {
        int n = rulesJson.getBytes(StandardCharsets.UTF_8).length;
        for (String s : names) {
            n += s.getBytes(StandardCharsets.UTF_8).length;
        }
        return n;
    }

    public void write(FriendlyByteBuf buf) {
        if (inlineBytes(names, rulesJson) > MAX_INLINE_BYTES) {
            // 32 个最长的名字加 30000 字节的规则会超过客户端包 32767 字节的上限
            throw new EncoderException("names and rules exceed " + MAX_INLINE_BYTES + " bytes");
        }
        buf.writeVarInt(reqId);
        buf.writeEnum(source);
        Wire.writeList(buf, names, MAX_NAMES, (b, s) -> NetIo.writeUtfBytes(b, s, MAX_NAME_BYTES));
        NetIo.writeUtfBytes(buf, rulesJson, MAX_INLINE_BYTES);
        buf.writeVarInt(uploadId);
    }

    public static C2SRemapApply read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        RemapSource source = NetIo.readEnum(buf, RemapSource.class);
        List<String> names = Wire.readList(buf, MAX_NAMES, b -> NetIo.readUtfBytes(b, MAX_NAME_BYTES));
        String rules = NetIo.readUtfBytes(buf, MAX_INLINE_BYTES);
        if (inlineBytes(names, rules) > MAX_INLINE_BYTES) {
            throw new DecoderException("names and rules exceed " + MAX_INLINE_BYTES + " bytes");
        }
        return new C2SRemapApply(reqId, source, names, rules, buf.readVarInt());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
