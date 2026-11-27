package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 校验出来的一个问题。key 是不带前缀的语言键（例如 valid.range），显示时用 {@link #langKey()}；
 * args 按语言文件里的 %s 顺序给出，需要字段名的地方放字段路径（例如 placement.spacing）。
 */
public record FieldError(String path, Severity severity, String key, List<String> args) {
    /** 网络上限：参数最多几个、每个参数最长几个字符（设计 7.3）。 */
    public static final int MAX_ARGS = 8, MAX_ARG_CHARS = 256;

    public static FieldError error(String path, String key, String... args) {
        return new FieldError(path, Severity.ERROR, key, clip(args));
    }

    public static FieldError warning(String path, String key, String... args) {
        return new FieldError(path, Severity.WARNING, key, clip(args));
    }

    /**
     * 参数里常有从文件里读来的 ID（群系、方块、维度……），手写的文件可以很长；
     * 这里先截到网络上限，免得一条校验结果让整个详情回包编码失败。
     */
    private static List<String> clip(String[] args) {
        String[] out = new String[Math.min(args.length, MAX_ARGS)];
        for (int i = 0; i < out.length; i++) {
            String a = args[i];
            out[i] = a.length() > MAX_ARG_CHARS ? a.substring(0, MAX_ARG_CHARS) : a;
        }
        return List.of(out);
    }

    /** 完整语言键，例如 structworkshop.valid.range。 */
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
