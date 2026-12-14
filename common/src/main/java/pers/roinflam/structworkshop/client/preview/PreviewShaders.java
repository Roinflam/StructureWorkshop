package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ClientPlatform;

// 都带 ClipY 剖切和 AlphaCutout，不读光照图：顶点色里已有 AO 和面明暗，预览一律全亮。
// GUI 阶段 Oculus 不替换着色器，我们自己注册的也不会被它碰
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

    @Nullable
    public static ShaderInstance block() {
        return block;
    }

    @Nullable
    public static ShaderInstance lod() {
        return lod;
    }

    static void setClip(ShaderInstance sh, float clipY, float alphaCutout) {
        sh.safeGetUniform("ClipY").set(clipY);
        sh.safeGetUniform("AlphaCutout").set(alphaCutout);
    }
}
