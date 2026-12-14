package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;

// BufferBuilder 构造时 malloc、从来不 free，所以复用不重建；各层 end() 出来的 RenderedBuffer 要等渲染线程 upload 之后才算用完，
// 同一时间只能有一个烘焙占着池（tryAcquire / release）。渲染线程的半透明重排用 sortBuilder，不碰这里的 builder
final class BufferPool {
    private static final int INITIAL = 256 * 1024;

    private static final Map<RenderType, BufferBuilder> LAYERS = new IdentityHashMap<>();
    private static BufferBuilder lodBuilder;
    private static BufferBuilder sortBuilder;
    private static boolean busy;

    private BufferPool() {
    }

    // 只能在 tryAcquire 成功之后调
    static synchronized BufferBuilder layer(RenderType rt) {
        return LAYERS.computeIfAbsent(rt, k -> new BufferBuilder(INITIAL));
    }

    static synchronized BufferBuilder lod() {
        if (lodBuilder == null) {
            lodBuilder = new BufferBuilder(INITIAL);
        }
        return lodBuilder;
    }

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

    // 只在渲染线程用，和烘焙池分开：借池里 translucent 那个的话，后台正在烘焙时渲染线程 begin 同一个 builder 会抛「Already building!」，
    // 在 Screen.render 里抛就是客户端崩溃。只写索引，2 万四边形 × 6 × 4 字节 ≈ 480 KB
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
