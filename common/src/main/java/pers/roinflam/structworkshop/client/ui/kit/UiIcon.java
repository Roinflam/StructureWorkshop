package pers.roinflam.structworkshop.client.ui.kit;

// 声明顺序就是图集里的位置（512×512，16×16 格、每格 32 px，从左到右、从上到下），只许往后加，不许调换。
public enum UiIcon {
    SEARCH, FILTER, SORT, CLOSE, PLUS, MORE,
    CHEVRON_DOWN, CHEVRON_RIGHT, CHEVRON_LEFT, CHEVRON_UP,
    CHECK, TRASH, EDIT, COPY, FOLDER, REFRESH, EYE, EYE_OFF,
    ROTATE, ORTHO, SLICE, GRID, GROUND, RESET_VIEW, EXPAND,
    HELP, INFO, WARNING, ERROR, SUCCESS,
    LOCK, DICE, WAND, LOCATE, PLACE, DRAG, TAG, GLOBE, LEAF, MOUNTAIN, SLIDERS, SPARKLE, UNDO, KEYBOARD,
    IMPORT, EXPORT, CHEST, LOGO,
    WAND_MONO;

    public static final int CELL = 32;
    public static final int ATLAS_SIZE = 512;

    public int u() {
        return (ordinal() % 16) * CELL;
    }

    public int v() {
        return (ordinal() / 16) * CELL;
    }
}
