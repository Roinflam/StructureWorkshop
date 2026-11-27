package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 列表里一个游戏内结构。weight / weightTotal 按 sets 里第一个集算（一个结构在几个集里的很少）；
 * replacedBy 是顶替它的库条目 ID，空 = 没被顶替。
 */
public record NativeStructureSummary(ResourceLocation id, ResourceLocation type, ContentClass klass,
                                     List<ResourceLocation> sets, int weight, int weightTotal, boolean enabled,
                                     String replacedBy, int templatesReplaced, FitChoice fit, boolean fitDefaultOn,
                                     int flags) {
    public static final int MAX_SETS = 8, MAX_REPLACED_BY = 64;
    public static final int FLAG_MODIFIED = 1, FLAG_SUBSTITUTE_MISSING = 2, FLAG_DIM_EXCLUDED = 4,
            FLAG_RESTART_PENDING = 8, FLAG_POOLS_MODIFIED = 16;

    public NativeStructureSummary {
        sets = List.copyOf(sets);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeResourceLocation(type);
        buf.writeEnum(klass);
        Wire.writeList(buf, sets, MAX_SETS, FriendlyByteBuf::writeResourceLocation);
        buf.writeVarInt(weight);
        buf.writeVarInt(weightTotal);
        buf.writeBoolean(enabled);
        buf.writeUtf(replacedBy, MAX_REPLACED_BY);
        buf.writeVarInt(templatesReplaced);
        buf.writeEnum(fit);
        buf.writeBoolean(fitDefaultOn);
        buf.writeVarInt(flags);
    }

    public static NativeStructureSummary read(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        ResourceLocation type = buf.readResourceLocation();
        ContentClass klass = Wire.readEnum(buf, ContentClass.class);
        List<ResourceLocation> sets = Wire.readList(buf, MAX_SETS, FriendlyByteBuf::readResourceLocation);
        int weight = buf.readVarInt();
        int weightTotal = buf.readVarInt();
        boolean enabled = buf.readBoolean();
        String replacedBy = buf.readUtf(MAX_REPLACED_BY);
        int templatesReplaced = buf.readVarInt();
        FitChoice fit = Wire.readEnum(buf, FitChoice.class);
        boolean fitDefaultOn = buf.readBoolean();
        return new NativeStructureSummary(id, type, klass, sets, weight, weightTotal, enabled, replacedBy,
                templatesReplaced, fit, fitDefaultOn, buf.readVarInt());
    }
}
