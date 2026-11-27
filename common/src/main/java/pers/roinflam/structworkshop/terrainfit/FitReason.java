package pers.roinflam.structworkshop.terrainfit;

import java.util.Locale;
import javax.annotation.Nullable;

/**
 * 管不管一个结构 / piece 的原因（DESIGN 19.4）。code 走网络和语言键，只往后加，不改已有的值。
 */
public enum FitReason {
    DEFAULT_ON(0, true),
    FORCED_ON(1, true),
    INCLUDED(2, true),
    OWN(3, true),
    GLOBAL_OFF(16, false),
    DIMENSION(17, false),
    FORCED_OFF(18, false),
    EXCLUDED(19, false),
    SKIP_TAG(20, false),
    BURY(21, false),
    UNDERGROUND_STEP(22, false),
    NO_ID(23, false),
    NOT_RIGID(32, false),
    IN_WATER(33, false),
    TOO_HIGH(34, false),
    UNTRUSTED_FAR(35, false),
    OWN_FIT_OFF(36, false),
    OWN_WATER(37, false),
    OWN_NO_BLEND(38, false),
    OWN_BURY(39, false),
    PIECE_BURY(40, false),
    NO_SLOPE(41, false),
    STACKED(42, false);

    private static final FitReason[] BY_CODE = new FitReason[64];

    static {
        for (FitReason r : values()) {
            BY_CODE[r.code] = r;
        }
    }

    private final byte code;
    private final boolean handled;

    FitReason(int code, boolean handled) {
        this.code = (byte) code;
        this.handled = handled;
    }

    public byte code() {
        return code;
    }

    /** 结构级的结论是不是「管」；OWN 只表示交给自存结构的条目判。 */
    public boolean handled() {
        return handled;
    }

    public boolean pieceLevel() {
        return code >= 32;
    }

    public String langKey() {
        return "terrainfit.reason." + name().toLowerCase(Locale.ROOT);
    }

    @Nullable
    public static FitReason byCode(byte code) {
        return code >= 0 && code < BY_CODE.length ? BY_CODE[code] : null;
    }
}
