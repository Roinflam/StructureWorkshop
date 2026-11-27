package pers.roinflam.structworkshop.client.ui.theme;


import javax.annotation.Nullable;

/**
 * 结构库的版式：每个主题一套。只管区域和控件的逻辑位置（含顶栏控件的落点表 {@link LibraryLayout#slots}）；
 * 详情页里面的参数行、分组、卡片由控件按 Metrics 自己排。
 * 实现必须是纯算术（GameTest 里按各种窗口尺寸直接调）。
 */
public interface LayoutStrategy {
    LibraryLayout compute(Input in);

    /**
     * @param uiW / uiH       界面像素的界面大小
     * @param showDetail      单栏时当前在详情（不是列表）
     * @param collapsePreview 用户把预览折叠了
     * @param userExpanded    用户手动展开过预览（压过「矮了默认折叠」）
     * @param pro             专业模式
     * @param bar             顶栏里随文字变宽的几样的实际宽度；为空时只算区域、不排顶栏
     */
    record Input(float uiW, float uiH, boolean showDetail, boolean collapsePreview, boolean userExpanded,
                 boolean pro, @Nullable TopBar bar) {
        public Input(float uiW, float uiH, boolean showDetail, boolean collapsePreview, boolean userExpanded,
                     boolean pro) {
            this(uiW, uiH, showDetail, collapsePreview, userExpanded, pro, null);
        }
    }

    /**
     * 顶栏的量（界面像素），由界面量好传进来，版式里不碰字体。
     *
     * @param titleW      标题文字的宽（不含徽标和数量）
     * @param newW        「新建」按钮想要的宽
     * @param modeW       简易 / 专业分段想要的宽
     * @param importW     「导入」按钮想要的宽（放不下时版式把它收成图标钮）
     * @param filterIconW 「筛选」只剩图标时的宽：没有条件时是方块，有条件时图标后跟个数
     * @param backW       单栏详情头里「返回列表」按钮想要的宽
     */
    record TopBar(float titleW, float newW, float modeW, float importW, float filterIconW, float backW,
                  java.util.Map<LibraryLayout.Slot, Float> wants) {
        public TopBar(float titleW, float newW, float modeW, float importW, float filterIconW, float backW) {
            this(titleW, newW, modeW, importW, filterIconW, backW, java.util.Map.of());
        }

        public TopBar {
            wants = wants == null ? java.util.Map.of() : java.util.Map.copyOf(wants);
        }

        /** 某个槽的控件想要的宽（图册的可点文字、书下按钮按字宽排）；界面没量就是 fallback。 */
        public float want(LibraryLayout.Slot s, float fallback) {
            Float v = wants.get(s);
            return v == null ? fallback : v;
        }
    }
}
