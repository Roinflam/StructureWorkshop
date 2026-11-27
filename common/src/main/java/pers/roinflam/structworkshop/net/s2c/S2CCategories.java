package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.Wire;

/**
 * 整张分类表（设计 15.2「同步」、15.5 第 37 号）：自带分类开关、自建分类的名字（按显示顺序），
 * 以及这次推送之前做成的改名 / 合并（旧键 → 新键），客户端据此把筛选、保存框里记着的旧键换掉。
 * 订阅时、表变了、配置热改后推给订阅者；不带 reqId。
 */
public record S2CCategories(boolean presets, List<String> custom, List<Renamed> renamed) {
    public static final int MAX_CUSTOM = 512, MAX_CHARS = 32, MAX_RENAMED = 16;

    /** 一条改名：from 的结构现在都在 to 里（to 为空串是未分类）。 */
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

    /** 客户端收到：直接交给接收接口。 */
    public void handle() {
        SwClientServices.library().onCategories(this);
    }
}
