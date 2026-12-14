package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

// args 按语言文件里的 %s 顺序给出，需要字段名的地方放字段路径（例如 placement.spacing）。
public record FieldError(String path, Severity severity, String key, List<String> args) {
    public static final int MAX_ARGS = 8, MAX_ARG_CHARS = 256;

    public static FieldError error(String path, String key, String... args) {
        return new FieldError(path, Severity.ERROR, key, clip(args));
    }

    public static FieldError warning(String path, String key, String... args) {
        return new FieldError(path, Severity.WARNING, key, clip(args));
    }

    // 参数里常有从文件里读来的 ID，手写的文件可以很长；先截到网络上限，免得一条校验结果让整个详情回包编码失败
    private static List<String> clip(String[] args) {
        String[] out = new String[Math.min(args.length, MAX_ARGS)];
        for (int i = 0; i < out.length; i++) {
            String a = args[i];
            out[i] = a.length() > MAX_ARG_CHARS ? a.substring(0, MAX_ARG_CHARS) : a;
        }
        return List.of(out);
    }

    public String langKey() {
        return "structworkshop." + key;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(path, 128);
        buf.writeEnum(severity);
        buf.writeUtf(key, 128);
        Wire.writeUtfList(buf, args, MAX_ARGS, MAX_ARG_CHARS);
    }

    public static FieldError read(FriendlyByteBuf buf) {
        String path = buf.readUtf(128);
        Severity severity = Wire.readEnum(buf, Severity.class);
        String key = buf.readUtf(128);
        return new FieldError(path, severity, key, Wire.readUtfList(buf, MAX_ARGS, MAX_ARG_CHARS));
    }
}
