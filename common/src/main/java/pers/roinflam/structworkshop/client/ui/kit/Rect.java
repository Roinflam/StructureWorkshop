package pers.roinflam.structworkshop.client.ui.kit;

public record Rect(float x, float y, float w, float h) {
    public static final Rect EMPTY = new Rect(0, 0, 0, 0);

    public float right() {
        return x + w;
    }

    public float bottom() {
        return y + h;
    }

    public boolean isEmpty() {
        return w <= 0f || h <= 0f;
    }

    public boolean contains(double px, double py) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
