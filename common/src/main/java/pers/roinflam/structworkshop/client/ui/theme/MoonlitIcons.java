package pers.roinflam.structworkshop.client.ui.theme;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.Resource;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

import java.io.InputStream;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.ACCENT;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.LO;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.c;

final class MoonlitIcons {
    private static final Map<UiIcon, String[]> HAND = new EnumMap<>(UiIcon.class);
    private static final Map<Integer, boolean[]> SAMPLED = new HashMap<>();
    private static int[] atlas;
    private static boolean atlasFailed;

    static {
        HAND.put(UiIcon.SEARCH, new String[] {".hhh....", "h.a.m...", "h...m...", "h...m...", ".mmm....", "....mm..",
                ".....mm.", "......m."});
        HAND.put(UiIcon.FILTER, new String[] {"hhhhhhhh", ".hmmmmm.", "..hmmm..", "...hm...", "...hm...", "...hm...",
                "...m....", "........"});
        HAND.put(UiIcon.PLUS, new String[] {"...hh...", "...hm...", "...hm...", "hhhhhhmm", "hmmmmmmm", "...hm...",
                "...hm...", "...mm..."});
        HAND.put(UiIcon.IMPORT, new String[] {"...hm...", "...hm...", ".hhhmmm.", "..hmmm..", "...mm...", "a......a",
                "a......a", "aaaaaaaa"});
        HAND.put(UiIcon.EXPORT, new String[] {"...hh...", "..hhmm..", ".hhhmmm.", "...hm...", "...hm...", "a......a",
                "a......a", "aaaaaaaa"});
        HAND.put(UiIcon.UNDO, new String[] {"..h.....", ".hh.....", "hhhhhhm.", ".hm....m", "..m....m", ".......m",
                "......m.", "..mmmm.."});
        HAND.put(UiIcon.CHECK, new String[] {"........", ".......h", "......hm", "h....hm.", "hm..hm..", ".hmhm...",
                "..mm....", "........"});
        HAND.put(UiIcon.TRASH, new String[] {"..hhhh..", "hhhhhhhm", ".h....m.", ".h.a.am.", ".h.a.am.", ".h.a.am.",
                ".h....m.", ".mmmmmm."});
        HAND.put(UiIcon.PLACE, new String[] {"...hh...", ".hhhhmm.", "hhhhmmmm", "ahhhmmmm", "a.ahmm.m", "a..am..m",
                ".a.am.m.", "...aa..."});
        HAND.put(UiIcon.MORE, new String[] {"........", "........", "........", "hm.hm.hm", "mm.mm.mm", "........",
                "........", "........"});
        HAND.put(UiIcon.CLOSE, new String[] {"h......h", "hm....hm", ".hm..hm.", "..hmmm..", "..hmmm..", ".hm..hm.",
                "hm....hm", "m......m"});
        HAND.put(UiIcon.CHEVRON_DOWN, new String[] {"........", "........", "hm....hm", ".hm..hm.", "..hmhm..",
                "...mm...", "........", "........"});
        HAND.put(UiIcon.CHEVRON_UP, new String[] {"........", "........", "...hh...", "..hmhm..", ".hm..hm.",
                "hm....hm", "........", "........"});
        HAND.put(UiIcon.CHEVRON_RIGHT, new String[] {"..h.....", "..hm....", "...hm...", "....hm..", "....mm..",
                "...mm...", "..mm....", "..m....."});
        HAND.put(UiIcon.CHEVRON_LEFT, new String[] {".....h..", "....hm..", "...hm...", "..hm....", "..mm....",
                "...mm...", "....mm..", ".....m.."});
        HAND.put(UiIcon.EDIT, new String[] {"......h.", ".....hmm", "....hmm.", "...hmm..", "..hmm...", ".hmm....",
                "amm.....", "aa......"});
        HAND.put(UiIcon.COPY, new String[] {"hhhhh...", "h...m...", "h.hhhhh.", "h.h...m.", "mmh...m.", "..h...m.",
                "..mmmmm.", "........"});
        HAND.put(UiIcon.LOCK, new String[] {"..hhhh..", ".h....m.", ".h....m.", "hhhhhhhm", "hmmaammm", "hmmaammm",
                "hmmmmmmm", "mmmmmmmm"});
        HAND.put(UiIcon.SORT, new String[] {".h...m..", "hhm..m..", ".h...m..", ".h...m..", ".h...m..", ".h..mmm.",
                ".h...m..", "........"});
        HAND.put(UiIcon.REFRESH, new String[] {"..hhhh..", ".h....m.", "h......a", "h.....aa", "h......m", "h......m",
                ".m....m.", "..mmmm.."});
    }

    private MoonlitIcons() {
    }

    static void clear() {
        atlas = null;
        atlasFailed = false;
        SAMPLED.clear();
    }

    static boolean paint(UiBatch b, UiIcon icon, float x0, float y0, float size, int argb) {
        float alpha = (argb >>> 24) / 255f;
        String[] rows = HAND.get(icon);
        if (rows != null) {
            int k = Math.max(1, (int) Math.floor(size / 10f));
            float x = MoonlitKit.fl(x0 + (size - 8f * k) / 2f);
            float y = MoonlitKit.fl(y0 + (size - 8f * k) / 2f);
            int lo = UiTheme.withAlpha(c(LO), alpha * 0.9f);
            int hi = MoonlitKit.lit(argb, 0.35f);
            int acc = UiTheme.withAlpha(c(ACCENT), alpha);
            for (int pass = 0; pass < 2; pass++) {
                for (int j = 0; j < 8; j++) {
                    String r = rows[j];
                    for (int i = 0; i < 8; i++) {
                        char ch = r.charAt(i);
                        if (ch == '.') {
                            continue;
                        }
                        if (pass == 0) {
                            MoonlitKit.rect(b, x + (i + 1) * k, y + (j + 1) * k, k, k, lo);
                        } else {
                            int col = ch == 'h' ? hi : ch == 'a' ? acc : argb;
                            MoonlitKit.rect(b, x + i * k, y + j * k, k, k, col);
                        }
                    }
                }
            }
            return true;
        }
        int n = Math.max(4, Math.round(size));
        boolean[] mask = sampled(icon, n);
        if (mask == null) {
            return false;
        }
        float x = MoonlitKit.fl(x0), y = MoonlitKit.fl(y0);
        for (int j = 0; j < n; j++) {
            int i = 0;
            while (i < n) {
                if (!mask[j * n + i]) {
                    i++;
                    continue;
                }
                int s = i;
                while (i < n && mask[j * n + i]) {
                    i++;
                }
                MoonlitKit.rect(b, x + s, y + j, i - s, 1f, argb);
            }
        }
        return true;
    }

    // 每格 4×4 个采样点，过四成不透明就算有
    private static boolean[] sampled(UiIcon icon, int n) {
        int key = icon.ordinal() * 1024 + n;
        boolean[] m = SAMPLED.get(key);
        if (m != null) {
            return m;
        }
        int[] a = atlas();
        if (a == null) {
            return null;
        }
        m = new boolean[n * n];
        float cell = UiIcon.CELL / (float) n;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int sum = 0;
                for (int sy = 0; sy < 4; sy++) {
                    for (int sx = 0; sx < 4; sx++) {
                        int px = icon.u() + (int) ((i + (sx + 0.5f) / 4f) * cell);
                        int py = icon.v() + (int) ((j + (sy + 0.5f) / 4f) * cell);
                        sum += a[py * UiIcon.ATLAS_SIZE + px];
                    }
                }
                m[j * n + i] = sum / 16f >= 0.4f * 255f;
            }
        }
        SAMPLED.put(key, m);
        return m;
    }

    private static int[] atlas() {
        if (atlas != null || atlasFailed) {
            return atlas;
        }
        Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(UiDraw.ICONS);
        if (res.isEmpty()) {
            atlasFailed = true;
            return null;
        }
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int s = UiIcon.ATLAS_SIZE;
            if (img.getWidth() != s || img.getHeight() != s) {
                atlasFailed = true;
                return null;
            }
            int[] out = new int[s * s];
            for (int y = 0; y < s; y++) {
                for (int x = 0; x < s; x++) {
                    out[y * s + x] = img.getPixelRGBA(x, y) >>> 24;
                }
            }
            atlas = out;
        } catch (Exception ex) {
            atlasFailed = true;
        }
        return atlas;
    }
}
