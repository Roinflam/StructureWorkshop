package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

// 实现必须是纯算术，GameTest 里直接调
public interface DialogStrategy {
    Box compute(Input in);

    default Box compute(Input in, boolean context, boolean centered) {
        return compute(in);
    }

    default Box compute(Input in, boolean context, boolean centered, boolean bareHeader) {
        return compute(in, context, centered);
    }

    default Box compute(Input in, boolean context, boolean centered, boolean bareHeader, boolean footRow) {
        return compute(in, context, centered, bareHeader);
    }

    default Rect headerRow(Box box) {
        return Rect.EMPTY;
    }

    default Rect footerRow(Box box) {
        return Rect.EMPTY;
    }

    default boolean hideCoveredButtons() {
        return false;
    }

    default int stackedButtonBacking() {
        return 0;
    }

    default Rect contextLine(Box box) {
        return Rect.EMPTY;
    }

    record Input(float uiW, float uiH, float preferredW, float[] buttonWs, DoubleUnaryOperator bodyH, int s,
                 int leftCount) {
        public Input(float uiW, float uiH, float preferredW, float[] buttonWs, DoubleUnaryOperator bodyH, int s) {
            this(uiW, uiH, preferredW, buttonWs, bodyH, s, 0);
        }
    }

    record Box(Rect panel, Rect header, Rect title, boolean titleCentered, Rect body, Rect footer, Rect close,
               List<Rect> buttons) {
    }
}
