package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;

/**
 * 烘焙用的 BufferBuilder 池（设计 10.6「BufferPool」）。BufferBuilder 构造时 malloc、从来不 free，
 * 不能每次烘焙都 new：这里五个方块层各一个、简化体素一个，第一次用时建、之后一直复用，最多涨到烘焙过的最大网格那么大。
 *
 * <p>各层 end() 出来的 RenderedBuffer 要等渲染线程 VertexBuffer.upload（内部 release）之后才算用完，
 * 所以同一时间只能有一个烘焙占着池：{@link #tryAcquire} 拿到才开工，上传完 {@link #release}。
 * 只给后台烘焙用；渲染线程的半透明重排有自己的 {@link #sortBuilder()}，从不碰这里的 builder。
 */
final class BufferPool {
    private static final int INITIAL = 256 * 1024;

    private static final Map<RenderType, BufferBuilder> LAYERS = new IdentityHashMap<>();
    private static BufferBuilder lodBuilder;
    private static BufferBuilder sortBuilder;
    private static boolean busy;

    private BufferPool() {
    }

    /** 渲染线程之外（烘焙线程）用的五层方块 builder。只能在 tryAcquire 成功之后调。 */
    static synchronized BufferBuilder layer(RenderType rt) {
        return LAYERS.computeIfAbsent(rt, k -> new BufferBuilder(INITIAL));
    }

    static synchronized BufferBuilder lod() {
        if (lodBuilder == null) {
            lodBuilder = new BufferBuilder(INITIAL);
        }
        return lodBuilder;
    }

    /** 方块网格要分的层：原版的五个区块层。 */
    static List<RenderType> layers() {
        return RenderType.chunkBufferLayers();
    }

    static synchronized boolean tryAcquire() {
        if (busy) {
            return false;
        }
        busy = true;
        return true;
    }

    static synchronized void release() {
        busy = false;
    }

    static synchronized boolean busy() {
        return busy;
    }

    /**
     * 半透明重排专用的 builder：只在渲染线程用，只写索引（2 万四边形 × 6 × 4 字节 ≈ 480 KB）。
     * 和烘焙池完全分开：要是借池里 translucent 那个，后台正在烘焙时渲染线程 begin 同一个 builder
     * 就会抛「Already building!」，在 Screen.render 里抛就是客户端崩溃。
     */
    static BufferBuilder sortBuilder() {
        if (sortBuilder == null) {
            sortBuilder = new BufferBuilder(INITIAL);
        }
        return sortBuilder;
    }

    static void begin(BufferBuilder b, VertexFormat format) {
        b.begin(VertexFormat.Mode.QUADS, format);
    }

    static VertexFormat blockFormat() {
        return DefaultVertexFormat.BLOCK;
    }
}
