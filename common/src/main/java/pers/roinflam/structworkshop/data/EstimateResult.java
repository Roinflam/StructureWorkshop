package pers.roinflam.structworkshop.data;

import io.netty.handler.codec.DecoderException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.net.NetIo;

/**
 * 分布估算的结果（进行中每 250 ms 一次，done 为真是最后一次）。
 * perMillion 是每 1000×1000 格的个数；nearestToSpawn 为 -1 表示没有；points 是 ChunkPos.toLong，最多 256 个。
 * hints 是给玩家看的提示（「某个结构集在这个维度不会生成，已忽略」「这个维度大多是虚空」之类），最多 8 条。
 */
public record EstimateResult(float progress, boolean done, boolean sampled, int candidates, int passed,
                             Map<RejectReason, Integer> rejects, float perMillion, int nearestToSpawn,
                             List<Long> points, List<Component> hints) {
    public static final int MAX_POINTS = 256;
    public static final int MAX_HINTS = 8;

    /** 不带提示的结果。 */
    public EstimateResult(float progress, boolean done, boolean sampled, int candidates, int passed,
                          Map<RejectReason, Integer> rejects, float perMillion, int nearestToSpawn,
                          List<Long> points) {
        this(progress, done, sampled, candidates, passed, rejects, perMillion, nearestToSpawn, points, List.of());
    }

    /** 换掉提示，其余照旧。 */
    public EstimateResult withHints(List<Component> newHints) {
        return new EstimateResult(progress, done, sampled, candidates, passed, rejects, perMillion, nearestToSpawn,
                points, newHints);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeFloat(progress);
        buf.writeBoolean(done);
        buf.writeBoolean(sampled);
        buf.writeVarInt(candidates);
        buf.writeVarInt(passed);
        Wire.writeMap(buf, rejects, RejectReason.values().length, FriendlyByteBuf::writeEnum,
                FriendlyByteBuf::writeVarInt);
        buf.writeFloat(perMillion);
        buf.writeVarInt(nearestToSpawn);
        Wire.writeList(buf, points, MAX_POINTS, FriendlyByteBuf::writeLong);
        // 提示放在最后：旧格式的包读到这里已经没有剩余字节，按没有提示处理
        Wire.writeList(buf, hints.size() > MAX_HINTS ? hints.subList(0, MAX_HINTS) : hints, MAX_HINTS,
                NetIo::writeComponent);
    }

    public static EstimateResult read(FriendlyByteBuf buf) {
        float progress = buf.readFloat();
        boolean done = buf.readBoolean();
        boolean sampled = buf.readBoolean();
        int candidates = buf.readVarInt();
        int passed = buf.readVarInt();
        int n = buf.readVarInt();
        if (n < 0 || n > RejectReason.values().length) {
            throw new DecoderException("too many reject entries: " + n);
        }
        Map<RejectReason, Integer> rejects = new EnumMap<>(RejectReason.class);
        for (int i = 0; i < n; i++) {
            RejectReason r = Wire.readEnum(buf, RejectReason.class);
            rejects.put(r, buf.readVarInt());
        }
        float perMillion = buf.readFloat();
        int nearest = buf.readVarInt();
        List<Long> points = Wire.readList(buf, MAX_POINTS, FriendlyByteBuf::readLong);
        List<Component> hints = buf.isReadable() ? Wire.readList(buf, MAX_HINTS, NetIo::readComponent)
                : List.of();
        return new EstimateResult(progress, done, sampled, candidates, passed, rejects, perMillion, nearest, points,
                hints);
    }
}
