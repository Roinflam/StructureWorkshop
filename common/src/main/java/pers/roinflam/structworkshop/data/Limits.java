package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;

/** 服务端配置里客户端也要知道的上限（经 S2CHello 下发）。 */
public record Limits(int maxAxis, int maxVolume, int naturalMaxHorizontal, int maxPickDistance, int maxTestDistance,
                     int uploadMaxBytes, boolean allowUpload, boolean allowDownload) {
    /** 配置的默认值；还没拿到服务端配置时（比如没连上、配置没加载）用它。 */
    public static final Limits DEFAULT = new Limits(8192, 268435456, SwIds.NATURAL_MAX_HORIZONTAL, 1024, 128, 8388608,
            true, true);

    /** 读当前的服务端配置；配置还没加载好时返回 {@link #DEFAULT}。 */
    public static Limits fromConfig() {
        try {
            return new Limits(SwConfig.SELECTION_MAX_AXIS.get(), SwConfig.SELECTION_MAX_VOLUME.get(),
                    SwIds.NATURAL_MAX_HORIZONTAL, SwConfig.SELECTION_MAX_PICK_DISTANCE.get(),
                    SwConfig.PLACEMENT_MAX_TEST_DISTANCE.get(), SwConfig.NETWORK_UPLOAD_MAX_BYTES.get(),
                    SwConfig.NETWORK_ALLOW_UPLOAD.get(), SwConfig.NETWORK_ALLOW_DOWNLOAD.get());
        } catch (IllegalStateException notLoaded) {
            return DEFAULT;
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(maxAxis);
        buf.writeVarInt(maxVolume);
        buf.writeVarInt(naturalMaxHorizontal);
        buf.writeVarInt(maxPickDistance);
        buf.writeVarInt(maxTestDistance);
        buf.writeVarInt(uploadMaxBytes);
        buf.writeBoolean(allowUpload);
        buf.writeBoolean(allowDownload);
    }

    public static Limits read(FriendlyByteBuf buf) {
        return new Limits(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
    }
}
