package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.SaveForm;

/** 保存对话框提交。 */
public record C2SSaveRequest(int reqId, SaveForm form) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        form.write(buf);
    }

    public static C2SSaveRequest read(FriendlyByteBuf buf) {
        return new C2SSaveRequest(buf.readVarInt(), SaveForm.read(buf));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
