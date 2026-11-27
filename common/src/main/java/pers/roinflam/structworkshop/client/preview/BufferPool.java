package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;

/**
 * 烘焙用的内存池（设计 10.6「BufferPool」）：五个方块层各一块、简化体素一块，第一次用时建、之后一直复用，
 * 最多涨到烘焙过的最大网格那么大。BufferBuilder 是一次性的，每次烘焙在这里的内存上现建。
 *
 * <p>各层 build() 出来的 MeshData 要等渲染线程 VertexBuffer.upload（内部 close）之后才算用完，
 * 所以同一时间只能有一个烘焙占着池：{@link #tryAcquire} 拿到才开工，上传完 {@link #release}。
 * 只给后台烘焙用；渲染线程的半透明重排有自己的 {@link #sortBytes()}，从不碰这里的内存。
 */
final class BufferPool {
    private static final int INITIAL = 256 * 1024;

    private static final Map<RenderType, ByteBufferBuilder> LAYERS = new IdentityHashMap<>();
    private static ByteBufferBuilder lodBytes;
    private static ByteBufferBuilder sortBytes;
    private static boolean busy;

    private BufferPool() {
    }

    /** 渲染线程之外（烘焙线程）用的方块层内存。只能在 tryAcquire 成功之后调。 */
    static synchronized ByteBufferBuilder layer(RenderType rt) {
        return LAYERS.computeIfAbsent(rt, k -> new ByteBufferBuilder(INITIAL));
    }

    static synchronized ByteBufferBuilder lod() {
        if (lodBytes == null) {
            lodBytes = new ByteBufferBuilder(INITIAL);
        }
        return lodBytes;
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
     * 半透明重排专用的内存：只在渲染线程用，只写索引（2 万四边形 × 6 × 4 字节 ≈ 480 KB）。
     * 和烘焙池完全分开：后台正在往池里写的时候渲染线程也往同一块里 reserve，两边的偏移会互相踩。
     */
    static ByteBufferBuilder sortBytes() {
        if (sortBytes == null) {
            sortBytes = new ByteBufferBuilder(INITIAL);
        }
        return sortBytes;
    }

    static BufferBuilder begin(ByteBufferBuilder bytes, VertexFormat format) {
        return new BufferBuilder(bytes, VertexFormat.Mode.QUADS, format);
    }

    static VertexFormat blockFormat() {
        return DefaultVertexFormat.BLOCK;
    }

    /**
     * 丢掉写了一半、不要了的网格。ByteBufferBuilder 没有「清空未 build 的数据」的公开方法，
     * 不收尾的话这截数据会跟着下一次 build 一起出来；所以先 build 再 close。
     * 停在半个顶点上 build 会抛异常，这时整块内存换新的（调用方占着池，这块内存上没有别的结果）。
     */
    static synchronized void abandon(BufferBuilder b, ByteBufferBuilder bytes) {
        try {
            MeshData m = b.build();
            if (m != null) {
                m.close();
            }
        } catch (IllegalStateException e) {
            replace(bytes);
        }
    }

    private static void replace(ByteBufferBuilder bytes) {
        for (Map.Entry<RenderType, ByteBufferBuilder> e : LAYERS.entrySet()) {
            if (e.getValue() == bytes) {
                e.setValue(new ByteBufferBuilder(INITIAL));
                bytes.close();
                return;
            }
        }
        if (bytes == lodBytes) {
            lodBytes = new ByteBufferBuilder(INITIAL);
            bytes.close();
        }
    }
}
