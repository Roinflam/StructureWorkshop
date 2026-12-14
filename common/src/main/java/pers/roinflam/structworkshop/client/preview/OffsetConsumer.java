package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.VertexConsumer;

// 液体渲染器（LiquidBlockRenderer.tesselate）按 pos & 15 写顶点，默认调用方是按区块重建的；我们的模型空间是整个模板的局部坐标，所以要把 pos − pos & 15 这一截补回去。
// 11 个参数的 addVertex 要原样转给 builder：BufferBuilder 对 BLOCK 格式有整顶点一次写入的快速路径，putBulkData 走的就是它，包一层不能把它弄丢
final class OffsetConsumer implements VertexConsumer {
    static final class BudgetExceeded extends RuntimeException {
        BudgetExceeded() {
            super(null, null, false, false);
        }
    }

    private VertexConsumer target;
    private float ox, oy, oz;
    private long vertices;
    private long budgetQuads = Long.MAX_VALUE;

    OffsetConsumer() {
    }

    OffsetConsumer target(VertexConsumer target) {
        this.target = target;
        return this;
    }

    OffsetConsumer offset(float x, float y, float z) {
        this.ox = x;
        this.oy = y;
        this.oz = z;
        return this;
    }

    void budget(long quads) {
        this.budgetQuads = quads;
    }

    long quads() {
        return vertices / 4;
    }

    private void counted() {
        vertices++;
        if (vertices / 4 > budgetQuads) {
            throw new BudgetExceeded();
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        counted();
        target.addVertex(x + ox, y + oy, z + oz);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        target.setColor(r, g, b, a);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        target.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        target.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        target.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        target.setNormal(x, y, z);
        return this;
    }

    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                          float nx, float ny, float nz) {
        counted();
        target.addVertex(x + ox, y + oy, z + oz, color, u, v, overlay, light, nx, ny, nz);
    }
}
