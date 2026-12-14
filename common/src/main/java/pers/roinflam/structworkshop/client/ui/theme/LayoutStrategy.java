package pers.roinflam.structworkshop.client.ui.theme;


import javax.annotation.Nullable;

// 实现必须是纯算术，GameTest 里按各种窗口尺寸直接调
public interface LayoutStrategy {
    LibraryLayout compute(Input in);

    record Input(float uiW, float uiH, boolean showDetail, boolean collapsePreview, boolean userExpanded,
                 boolean pro, @Nullable TopBar bar) {
        public Input(float uiW, float uiH, boolean showDetail, boolean collapsePreview, boolean userExpanded,
                     boolean pro) {
            this(uiW, uiH, showDetail, collapsePreview, userExpanded, pro, null);
        }
    }

    // 界面量好传进来，版式里不碰字体
    record TopBar(float titleW, float newW, float modeW, float importW, float filterIconW, float backW,
                  java.util.Map<LibraryLayout.Slot, Float> wants) {
        public TopBar(float titleW, float newW, float modeW, float importW, float filterIconW, float backW) {
            this(titleW, newW, modeW, importW, filterIconW, backW, java.util.Map.of());
        }

        public TopBar {
            wants = wants == null ? java.util.Map.of() : java.util.Map.copyOf(wants);
        }

        public float want(LibraryLayout.Slot s, float fallback) {
            Float v = wants.get(s);
            return v == null ? fallback : v;
        }
    }
}
