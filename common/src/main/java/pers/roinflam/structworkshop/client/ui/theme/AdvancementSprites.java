package pers.roinflam.structworkshop.client.ui.theme;

import java.util.List;
import java.util.function.Function;

/**
 * 进度主题用到的贴图小块：从原版进度界面的四张图切出来、拼好、换色，排进一张 512 × 512 的图集
 * （{@link SkinTextures} 在资源重载时做，注册成 structworkshop:skin/advancement）。模组里不带任何原版贴图，
 * 资源包换了原版界面，这里跟着换。
 *
 * <p>全是对 ARGB int[] 的纯函数，专用服的 GameTest 里也能跑。切块坐标、换色表和原型的 make_sprites.py 一一对应，
 * 改一边要改另一边（GameTest 拿原型出的图逐像素对照）。
 */
public final class AdvancementSprites {
    public static final int ATLAS_W = 512, ATLAS_H = 512;
    /**
     * 切块表按 1.20.1 的四张 256 × 256 原图写。1.21.1 只剩 window.png 一张，另外三张由 {@link #PIECES} 的单张精灵拼回原来的位置；
     * 缺图或尺寸不对（高清资源包）就不派生，皮肤退回代码画法。
     */
    public static final int SOURCE_SIZE = 256;

    public enum Source { WIDGETS, TABS, WINDOW, TOASTS }

    /** 图集里的一块：在图集上的位置和大小。 */
    public record Cell(int x, int y, int w, int h) {
    }

    /** 标题条，200 × 20，九宫格切 2。 */
    public enum Bar {
        GOLD, GOLD_HI, GOLD_DOWN, BLUE, BLUE_HI, BLUE_DOWN, DARK, DARK_HI, FOCUS, OFF, BTN, BTN_HI,
        RED, RED_HI, RED_DOWN;

        public Cell cell() {
            return new Cell((ordinal() % 2) * 200, (ordinal() / 2) * 20, 200, 20);
        }
    }

    /** 进度图标框 26 × 26（任务方、挑战尖角、目标圆角），不拉伸。 */
    public enum Frame26 {
        TASK_GOLD, TASK_GRAY, TASK_GOLD_HI, TASK_GRAY_HI,
        CHAL_GOLD, CHAL_GRAY, CHAL_GOLD_HI, CHAL_GRAY_HI,
        GOAL_GOLD, GOAL_GRAY, GOAL_GOLD_HI, GOAL_GRAY_HI;

        public Cell cell() {
            return new Cell(ordinal() * 26, 160, 26, 26);
        }
    }

    /** 任务框里可见的 24 × 24，九宫格切 2：方框按钮、复选、滑块、滚动条滑块。 */
    public enum Box {
        GOLD, GRAY, GOLD_HI, GRAY_HI, GOLD_DOWN, GRAY_DOWN, OFF;

        public Cell cell() {
            return new Cell(ordinal() * 24, 186, 24, 24);
        }
    }

    /** 标签：左列是分类，右列是详情页。 */
    public enum Tab {
        L_UN(0, 25), L_SEL(25, 32), R_UN(57, 25), R_SEL(82, 32), L_HI(114, 25), R_HI(139, 25);

        private final int x;
        private final int w;

        Tab(int x, int w) {
            this.x = x;
            this.w = w;
        }

        public Cell cell() {
            return new Cell(x, 210, w, 28);
        }
    }

    public static final Cell TOAST = new Cell(0, 238, 160, 32);
    /** 窗口外框：window.png 四角 3 × 3 + 四边各 1 像素，拼成 7 × 7，切 3。 */
    public static final Cell WIN = new Cell(400, 0, 7, 7);
    /** 窗内凹槽：内框四角 6 × 6 + 四边 1 像素，拼成 13 × 13，切 6，中间透明。 */
    public static final Cell WELL = new Cell(400, 8, 13, 13);

    /**
     * 一张 1.21.1 的精灵（textures/gui/ 下的 path，w × h）贴回 1.20.1 那张图 sheet 的 (x, y)。
     * 位置是逐像素对出来的：精灵贴好以后，切块表读到的每块都和 1.20.1 原图相同。
     */
    public record Piece(Source sheet, String path, int w, int h, int x, int y) {
    }

    public static final List<Piece> PIECES = List.of(
            // 标题条精灵 200 × 26，1.20.1 的 20 高那条在精灵里下移 3
            new Piece(Source.WIDGETS, "sprites/advancements/box_obtained.png", 200, 26, 0, 0),
            new Piece(Source.WIDGETS, "sprites/advancements/box_unobtained.png", 200, 26, 0, 26),
            new Piece(Source.WIDGETS, "sprites/advancements/title_box.png", 200, 26, 0, 52),
            new Piece(Source.WIDGETS, "sprites/advancements/task_frame_obtained.png", 26, 26, 0, 128),
            new Piece(Source.WIDGETS, "sprites/advancements/challenge_frame_obtained.png", 26, 26, 26, 128),
            new Piece(Source.WIDGETS, "sprites/advancements/goal_frame_obtained.png", 26, 26, 52, 128),
            new Piece(Source.WIDGETS, "sprites/advancements/task_frame_unobtained.png", 26, 26, 0, 154),
            new Piece(Source.WIDGETS, "sprites/advancements/challenge_frame_unobtained.png", 26, 26, 26, 154),
            new Piece(Source.WIDGETS, "sprites/advancements/goal_frame_unobtained.png", 26, 26, 52, 154),
            // 标签精灵 32 宽；没选中的两块 1.20.1 只取 25 宽，分别从精灵第 4、第 3 列起
            new Piece(Source.TABS, "sprites/advancements/tab_left_middle.png", 32, 28, 32, 64),
            new Piece(Source.TABS, "sprites/advancements/tab_left_middle_selected.png", 32, 28, 32, 92),
            new Piece(Source.TABS, "sprites/advancements/tab_right_middle.png", 32, 28, 128, 64),
            new Piece(Source.TABS, "sprites/advancements/tab_right_middle_selected.png", 32, 28, 128, 92),
            new Piece(Source.TOASTS, "sprites/toast/advancement.png", 160, 32, 0, 0),
            new Piece(Source.WINDOW, "advancements/window.png", 256, 256, 0, 0));

    /**
     * 按 {@link #PIECES} 拼出 sheet 那张 256 × 256；read 按精灵读图，没有或尺寸不对返回 null，
     * 这张里任何一块读不到就整张返回 null。没贴到的地方全透明，切块表不会读到。
     */
    public static int[] assemble(Source sheet, Function<Piece, int[]> read) {
        int[] img = null;
        for (Piece p : PIECES) {
            if (p.sheet() != sheet) {
                continue;
            }
            int[] px = read.apply(p);
            if (px == null || px.length != p.w() * p.h()) {
                return null;
            }
            if (img == null) {
                img = new int[SOURCE_SIZE * SOURCE_SIZE];
            }
            paste(img, SOURCE_SIZE, px, p.x(), p.y(), p.w(), p.h());
        }
        return img;
    }

    /** 从原图切一块放到图集：src 上 (sx, sy) 起 w × h，放到图集 (dx, dy)。 */
    public record Copy(Source src, int sx, int sy, int w, int h, int dx, int dy) {
    }

    /** 换色派生：图集上 from 那块按 pairs（源 RGB, 目标 RGB, …）换色后放到 to。 */
    public record Derive(Cell from, Cell to, int... pairs) {
    }

    private static final int[] HI = {0x000000, 0xFFFFFF};

    /** 直接从原图切的块（含 win / well 的拼法）。 */
    public static final List<Copy> COPIES = copies();
    /** 换色出来的块，按顺序做（后面的可以用前面派生出来的块当来源）。 */
    public static final List<Derive> DERIVES = derives();

    private AdvancementSprites() {
    }

    private static List<Copy> copies() {
        java.util.ArrayList<Copy> l = new java.util.ArrayList<>();
        l.add(bar(0, 3, Bar.GOLD));
        l.add(bar(0, 29, Bar.BLUE));
        l.add(bar(0, 55, Bar.DARK));
        // 进度框 x：任务 0、挑战 26、目标 52；已达成 y 128、未达成 y 154
        Frame26[][] f = {{Frame26.TASK_GOLD, Frame26.TASK_GRAY}, {Frame26.CHAL_GOLD, Frame26.CHAL_GRAY},
                {Frame26.GOAL_GOLD, Frame26.GOAL_GRAY}};
        for (int i = 0; i < 3; i++) {
            l.add(new Copy(Source.WIDGETS, i * 26, 128, 26, 26, f[i][0].cell().x(), f[i][0].cell().y()));
            l.add(new Copy(Source.WIDGETS, i * 26, 154, 26, 26, f[i][1].cell().x(), f[i][1].cell().y()));
        }
        l.add(new Copy(Source.WIDGETS, 1, 129, 24, 24, Box.GOLD.cell().x(), Box.GOLD.cell().y()));
        l.add(new Copy(Source.WIDGETS, 1, 155, 24, 24, Box.GRAY.cell().x(), Box.GRAY.cell().y()));
        l.add(tab(36, 64, Tab.L_UN));
        l.add(tab(32, 92, Tab.L_SEL));
        l.add(tab(131, 64, Tab.R_UN));
        l.add(tab(128, 92, Tab.R_SEL));
        l.add(new Copy(Source.TOASTS, 0, 0, 160, 32, TOAST.x(), TOAST.y()));
        int wx = WIN.x();
        int wy = WIN.y();
        l.add(new Copy(Source.WINDOW, 0, 0, 3, 3, wx, wy));
        l.add(new Copy(Source.WINDOW, 249, 0, 3, 3, wx + 4, wy));
        l.add(new Copy(Source.WINDOW, 0, 137, 3, 3, wx, wy + 4));
        l.add(new Copy(Source.WINDOW, 249, 137, 3, 3, wx + 4, wy + 4));
        l.add(new Copy(Source.WINDOW, 100, 0, 1, 3, wx + 3, wy));
        l.add(new Copy(Source.WINDOW, 100, 137, 1, 3, wx + 3, wy + 4));
        l.add(new Copy(Source.WINDOW, 0, 60, 3, 1, wx, wy + 3));
        l.add(new Copy(Source.WINDOW, 249, 60, 3, 1, wx + 4, wy + 3));
        int ux = WELL.x();
        int uy = WELL.y();
        l.add(new Copy(Source.WINDOW, 8, 17, 6, 6, ux, uy));
        l.add(new Copy(Source.WINDOW, 238, 17, 6, 6, ux + 7, uy));
        l.add(new Copy(Source.WINDOW, 8, 126, 6, 6, ux, uy + 7));
        l.add(new Copy(Source.WINDOW, 238, 126, 6, 6, ux + 7, uy + 7));
        l.add(new Copy(Source.WINDOW, 100, 17, 1, 6, ux + 6, uy));
        l.add(new Copy(Source.WINDOW, 100, 126, 1, 6, ux + 6, uy + 7));
        l.add(new Copy(Source.WINDOW, 8, 60, 6, 1, ux, uy + 6));
        l.add(new Copy(Source.WINDOW, 238, 60, 6, 1, ux + 7, uy + 6));
        return List.copyOf(l);
    }

    private static Copy bar(int sx, int sy, Bar to) {
        return new Copy(Source.WIDGETS, sx, sy, 200, 20, to.cell().x(), to.cell().y());
    }

    private static Copy tab(int sx, int sy, Tab to) {
        return new Copy(Source.TABS, sx, sy, to.cell().w(), 28, to.cell().x(), to.cell().y());
    }

    private static List<Derive> derives() {
        java.util.ArrayList<Derive> l = new java.util.ArrayList<>();
        l.add(new Derive(Bar.GOLD.cell(), Bar.GOLD_HI.cell(), HI));
        l.add(new Derive(Bar.BLUE.cell(), Bar.BLUE_HI.cell(), HI));
        l.add(new Derive(Bar.DARK.cell(), Bar.DARK_HI.cell(), HI));
        l.add(new Derive(Bar.BLUE.cell(), Bar.BLUE_DOWN.cell(), 0x0489C1, 0x012E40, 0x012E40, 0x0489C1));
        l.add(new Derive(Bar.GOLD.cell(), Bar.GOLD_DOWN.cell(), 0xDBA213, 0x493606, 0x493606, 0xDBA213));
        l.add(new Derive(Bar.DARK.cell(), Bar.FOCUS.cell(), 0x555555, 0xFFFFFF));
        l.add(new Derive(Bar.DARK.cell(), Bar.OFF.cell(), 0x555555, 0x3A3A3A, 0x212121, 0x262626));
        Frame26[] f = Frame26.values();
        for (int i = 0; i < 3; i++) {
            l.add(new Derive(f[i * 4].cell(), f[i * 4 + 2].cell(), HI));
            l.add(new Derive(f[i * 4 + 1].cell(), f[i * 4 + 3].cell(), HI));
        }
        l.add(new Derive(Box.GOLD.cell(), Box.GOLD_HI.cell(), HI));
        l.add(new Derive(Box.GRAY.cell(), Box.GRAY_HI.cell(), HI));
        l.add(new Derive(Box.GOLD.cell(), Box.GOLD_DOWN.cell(), 0xDBA213, 0x493606, 0x493606, 0xDBA213));
        l.add(new Derive(Box.GRAY.cell(), Box.GRAY_DOWN.cell(), 0xFFFFFF, 0x555555, 0x555555, 0xFFFFFF,
                0xC6C6C6, 0xB4B4B4));
        l.add(new Derive(Box.GRAY.cell(), Box.OFF.cell(), 0xC6C6C6, 0x8B8B8B, 0xFFFFFF, 0xA8A8A8,
                0x555555, 0x6B6B6B, 0x000000, 0x373737));
        l.add(new Derive(Tab.L_UN.cell(), Tab.L_HI.cell(), 0x8B8B8B, 0x9D9D9D));
        l.add(new Derive(Tab.R_UN.cell(), Tab.R_HI.cell(), 0x8B8B8B, 0x9D9D9D));
        // 普通按钮比说明框亮一档；红条照蓝条的明暗关系换色
        l.add(new Derive(Bar.DARK.cell(), Bar.BTN.cell(), 0x212121, 0x2F2F2F, 0x555555, 0x707070));
        l.add(new Derive(Bar.BTN.cell(), Bar.BTN_HI.cell(), HI));
        l.add(new Derive(Bar.BLUE.cell(), Bar.RED.cell(), 0x0489C1, 0xC43A3A, 0x036A96, 0x8F1D1D,
                0x012E40, 0x3F0A0A));
        l.add(new Derive(Bar.RED.cell(), Bar.RED_HI.cell(), HI));
        l.add(new Derive(Bar.RED.cell(), Bar.RED_DOWN.cell(), 0xC43A3A, 0x3F0A0A, 0x3F0A0A, 0xC43A3A));
        return List.copyOf(l);
    }

    /**
     * 换色：RGB 和 pairs 里某个源色完全相等、且不是全透明的像素换成对应的目标色，alpha 照留。
     * 每个像素按原图查表，所以「A ↔ B」写成 A→B、B→A 两对就是对调。返回新数组，不改 argb。
     */
    public static int[] recolor(int[] argb, int... pairs) {
        int[] out = argb.clone();
        for (int i = 0; i < out.length; i++) {
            int p = out[i];
            if ((p >>> 24) == 0) {
                continue;
            }
            int rgb = p & 0xFFFFFF;
            for (int k = 0; k + 1 < pairs.length; k += 2) {
                if (pairs[k] == rgb) {
                    out[i] = (p & 0xFF000000) | (pairs[k + 1] & 0xFFFFFF);
                    break;
                }
            }
        }
        return out;
    }

    /** 从 w 宽的图上切 (x, y) 起 cw × ch 一块。 */
    public static int[] crop(int[] img, int w, int x, int y, int cw, int ch) {
        int[] out = new int[cw * ch];
        for (int r = 0; r < ch; r++) {
            System.arraycopy(img, (y + r) * w + x, out, r * cw, cw);
        }
        return out;
    }

    /** 把 cw × ch 的一块贴到 w 宽的图上 (x, y)。 */
    public static void paste(int[] img, int w, int[] cellPx, int x, int y, int cw, int ch) {
        for (int r = 0; r < ch; r++) {
            System.arraycopy(cellPx, r * cw, img, (y + r) * w + x, cw);
        }
    }

    public static int[] crop(int[] atlas, Cell c) {
        return crop(atlas, ATLAS_W, c.x(), c.y(), c.w(), c.h());
    }

    /**
     * 拼图集的结果。toast 是 toasts.png 读到了没有（提示条单独退回代码画法）；hoverMissed / pressMissed 是资源包把颜色改了、
     * 换色一个像素都没命中（派生图和原图一样），这时悬停改用代码画 1 像素白框、按下改画蓝条。
     */
    public record Atlas(int[] pixels, boolean toast, boolean hoverMissed, boolean pressMissed) {
    }

    /**
     * 拼图集。widgets / tabs / window 三张缺一张或尺寸不是 256 × 256 就返回 null（整套退回代码画法）；toasts 不对只空着提示条那块。
     * 每张图是 256 × 256 的 ARGB，可以是 null。
     */
    public static Atlas build(int[] widgets, int[] tabs, int[] window, int[] toasts) {
        if (!fits(widgets) || !fits(tabs) || !fits(window)) {
            return null;
        }
        boolean toast = fits(toasts);
        int[] atlas = new int[ATLAS_W * ATLAS_H];
        // 窗口外框中间那一格是 #C6C6C6（原图里这块是窗口内部，不能直接切）
        for (int y = 0; y < WIN.h(); y++) {
            for (int x = 0; x < WIN.w(); x++) {
                atlas[(WIN.y() + y) * ATLAS_W + WIN.x() + x] = 0xFFC6C6C6;
            }
        }
        for (Copy c : COPIES) {
            int[] src = switch (c.src()) {
                case WIDGETS -> widgets;
                case TABS -> tabs;
                case WINDOW -> window;
                case TOASTS -> toast ? toasts : null;
            };
            if (src == null) {
                continue;
            }
            paste(atlas, ATLAS_W, crop(src, SOURCE_SIZE, c.sx(), c.sy(), c.w(), c.h()), c.dx(), c.dy(), c.w(), c.h());
        }
        boolean hoverMissed = false;
        boolean pressMissed = false;
        for (Derive d : DERIVES) {
            int[] from = crop(atlas, d.from());
            int[] to = recolor(from, d.pairs());
            if (java.util.Arrays.equals(from, to)) {
                if (d.to().equals(Bar.DARK_HI.cell())) {
                    hoverMissed = true;
                } else if (d.to().equals(Bar.BLUE_DOWN.cell())) {
                    pressMissed = true;
                }
            }
            paste(atlas, ATLAS_W, to, d.to().x(), d.to().y(), d.to().w(), d.to().h());
        }
        return new Atlas(atlas, toast, hoverMissed, pressMissed);
    }

    private static boolean fits(int[] img) {
        return img != null && img.length == SOURCE_SIZE * SOURCE_SIZE;
    }
}
