package pers.roinflam.structworkshop.client.ui.theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

// 一圈依次是暮色、日落月升、月夜、月落日出，左东右西，来回切换都只往西走、不倒放。
// 不随时间变的几何按窗景大小算一次存起来，每帧只按夜的程度换色、挪日月。
public final class MoonlitSky {
    static final int DURATION_MS = 2600;
    private static final int CYCLE = 2 * DURATION_MS;
    static final int CELL = 2;
    private static final int[] DUSK = {0xFF2D1B34, 0xFF432B47, 0xFF663348, 0xFF9F555A, 0xFFDA8F76, 0xFFFFBE7E};
    private static final int[] NIGHT = {0xFF0A1830, 0xFF0D2340, 0xFF11304F, 0xFF174263, 0xFF1F5676, 0xFF2A6E8A};

    private static long startedAt = -1;
    private static int from, travel, duration;
    private static boolean night;
    private static int position;
    private static volatile float light;

    private static Scene scene;

    private MoonlitSky() {
    }

    public static float light() {
        return light;
    }

    public static void update(long now, boolean toNight, boolean reduce) {
        int target = toNight ? DURATION_MS : 0;
        if (startedAt < 0 || reduce) {
            startedAt = now;
            night = toNight;
            from = target;
            travel = 0;
            duration = 1;
        }
        long elapsed = Math.min(duration, Math.max(0L, now - startedAt));
        int pos = (from + (int) (travel * elapsed / duration)) % CYCLE;
        if (night != toNight) {
            from = pos;
            travel = Math.floorMod(target - pos, CYCLE);
            duration = Math.max(1, Math.min(travel, DURATION_MS));
            startedAt = now;
            night = toNight;
        }
        position = pos;
        int solar = pos <= DURATION_MS ? pos : pos - CYCLE;
        light = smooth(Math.abs(solar) / (float) DURATION_MS);
    }

    static void settle(long now, boolean reduce) {
        if (startedAt >= 0) {
            update(now, night, reduce);
        }
    }

    public static int position() {
        return position;
    }

    public static void reset() {
        startedAt = -1;
    }

    static float smooth(float v) {
        float t = Math.max(0f, Math.min(1f, v));
        return t * t * (3f - 2f * t);
    }

    public static int artHeight(float uiH) {
        return uiH >= 480f ? 88 : uiH >= 330f ? 52 : 32;
    }

    static final int SILL = 8;

    public static int bannerHeight(float uiH) {
        return artHeight(uiH) + SILL;
    }


    static void paint(UiBatch b, float uiW, float uiH) {
        int w = (int) Math.ceil(uiW / CELL);
        int h = artHeight(uiH) / CELL;
        Scene s = scene;
        if (s == null || s.w != w || s.h != h) {
            s = new Scene(w, h);
            scene = s;
        }
        float lt = light;
        int sill = h * CELL;
        desk(b, uiW, uiH, sill + SILL);
        s.paintSky(b, lt, position);
        if (sill >= 50) {
            float k = uiW / 960f;
            inkwell(b, Math.round(492 * k), sill);
            scrolls(b, Math.round(520 * k), sill);
            lantern(b, Math.round(580 * k), sill);
        }
        frame(b, uiW, sill);
    }

    private static int general(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, bl = argb & 0xFF;
        int nr = Math.min(255, Math.round(.1f * r + .75f * g));
        int ng = Math.min(255, Math.round(.5f * r + .5f * g + .08f * bl));
        int nb = Math.min(255, Math.round(.55f * r + .3f * g + .5f * bl));
        return (argb & 0xFF000000) | (nr << 16) | (ng << 8) | nb;
    }

    private static int tint(int dusk) {
        return UiTheme.lerp(dusk, general(dusk), light);
    }

    private static void rect(UiBatch b, float x, float y, float w, float h, int argb) {
        if (w > 0 && h > 0) {
            b.quad(x, y, x + w, y + h, argb);
        }
    }

    private static void desk(UiBatch b, float uiW, float uiH, int top) {
        rect(b, 0, top, uiW, uiH - top, MoonlitColors.c(MoonlitColors.K.BG));
        int grain = tint(0xFF150E1E);
        int streak = tint(0xFF1F1529);
        Random rnd = new Random(2);
        for (int y = top + 6; y < uiH; y += 14) {
            rect(b, 0, y, uiW, 1, grain);
            for (int i = 0; i < 4; i++) {
                int x = rnd.nextInt(Math.max(1, (int) uiW));
                rect(b, x, y + (rnd.nextBoolean() ? 4 : 8), 18 + rnd.nextInt(43), 1, streak);
            }
        }
    }

    private static void frame(UiBatch b, float uiW, int sill) {
        int sil = tint(0xFF1E152B);
        int lit = tint(0xFF3A2648);
        rect(b, 0, 0, uiW, 4, sil);
        rect(b, 0, 4, uiW, 1, lit);
        int fine = UiTheme.withAlpha(sil, 190 / 255f);
        for (float f : new float[] {159 / 960f, 479 / 960f, 799 / 960f}) {
            rect(b, Math.round(uiW * f), 5, 1, sill - 5, fine);
        }
        for (float f : new float[] {318 / 960f, 638 / 960f}) {
            int x = Math.round(uiW * f);
            rect(b, x, 0, 5, sill, sil);
            rect(b, x, 5, 1, sill - 5, lit);
        }
        rect(b, 0, sill, uiW, 8, tint(0xFF58415D));
        rect(b, 0, sill, uiW, 1, tint(0xFF8F627C));
        rect(b, 0, sill + 6, uiW, 2, tint(0xFF2E192D));
        Random rnd = new Random(8);
        int scratch = tint(0xFF4A3550);
        for (int i = 0, n = Math.max(6, (int) uiW / 60); i < n; i++) {
            rect(b, rnd.nextInt(Math.max(1, (int) uiW)), sill + (rnd.nextBoolean() ? 2 : 4), 14 + rnd.nextInt(27), 1,
                    scratch);
        }
        rect(b, 0, sill + 8, uiW, 3, UiTheme.withAlpha(MoonlitColors.c(MoonlitColors.K.SHADOW), 130 / 255f));
    }

    private static void lantern(UiBatch b, int x, int sill) {
        int cx = x + 7, cy = sill - 14;
        int[][] glow = {{34, 14}, {26, 22}, {18, 34}, {11, 50}};
        for (int[] g : glow) {
            int r = g[0];
            int top = Math.max(5, cy - r);
            rect(b, cx - r, top, 2 * r, sill - top, (g[1] << 24) | 0xFFDB85);
        }
        int sil = tint(0xFF1E152B);
        rect(b, x + 1, sill - 3, 12, 3, sil);
        rect(b, x + 2, sill - 23, 10, 20, 0xFF3A2432);
        rect(b, x + 3, sill - 21, 8, 16, 0xFFFFDB85);
        rect(b, x + 5, sill - 17, 4, 10, 0xFFFFF4CE);
        rect(b, x + 6, sill - 19, 2, 3, 0xFFFFFFFF);
        rect(b, x + 6, sill - 21, 2, 16, 0x783A2432);
        rect(b, x + 1, sill - 25, 12, 3, sil);
        rect(b, x + 4, sill - 28, 6, 3, sil);
        rect(b, x + 4, sill - 34, 6, 1, sil);
        rect(b, x + 4, sill - 28, 6, 1, sil);
        rect(b, x + 4, sill - 33, 1, 5, sil);
        rect(b, x + 9, sill - 33, 1, 5, sil);
        rect(b, x + 1, sill - 25, 12, 1, tint(0xFF7A4A5C));
    }

    private static void scrolls(UiBatch b, int x, int sill) {
        rect(b, x, sill - 8, 46, 8, tint(0xFFE7D0D4));
        rect(b, x, sill - 8, 46, 1, tint(0xFFFFF4E8));
        rect(b, x, sill - 8, 4, 8, tint(0xFFB79DB0));
        rect(b, x + 42, sill - 8, 4, 8, tint(0xFFB79DB0));
        rect(b, x + 20, sill - 8, 3, 8, tint(0xFFFF8E6B));
        rect(b, x + 8, sill - 14, 34, 6, tint(0xFFC4B0D8));
        rect(b, x + 8, sill - 14, 34, 1, tint(0xFFE2D6F0));
        rect(b, x + 8, sill - 14, 3, 6, tint(0xFF8E7AA8));
        rect(b, x + 39, sill - 14, 3, 6, tint(0xFF8E7AA8));
    }

    private static void inkwell(UiBatch b, int x, int sill) {
        int sil = tint(0xFF1E152B);
        rect(b, x, sill - 9, 10, 9, sil);
        rect(b, x + 2, sill - 12, 6, 3, sil);
        rect(b, x, sill - 9, 10, 1, tint(0xFF7A4A5C));
        rect(b, x + 3, sill - 11, 4, 1, tint(0xFF6F8FE0));
        int quill = tint(0xFFE7D0D4);
        for (int i = 0; i < 12; i++) {
            rect(b, x + 6 + i, (float) Math.floor(sill - 13 - i * 1.5f), 2, 2, quill);
        }
        rect(b, x + 14, sill - 30, 5, 8, tint(0xFFFFF4E8));
    }


    private record Cell(int x, int y, int w, int h, int dusk, int night) {
    }

    private record Star(int x, int y, int color, boolean late) {
    }

    private record Lamp(int x, int y, float r, float pick) {
    }

    private static final class Scene {
        final int w, h, base, moonX, towerX, peak;
        final int[] ys = new int[7];
        final List<Cell> cells = new ArrayList<>();
        final List<Star> stars = new ArrayList<>();
        final List<Lamp> lamps = new ArrayList<>();
        final List<Cell> roofEdges = new ArrayList<>();

        Scene(int w, int h) {
            this.w = w;
            this.h = h;
            float k = h / 44f;
            int[] v = {0, 8, 15, 22, 28, 33, 38};
            for (int i = 0; i < 7; i++) {
                ys[i] = Math.round(v[i] * k);
            }
            base = ys[6];
            moonX = Math.round(w * 372f / 480f);
            towerX = Math.round(w * 202f / 480f);
            peak = Math.max(Math.round(18 * k), 14);
            build(k);
        }

        private void add(int x, int y, int cw, int ch, int dusk, int night) {
            int y0 = Math.max(0, y), y1 = Math.min(h, y + ch);
            int x0 = Math.max(0, x), x1 = Math.min(w, x + cw);
            if (x1 > x0 && y1 > y0) {
                cells.add(new Cell(x0, y0, x1 - x0, y1 - y0, dusk, night));
            }
        }

        private void line(int x0, int y0, int x1, int y1, int dusk, int night) {
            int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
            int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
            int err = dx + dy;
            while (true) {
                add(x0, y0, 1, 1, dusk, night);
                if (x0 == x1 && y0 == y1) {
                    break;
                }
                int e2 = 2 * err;
                if (e2 >= dy) {
                    err += dy;
                    x0 += sx;
                }
                if (e2 <= dx) {
                    err += dx;
                    y0 += sy;
                }
            }
        }

        private void gable(int x0, int x1, int bottom, int ax, int ay, int dusk, int night) {
            for (int y = ay; y <= bottom; y++) {
                float f = bottom == ay ? 1f : (y - ay) / (float) (bottom - ay);
                int l = Math.round(ax - (ax - x0) * f);
                int r = Math.round(ax + (x1 - ax) * f);
                add(l, y, r - l + 1, 1, dusk, night);
            }
        }

        private void skyline(long seed, int lo, int hi, int dusk, int night, int wmin, int wmax) {
            Random rnd = new Random(seed);
            int x = 0;
            while (x < w) {
                int bw = wmin + rnd.nextInt(wmax - wmin + 1);
                int bh = lo + rnd.nextInt(hi - lo + 1);
                add(x, base - bh, bw, bh, dusk, night);
                x += bw;
            }
        }

        private void build(float k) {
            Random sr = new Random(5);
            for (int i = 0, n = Math.round(140f * w / 480f); i < n; i++) {
                boolean late = i % 3 != 0;
                int x = sr.nextInt(Math.max(1, w));
                int y = sr.nextInt(Math.max(1, late ? ys[4] : ys[2]));
                int[] cols = {0xFFE9D0, 0xE7D0D4, 0xC6E6FF};
                int[] alphas = {120, 170, 255};
                int col = (alphas[sr.nextInt(3)] << 24) | cols[sr.nextInt(3)];
                stars.add(new Star(x, y, col, late));
            }
            int[][] clouds = {{Math.round(w * .08f), ys[2] + 2, 46, 0xFF7E4258, 0xFF17405C},
                    {Math.round(w * .33f), ys[3] + 1, 60, 0xFFB8695F, 0xFF245E7C},
                    {Math.round(w * .60f), ys[2] + 4, 38, 0xFF7E4258, 0xFF17405C},
                    {Math.round(w * .88f), ys[3] + 3, 44, 0xFFB8695F, 0xFF245E7C}};
            for (int[] c : clouds) {
                add(c[0], c[1], c[2], 2, c[3], c[4]);
                add(c[0] + 6, c[1] - 1, c[2] - 20, 1, c[3], c[4]);
                add(c[0] + 10, c[1] + 2, c[2] - 16, 1, c[3], c[4]);
            }
        }

        // 在日月之后画，挡住沉下去的日月
        private List<Cell> ground;
        private int towerStart;

        private List<Cell> ground() {
            if (ground != null) {
                return ground;
            }
            int save = cells.size();
            float k = h / 44f;
            int far1d = 0xFF8A5568, far1n = 0xFF2A5674, far2d = 0xFF5E3850, far2n = 0xFF1B3F5A;
            int roofD = 0xFF2E192D, roofN = 0xFF0A1C2E, edgeD = 0xFF7A4A5C, edgeN = 0xFF3E86A0;
            int silD = 0xFF1E152B, silN = 0xFF081422;
            skyline(9, 2, 6, far1d, far1n, 5, 12);
            for (int x : new int[] {Math.round(w * .12f), Math.round(w * .70f)}) {
                add(x, base - 11, 5, 11, far1d, far1n);
                gable(x, x + 4, base - 11, x + 2, base - 15, far1d, far1n);
                add(x + 2, base - 8, 1, 2, 0xFFFFDEB0, 0xFFFFDEB0);
            }
            skyline(13, 1, 4, far2d, far2n, 6, 14);
            add(0, base, w, h - base, roofD, roofN);
            Random shape = new Random(4), lamp = new Random(17);
            int x = 0;
            while (x < w) {
                int bw = 8 + shape.nextInt(9), bh = 4 + shape.nextInt(7);
                float kind = shape.nextFloat();
                int top = h - bh;
                add(x, top, bw, bh, roofD, roofN);
                add(x, top, bw, 1, edgeD, edgeN);
                if (kind < .45f) {
                    int rise = bw / 3;
                    gable(x, x + bw - 1, top, x + bw / 2, top - rise, roofD, roofN);
                    for (int i = bw / 2; i < bw; i++) {
                        add(x + i, top - rise + Math.round((i - bw / 2) * rise / (bw / 2f)), 1, 1, edgeD, edgeN);
                    }
                } else if (kind < .72f) {
                    add(x + 2, top - 3, 2, 3, roofD, roofN);
                    add(x + 2, top - 5, 1, 1, 0x96B79DB0, 0x968DB0C6);
                    add(x + 3, top - 7, 1, 1, 0x64B79DB0, 0x648DB0C6);
                }
                for (int yy = top + 2; yy < h - 1; yy += 3) {
                    for (int xx = x + 2; xx < x + bw - 1; xx += 3) {
                        lamps.add(new Lamp(xx, yy, lamp.nextFloat(), lamp.nextFloat()));
                    }
                }
                x += bw;
            }
            towerStart = cells.size() - save;
            int t = towerX, tt = Math.round(14 * k);
            add(t, tt, 14, h - tt, silD, silN);
            add(t + 13, tt, 1, h - tt, edgeD, edgeN);
            add(t, tt - 4, 4, 4, silD, silN);
            add(t + 8, tt - 6, 5, 6, silD, silN);
            add(t + 5, tt - 2, 3, 1, 0xFF8A5A50, 0xFF2F6F8C);
            add(t + 3, tt + 10, 3, 5, 0xFFFFBE7E, 0xFFFFBE7E);
            add(t + 4, tt + 9, 1, 1, 0xFFFFBE7E, 0xFFFFBE7E);
            add(t + 9, tt + 20, 2, 3, 0xFFFFDEB0, 0xFFFFDEB0);
            for (int px : new int[] {t - 6, t - 3, t + 17, t + 20}) {
                add(px, tt + 2, 1, h - tt - 2, silD, silN);
            }
            for (int y = tt + 4; y < h; y += 6) {
                add(t - 7, y, 29, 1, silD, silN);
                add(t + 16, y - 1, 6, 1, 0xFF8A5A50, 0xFF2F6F8C);
            }
            line(t - 6, tt + 10, t - 3, tt + 4, silD, silN);
            line(t + 17, tt + 16, t + 20, tt + 10, silD, silN);
            add(t + 6, tt - 12, 1, 8, silD, silN);
            line(t + 6, tt - 11, t + 32, tt - 14, silD, silN);
            line(t + 6, tt - 12, t + 18, tt - 13, silD, silN);
            line(t + 6, tt - 11, t - 4, tt - 8, silD, silN);
            add(t - 5, tt - 8, 3, 3, silD, silN);
            add(t + 30, tt - 13, 1, 12, silD, silN);
            add(t + 27, tt - 1, 7, 5, 0xFF58415D, 0xFF1F4A60);
            add(t + 27, tt - 1, 7, 1, 0xFFC68A72, 0xFF4FA9B8);
            add(t + 33, tt - 1, 1, 5, 0xFF8F627C, 0xFF3E86A0);
            add(t + 7, tt - 14, 4, 2, 0xFFFF8E6B, 0xFF4EC5B7);
            ground = new ArrayList<>(cells.subList(save, cells.size()));
            cells.subList(save, cells.size()).clear();
            return ground;
        }

        private void cell(UiBatch b, int x, int y, int cw, int ch, int argb) {
            int y1 = Math.min(h, y + ch);
            int y0 = Math.max(0, y);
            if (y1 <= y0 || cw <= 0) {
                return;
            }
            b.quad(x * CELL, y0 * CELL, (x + cw) * CELL, y1 * CELL, argb);
        }

        private float[] body(float since, int setAmp, int riseAmp, int below) {
            float d = Math.abs(since);
            float t = Math.min(1f, d);
            float arc = t * t * (2f - t);
            int amp = since < 0 ? riseAmp : setAmp;
            float x = moonX + Math.copySign(amp * arc, since);
            float y = peak + (below - peak) * arc * arc;
            return new float[] {Math.round(x), Math.round(y), 1f - smooth((d - 1f) / .24f), d};
        }

        private void disc(UiBatch b, int cx, int cy, int r, int argb) {
            for (int dy = -r; dy <= r; dy++) {
                int k = (int) (Math.sqrt(r * r - dy * dy) + 0.35);
                cell(b, cx - k, cy + dy, 2 * k + 1, 1, argb);
            }
        }

        void paintSky(UiBatch b, float lt, int pos) {
            List<Cell> g = ground();
            float p = pos / (float) DURATION_MS;
            float sunSince = (p <= 1f ? p : p - 2f) * 2f;
            float moonSince = (p - 1f) * 2f;
            int below = base + 14;
            // 落下那侧照电台的 90 格；升起那侧拉长，日月从左边楼群后面出来，不在窗中间冒头
            int setAmp = Math.round(90f * w / 480f);
            int riseAmp = Math.max(setAmp, moonX - Math.round(w * .27f));
            float[] sun = body(sunSince, setAmp, riseAmp, below);
            float[] moon = body(moonSince, setAmp, riseAmp, below);
            int[] cols = new int[6];
            for (int i = 0; i < 6; i++) {
                cols[i] = UiTheme.lerp(DUSK[i], NIGHT[i], lt);
            }
            float after = smooth(1f - Math.abs(sun[3] - .8f) / .55f) * .42f;
            cols[4] = UiTheme.lerp(cols[4], 0xFFFF7A4A, after * .6f);
            cols[5] = UiTheme.lerp(cols[5], 0xFFFF6A42, after);
            for (int i = 0; i < 6; i++) {
                cell(b, 0, ys[i], w, (i < 5 ? ys[i + 1] : base) - ys[i], cols[i]);
            }
            for (int i = 1; i < 6; i++) {
                int y = ys[i] - 1;
                for (int x = y & 1; x < w; x += 2) {
                    cell(b, x, y, 1, 1, cols[i]);
                }
            }
            for (Star s : stars) {
                if (near(s.x, s.y, sun) || near(s.x, s.y, moon) || s.late && lt < .15f) {
                    continue;
                }
                cell(b, s.x, s.y, 1, 1, s.late ? UiTheme.withAlpha(s.color, lt) : s.color);
            }
            int spark = UiTheme.lerp(0xFFFFF4E0, 0xFFE6F6FF, lt);
            int[][] crosses = {{Math.round(w * .19f), 5}, {Math.round(w * .52f), 3}, {Math.round(w * .93f), 6}};
            for (int[] c : crosses) {
                if (!near(c[0], c[1], sun) && !near(c[0], c[1], moon)) {
                    cell(b, c[0] - 1, c[1], 3, 1, spark);
                    cell(b, c[0], c[1] - 1, 1, 3, spark);
                }
            }
            for (Cell c : cells) {
                cell(b, c.x, c.y, c.w, c.h, UiTheme.lerp(c.dusk, c.night, lt));
            }
            if (sun[2] > 0f) {
                int sx = (int) sun[0], sy = (int) sun[1];
                disc(b, sx, sy, 18, UiTheme.withAlpha(0x1EFFBF8D, sun[2]));
                disc(b, sx, sy, 14, UiTheme.withAlpha(0x3AFFBF8D, sun[2]));
                disc(b, sx, sy, 11, 0xFFFFE9A8);
                disc(b, sx, sy, 8, 0xFFFFF6D2);
            }
            if (moon[2] > 0f) {
                int mx = (int) moon[0], my = (int) moon[1];
                disc(b, mx, my, 18, UiTheme.withAlpha(0x1C7FCDF0, moon[2]));
                disc(b, mx, my, 14, UiTheme.withAlpha(0x307FCDF0, moon[2]));
                disc(b, mx, my, 11, 0xFFD6F6FF);
                disc(b, mx - 2, my - 2, 8, 0xFFEAFBFF);
                int[][] craters = {{-4, -4, 3}, {4, 4, 2}, {-2, 5, 2}, {5, -3, 1}};
                for (int[] c : craters) {
                    disc(b, mx + c[0], my + c[1], c[2], 0xFFAEDDF2);
                    cell(b, mx + c[0] - c[2] + 1, my + c[1] - c[2], 2 * c[2] - 1, 1, 0xFF8FC4DE);
                }
            }
            if (lt < .5f) {
                int bird = UiTheme.withAlpha(UiTheme.lerp(0xFF1E152B, 0xFF081422, lt), 1f - 2f * lt);
                for (int[] p0 : new int[][] {{moonX - 26, peak - 6}, {moonX - 32, peak - 3}}) {
                    cell(b, p0[0], p0[1], 1, 1, bird);
                    cell(b, p0[0] + 1, p0[1] + 1, 1, 1, bird);
                    cell(b, p0[0] + 2, p0[1], 1, 1, bird);
                }
            }
            for (int i = 0; i < g.size(); i++) {
                if (i == towerStart) {
                    lamps(b, lt);
                }
                Cell c = g.get(i);
                cell(b, c.x, c.y, c.w, c.h, UiTheme.lerp(c.dusk, c.night, lt));
            }
        }

        private boolean near(int x, int y, float[] body) {
            float dx = x - body[0], dy = y - body[1];
            return body[2] > 0f && dx * dx + dy * dy < 21 * 21;
        }

        private void lamps(UiBatch b, float lt) {
            float p = .2f + .22f * lt;
            int cool = UiTheme.lerp(0xFFFFBE7E, 0xFF9FE8FF, lt);
            for (Lamp l : lamps) {
                if (l.r < p) {
                    int c = l.pick < .5f ? 0xFFFFDEB0 : l.pick < .8f ? 0xFFFFBE7E : cool;
                    cell(b, l.x, l.y, 1, 1, c);
                }
            }
        }
    }
}
