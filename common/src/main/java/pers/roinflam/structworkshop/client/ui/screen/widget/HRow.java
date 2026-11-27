package pers.roinflam.structworkshop.client.ui.screen.widget;

import java.util.ArrayList;
import java.util.List;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

/**
 * 横排容器：每个子控件给一个宽度，正数是固定宽，0 或负数按比例分剩下的（-2 拿两份）。
 * 子控件竖直居中，整行高 = 最高的那个。放不下时调用方自己换成上下排（10.1：不允许横向溢出），
 * 或者开 {@link #wrap}：全是固定宽、加起来超出时按顺序折到下一行，行距同 gap。
 */
public class HRow extends Box {
    private final List<Float> widths = new ArrayList<>();
    private float gap = UiTheme.S3;
    private float minHeight;
    private boolean wrap;

    public HRow gap(float g) {
        this.gap = g;
        return this;
    }

    /** 放不下时折行（只在每个可见子控件都是固定宽时生效）。 */
    public HRow wrap(boolean w) {
        this.wrap = w;
        return this;
    }

    public HRow minHeight(float h) {
        this.minHeight = h;
        return this;
    }

    public <W extends SwWidget> W add(W child, float width) {
        widths.add(width);
        return super.add(child);
    }

    @Override
    public <W extends SwWidget> W add(W child) {
        return add(child, child.preferredWidth());
    }

    @Override
    public void clearKids() {
        super.clearKids();
        widths.clear();
    }

    private float[] resolve(float total) {
        int n = kids().size();
        float[] out = new float[n];
        float fixed = 0f;
        float weight = 0f;
        int shown = 0;
        for (int i = 0; i < n; i++) {
            if (!kids().get(i).visible) {
                continue;
            }
            shown++;
            float w = widths.get(i);
            if (w > 0f) {
                fixed += w;
            } else {
                weight += w == 0f ? 1f : -w;
            }
        }
        float free = Math.max(0f, total - fixed - gap * Math.max(0, shown - 1));
        for (int i = 0; i < n; i++) {
            float w = widths.get(i);
            out[i] = w > 0f ? w : weight <= 0f ? 0f : free * (w == 0f ? 1f : -w) / weight;
        }
        return out;
    }

    /**
     * 折行时每个子控件落在第几行；不用折（没开 wrap、有按比例分的、或者放得下）返回 null。
     * 一行至少放一个，单个比整行还宽的就独占一行、宽度不改（由它自己省略）。
     */
    private int[] lineOf(float total) {
        if (!wrap) {
            return null;
        }
        float sum = 0f;
        int shown = 0;
        for (int i = 0; i < kids().size(); i++) {
            if (!kids().get(i).visible) {
                continue;
            }
            if (widths.get(i) <= 0f) {
                return null;
            }
            sum += widths.get(i);
            shown++;
        }
        if (sum + gap * Math.max(0, shown - 1) <= total) {
            return null;
        }
        int[] line = new int[kids().size()];
        int cur = 0;
        float x = 0f;
        boolean empty = true;
        for (int i = 0; i < kids().size(); i++) {
            if (!kids().get(i).visible) {
                continue;
            }
            float w = widths.get(i);
            if (!empty && x + gap + w > total) {
                cur++;
                x = 0f;
                empty = true;
            }
            x += (empty ? 0f : gap) + w;
            empty = false;
            line[i] = cur;
        }
        return line;
    }

    private float[] lineHeights(int[] line, float[] w) {
        int n = 0;
        for (int i = 0; i < kids().size(); i++) {
            if (kids().get(i).visible) {
                n = Math.max(n, line[i] + 1);
            }
        }
        float[] h = new float[n];
        java.util.Arrays.fill(h, minHeight);
        for (int i = 0; i < kids().size(); i++) {
            SwWidget c = kids().get(i);
            if (c.visible) {
                h[line[i]] = Math.max(h[line[i]], c.preferredHeight(w[i]));
            }
        }
        return h;
    }

    @Override
    protected void layout() {
        float[] w = resolve(fw());
        int[] line = lineOf(fw());
        if (line != null) {
            float[] lh = lineHeights(line, w);
            float x = fx();
            float y = fy();
            int cur = 0;
            for (int i = 0; i < kids().size(); i++) {
                SwWidget c = kids().get(i);
                if (!c.visible) {
                    continue;
                }
                while (cur < line[i]) {
                    y += lh[cur] + gap;
                    cur++;
                    x = fx();
                }
                float ch = Math.min(lh[cur], c.preferredHeight(w[i]));
                c.bounds(x, y + (lh[cur] - ch) / 2f, w[i], ch);
                x += w[i] + gap;
            }
            return;
        }
        float x = fx();
        for (int i = 0; i < kids().size(); i++) {
            SwWidget c = kids().get(i);
            if (!c.visible) {
                continue;
            }
            float ch = Math.min(fh(), c.preferredHeight(w[i]));
            c.bounds(x, fy() + (fh() - ch) / 2f, w[i], ch);
            x += w[i] + gap;
        }
    }

    @Override
    public float preferredHeight(float width) {
        float[] w = resolve(width);
        int[] line = lineOf(width);
        if (line != null) {
            float[] lh = lineHeights(line, w);
            float h = 0f;
            for (int i = 0; i < lh.length; i++) {
                h += lh[i] + (i > 0 ? gap : 0f);
            }
            return h;
        }
        float h = minHeight;
        for (int i = 0; i < kids().size(); i++) {
            SwWidget c = kids().get(i);
            if (c.visible) {
                h = Math.max(h, c.preferredHeight(w[i]));
            }
        }
        return h;
    }
}
