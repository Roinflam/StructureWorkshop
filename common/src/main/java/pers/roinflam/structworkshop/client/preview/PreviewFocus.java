package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

// 不碰渲染，StructurePreview 每帧按 marked() 画线框；单独成类是为了能在 GameTest 里测
public final class PreviewFocus {
    @Nullable
    private BlockPos marked;

    // 传 null 取消标记、镜头不动；超出模板范围的坐标当 null
    public void locate(@Nullable BlockPos local, PreviewCamera camera, long now) {
        if (local == null || local.getX() < 0 || local.getY() < 0 || local.getZ() < 0
                || local.getX() >= camera.sizeX() || local.getY() >= camera.sizeY() || local.getZ() >= camera.sizeZ()) {
            marked = null;
            return;
        }
        marked = local.immutable();
        camera.lookAt(local.getX() + 0.5f, local.getY() + 0.5f, local.getZ() + 0.5f, now);
    }

    public @Nullable BlockPos marked() {
        return marked;
    }

    public void clear() {
        marked = null;
    }
}
