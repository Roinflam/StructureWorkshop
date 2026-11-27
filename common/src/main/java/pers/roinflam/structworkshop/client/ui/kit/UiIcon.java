package pers.roinflam.structworkshop.client.ui.kit;

/**
 * 图标图集 textures/gui/icons.png 里的 49 个图标（设计 10.5）：512×512，16×16 格、每格 32 px，
 * 按声明顺序从左到右、从上到下排。声明顺序就是图集里的位置，只许往后加，不许调换。
 */
public enum UiIcon {
    SEARCH, FILTER, SORT, CLOSE, PLUS, MORE,
    CHEVRON_DOWN, CHEVRON_RIGHT, CHEVRON_LEFT, CHEVRON_UP,
    CHECK, TRASH, EDIT, COPY, FOLDER, REFRESH, EYE, EYE_OFF,
    ROTATE, ORTHO, SLICE, GRID, GROUND, RESET_VIEW, EXPAND,
    HELP, INFO, WARNING, ERROR, SUCCESS,
    LOCK, DICE, WAND, LOCATE, PLACE, DRAG, TAG, GLOBE, LEAF, MOUNTAIN, SLIDERS, SPARKLE, UNDO, KEYBOARD,
    IMPORT, EXPORT, CHEST, LOGO,
    /** WAND 去掉彩色星的单色版（菜单里和别的单色图标并排时用）。 */
    WAND_MONO;

    /** 图集里一格的边长（像素）。 */
    public static final int CELL = 32;
    /** 图集边长（像素）。 */
    public static final int ATLAS_SIZE = 512;

    /** 在图集里的左上角 u（像素）。 */
    public int u() {
        return (ordinal() % 16) * CELL;
    }

    /** 在图集里的左上角 v（像素）。 */
    public int v() {
        return (ordinal() / 16) * CELL;
    }
}
