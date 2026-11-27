package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 预览自己的两个着色器（设计 10.6「着色器」）：preview_block（BLOCK 顶点格式，画完整模型）和
 * preview_lod（POSITION_COLOR，画简化体素）。都带 ClipY 剖切和 AlphaCutout，不读光照图——顶点色里已有 AO 和面明暗，
 * 预览一律全亮。GUI 阶段 Oculus 不替换着色器，我们自己注册的也不会被它碰。
 */
public final class PreviewShaders {
    @Nullable
    private static ShaderInstance block;
    @Nullable
    private static ShaderInstance lod;

    private PreviewShaders() {
    }

    // 只登记一次：平台在每次资源重载时按登记的这两条重建着色器
    static void register() {
        ClientPlatform platform = ClientPlatform.get();
        platform.registerCoreShader(SwIds.id("preview_block"), DefaultVertexFormat.BLOCK, s -> block = s);
        platform.registerCoreShader(SwIds.id("preview_lod"), DefaultVertexFormat.POSITION_COLOR, s -> lod = s);
    }

    /** 还没加载好（资源重载失败之类）时为 null，调用方只画外框。 */
    @Nullable
    public static ShaderInstance block() {
        return block;
    }

    @Nullable
    public static ShaderInstance lod() {
        return lod;
    }

    /** 设剖切高度（模型空间 y，超过的片元丢弃）和透明度门限。 */
    static void setClip(ShaderInstance sh, float clipY, float alphaCutout) {
        sh.safeGetUniform("ClipY").set(clipY);
        sh.safeGetUniform("AlphaCutout").set(alphaCutout);
    }
}
