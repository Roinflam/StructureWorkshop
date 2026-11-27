package pers.roinflam.structworkshop.data;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 应用结果里一个文件 / 结构的结果（设计 15.5）。id 是导入生成的或被处理的结构 ID；失败时 error 是语言键，
 * args 是它的参数。成功时 args 照服务端函数的结果：导入是 [命令方块数, 换成几种, 清空几种, 还剩几种]，
 * 处理库里的结构是 [换成几种, 清空几种, 还剩几种, 去掉几条容器单设]。
 */
public record RemapItem(String name, boolean ok, String id, String error, List<String> args,
                        int strippedCommandBlocks) {
    public static final int MAX_NAME = 256, MAX_ID = 64, MAX_ERROR = 128, MAX_ARGS = 4, MAX_ARG = 256;

    public RemapItem {
        args = List.copyOf(args);
    }

    /** 各字段截到包的上限。 */
    public static RemapItem of(String name, boolean ok, String id, String error, List<String> args, int stripped) {
        List<String> a = new ArrayList<>();
        for (int i = 0; i < args.size() && i < MAX_ARGS; i++) {
            a.add(Wire.clip(String.valueOf(args.get(i)), MAX_ARG));
        }
        return new RemapItem(Wire.clip(name, MAX_NAME), ok, Wire.clip(id, MAX_ID), Wire.clip(error, MAX_ERROR), a,
                Math.max(0, stripped));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(name, MAX_NAME);
        buf.writeBoolean(ok);
        buf.writeUtf(id, MAX_ID);
        buf.writeUtf(error, MAX_ERROR);
        Wire.writeUtfList(buf, args, MAX_ARGS, MAX_ARG);
        buf.writeVarInt(strippedCommandBlocks);
    }

    public static RemapItem read(FriendlyByteBuf buf) {
        String name = buf.readUtf(MAX_NAME);
        boolean ok = buf.readBoolean();
        String id = buf.readUtf(MAX_ID);
        String error = buf.readUtf(MAX_ERROR);
        List<String> args = Wire.readUtfList(buf, MAX_ARGS, MAX_ARG);
        return new RemapItem(name, ok, id, error, args, buf.readVarInt());
    }
}
