package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * 包在烘焙 builder 外面的一层：给位置加偏移、顺便数四边形。
 *
 * <p>液体渲染器（LiquidBlockRenderer.tesselate）按 pos &amp; 15 写顶点，默认调用方是按区块重建的；
 * 我们的模型空间是整个模板的局部坐标，所以要把 (pos − pos &amp; 15) 这一截补回去。方块模型那条路走 PoseStack 平移，
 * 偏移设成 0，只用来计数。超过四边形预算就抛 {@link BudgetExceeded}，烘焙改走简化档。
 *
 * <p>14 个参数的 vertex 要原样转给 builder：BufferBuilder 对 BLOCK 格式有整顶点一次写入的快速路径，
 * putBulkData 走的就是它，包一层不能把它弄丢。
 */
final class OffsetConsumer implements VertexConsumer {
    /** 四边形超预算。 */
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
    public VertexConsumer vertex(double x, double y, double z) {
        target.vertex(x + ox, y + oy, z + oz);
        return this;
    }

    @Override
    public VertexConsumer color(int r, int g, int b, int a) {
        target.color(r, g, b, a);
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        target.uv(u, v);
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        target.overlayCoords(u, v);
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        target.uv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        target.normal(x, y, z);
        return this;
    }

    @Override
    public void endVertex() {
        target.endVertex();
        counted();
    }

    @Override
    public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay,
                       int light, float nx, float ny, float nz) {
        target.vertex(x + ox, y + oy, z + oz, r, g, b, a, u, v, overlay, light, nx, ny, nz);
        counted();
    }

    @Override
    public void defaultColor(int r, int g, int b, int a) {
        target.defaultColor(r, g, b, a);
    }

    @Override
    public void unsetDefaultColor() {
        target.unsetDefaultColor();
    }
}
