package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

/**
 * 预览里「定位到某一格」的状态（设计 15.3「在预览里定位」）：记着标出的模板坐标，定位时让镜头转过去。
 * 不碰渲染，{@link StructurePreview} 每帧按 {@link #marked()} 画线框；单独成类是为了能在 GameTest 里测。
 */
public final class PreviewFocus {
    @Nullable
    private BlockPos marked;

    /** 标出 local 这一格并把镜头移过去；传 null 取消标记、镜头不动。超出模板范围的坐标当 null。 */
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

    /** 换了结构：标记作废。 */
    public void clear() {
        marked = null;
    }
}
