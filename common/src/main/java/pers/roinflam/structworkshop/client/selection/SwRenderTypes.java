package pers.roinflam.structworkshop.client.selection;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.RenderType;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 选区框用的四种 RenderType（设计 10.7）：面 / 棱各两遍，一遍不做深度测试（被挡住的部分也看得见，画得淡），
 * 一遍 LEQUAL（露出来的部分画得亮）。都只写颜色不写深度，输出到主目标（不照抄原版 LINES 的 ITEM_ENTITY_TARGET，
 * Fabulous 下那个目标这时已经合成完了，画上去看不见）。
 *
 * <p>继承 RenderType 只是为了拿到受保护的状态片段，构造器从不调用。
 */
final class SwRenderTypes extends RenderType {
    static final RenderType SEL_FACES_XRAY = faces("structworkshop_sel_faces_xray", false);
    static final RenderType SEL_FACES = faces("structworkshop_sel_faces", true);
    static final RenderType SEL_LINES_XRAY = lines("structworkshop_sel_lines_xray", false);
    static final RenderType SEL_LINES = lines("structworkshop_sel_lines", true);

    private SwRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                          boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
        throw new UnsupportedOperationException("holder for render state shards only");
    }

    private static RenderType faces(String name, boolean depthTest) {
        return ClientPlatform.get().createRenderType(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                256, false, false,
                CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER)
                        .setDepthTestState(depthTest ? LEQUAL_DEPTH_TEST : NO_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setOutputState(MAIN_TARGET)
                        .createCompositeState(false));
    }

    private static RenderType lines(String name, boolean depthTest) {
        return ClientPlatform.get().createRenderType(name, DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES, 1024, false, false,
                CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new LineStateShard(OptionalDouble.empty()))
                        .setLayeringState(VIEW_OFFSET_Z_LAYERING)
                        .setDepthTestState(depthTest ? LEQUAL_DEPTH_TEST : NO_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setOutputState(MAIN_TARGET)
                        .createCompositeState(false));
    }
}
