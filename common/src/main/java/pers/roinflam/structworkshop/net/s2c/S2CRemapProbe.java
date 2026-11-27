package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.ProbeItem;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/**
 * 回 {@link pers.roinflam.structworkshop.net.c2s.C2SRemapProbe}（设计 15.5 第 42 号）。items 和请求里去重后的
 * names 一一对应、顺序相同；kinds 是合并后的缺失方块表，按格数从多到少，最多 {@link #MAX_KINDS} 种，
 * moreKinds 是没列出的种数（处理时保留原样）。
 */
public record S2CRemapProbe(int reqId, RemapSource source, List<ProbeItem> items, List<MissingKind> kinds,
                            int moreKinds) {
    public static final int MAX_ITEMS = 32, MAX_KINDS = 512;

    public S2CRemapProbe {
        items = List.copyOf(items);
        kinds = List.copyOf(kinds);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(source);
        Wire.writeList(buf, items, MAX_ITEMS, (b, i) -> i.write(b));
        Wire.writeList(buf, kinds, MAX_KINDS, (b, k) -> k.write(b));
        buf.writeVarInt(moreKinds);
    }

    public static S2CRemapProbe read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        RemapSource source = NetIo.readEnum(buf, RemapSource.class);
        List<ProbeItem> items = Wire.readList(buf, MAX_ITEMS, ProbeItem::read);
        List<MissingKind> kinds = Wire.readList(buf, MAX_KINDS, MissingKind::read);
        return new S2CRemapProbe(reqId, source, items, kinds, buf.readVarInt());
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onRemapProbe(this);
        }
    }
}
