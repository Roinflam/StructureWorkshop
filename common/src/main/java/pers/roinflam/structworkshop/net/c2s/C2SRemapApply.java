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

/**
 * 按规则导入 / 处理一批（设计 15.4「网络流程」、15.5 第 43 号），回
 * {@link pers.roinflam.structworkshop.net.s2c.S2CRemapResult}。rulesJson 用 {@code RemapRule.toJson} 写，
 * 界面列出的每一种都要带上（保留的是 null）。names 和 rulesJson 合计超过 {@link #MAX_INLINE_BYTES} 时写端不发：
 * 规则表先分片上传（{@code UploadKind.EDIT}），这里 rulesJson 留空、uploadId 填上传号。
 */
public record C2SRemapApply(int reqId, RemapSource source, List<String> names, String rulesJson, int uploadId) {
    public static final int MAX_NAMES = C2SRemapProbe.MAX_NAMES, MAX_NAME_BYTES = C2SRemapProbe.MAX_NAME_BYTES;
    public static final int MAX_INLINE_BYTES = 30000;

    public C2SRemapApply {
        names = List.copyOf(names);
    }

    /** names 和 rulesJson 的 UTF-8 字节数之和；超过 {@link #MAX_INLINE_BYTES} 就得走上传。 */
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

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
