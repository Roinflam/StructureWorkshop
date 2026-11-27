package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import pers.roinflam.structworkshop.net.NetIo;

/** 试放 / 检查时的一行：哪一项、过没过、具体数字（detail）。 */
public record CheckLine(RejectReason reason, boolean ok, Component detail) {
    /**
     * 逐条列出时显示的文字。细节本身已经带着是哪一项（「地面高度 Y=68」「群系 minecraft:plains」），
     * 再在前面加检查名就成了「群系 群系 …」，所以有细节只显示细节，没有才显示中性的检查名。
     */
    public Component label() {
        return detail.getString().isEmpty() ? Component.translatable(reason.checkKey()) : detail;
    }

    /**
     * 多选时「按第 k 种放法判定」「第 k 种这里放不下」那种分段标题：只是说明，不算一项检查，
     * 不打勾打叉、也不拿来当失败原因。标题按 ok = true 下发，旧客户端看到的是一行打勾的说明。
     */
    public boolean isHeader() {
        return detail.getContents() instanceof TranslatableContents tc
                && tc.getKey().startsWith(HEADER_PREFIX);
    }

    public static final String HEADER_PREFIX = "structworkshop.wg.detail.place_";

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(reason);
        buf.writeBoolean(ok);
        NetIo.writeComponent(buf, detail);
    }

    public static CheckLine read(FriendlyByteBuf buf) {
        return new CheckLine(Wire.readEnum(buf, RejectReason.class), buf.readBoolean(), NetIo.readComponent(buf));
    }
}
