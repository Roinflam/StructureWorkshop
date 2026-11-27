package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.data.Wire;

/** 回 C2SNativeTemplates，一页最多 200 条；total 是全部页加起来的条数。 */
public record S2CNativeTemplates(int reqId, @Nullable ResourceLocation structure, ContentClass klass, int page,
                                 int pages, int total, List<NativeTemplateInfo> items) {
    public static final int MAX_ITEMS = 200;

    public S2CNativeTemplates {
        items = List.copyOf(items);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeNullable(structure, FriendlyByteBuf::writeResourceLocation);
        buf.writeEnum(klass);
        buf.writeVarInt(page);
        buf.writeVarInt(pages);
        buf.writeVarInt(total);
        Wire.writeList(buf, items, MAX_ITEMS, (b, x) -> x.write(b));
    }

    public static S2CNativeTemplates read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        ResourceLocation structure = buf.readNullable(FriendlyByteBuf::readResourceLocation);
        ContentClass klass = Wire.readEnum(buf, ContentClass.class);
        int page = buf.readVarInt();
        int pages = buf.readVarInt();
        int total = buf.readVarInt();
        return new S2CNativeTemplates(reqId, structure, klass, page, pages, total,
                Wire.readList(buf, MAX_ITEMS, NativeTemplateInfo::read));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onNativeTemplates(this);
        }
    }
}
