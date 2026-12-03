package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 列表里一个结构集。spacing / separation 是基准值，eff 开头的是现在实际生效的；
 * 不是随机分布时四个都是 0。
 */
public record NativeSetSummary(ResourceLocation id, PlacementKind placement, ResourceLocation placementType,
                               int spacing, int separation, int effSpacing, int effSeparation, float frequency,
                               int members, int flags) {
    public static final int FLAG_MODIFIED = 1, FLAG_RESTART_PENDING = 2;
    /** 当前值和默认不同，但不是结构工坊改的（别的模组或数据包）。 */
    public static final int FLAG_EXTERNAL = 4;
    /** 世界里用的是别的模组换进来的集对象，摆放和权重由它管。 */
    public static final int FLAG_TAKEN_OVER = 8;

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeEnum(placement);
        buf.writeResourceLocation(placementType);
        buf.writeVarInt(spacing);
        buf.writeVarInt(separation);
        buf.writeVarInt(effSpacing);
        buf.writeVarInt(effSeparation);
        buf.writeFloat(frequency);
        buf.writeVarInt(members);
        buf.writeVarInt(flags);
    }

    public static NativeSetSummary read(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        PlacementKind placement = Wire.readEnum(buf, PlacementKind.class);
        ResourceLocation placementType = buf.readResourceLocation();
        int spacing = buf.readVarInt();
        int separation = buf.readVarInt();
        int effSpacing = buf.readVarInt();
        int effSeparation = buf.readVarInt();
        float frequency = buf.readFloat();
        int members = buf.readVarInt();
        return new NativeSetSummary(id, placement, placementType, spacing, separation, effSpacing, effSeparation,
                frequency, members, buf.readVarInt());
    }
}
