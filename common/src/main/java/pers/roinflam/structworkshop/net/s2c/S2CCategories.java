package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.Wire;

// 订阅时、表变了、配置热改后推给订阅者，不带 reqId。
// renamed 是这次推送之前做成的改名 / 合并，客户端据此把筛选、保存框里记着的旧键换掉。
public record S2CCategories(boolean presets, List<String> custom, List<Renamed> renamed) {
    public static final int MAX_CUSTOM = 512, MAX_CHARS = 32, MAX_RENAMED = 16;

    // to 为空串是未分类
    public record Renamed(String from, String to) {
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(from, MAX_CHARS);
            buf.writeUtf(to, MAX_CHARS);
        }

        public static Renamed read(FriendlyByteBuf buf) {
            String from = buf.readUtf(MAX_CHARS);
            return new Renamed(from, buf.readUtf(MAX_CHARS));
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(presets);
        Wire.writeUtfList(buf, custom, MAX_CUSTOM, MAX_CHARS);
        Wire.writeList(buf, renamed, MAX_RENAMED, (b, r) -> r.write(b));
    }

    public static S2CCategories read(FriendlyByteBuf buf) {
        boolean presets = buf.readBoolean();
        List<String> custom = Wire.readUtfList(buf, MAX_CUSTOM, MAX_CHARS);
        return new S2CCategories(presets, custom, Wire.readList(buf, MAX_RENAMED, Renamed::read));
    }

    public void handle() {
        SwClientServices.library().onCategories(this);
    }
}
