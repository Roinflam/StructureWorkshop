package pers.roinflam.structworkshop.client.ui.kit;

/** 界面像素的矩形（左上角 + 宽高）。版式、弹窗外壳、控件落点共用。 */
public record Rect(float x, float y, float w, float h) {
    public static final Rect EMPTY = new Rect(0, 0, 0, 0);

    public float right() {
        return x + w;
    }

    public float bottom() {
        return y + h;
    }

    /** 宽或高不大于 0（版式没给这块区域）。 */
    public boolean isEmpty() {
        return w <= 0f || h <= 0f;
    }

    public boolean contains(double px, double py) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
