package pers.roinflam.structworkshop.client.ui.theme;

import java.util.Locale;

/**
 * 界面主题。配置键 ui.theme 存的就是这里的名字。
 *
 * <p>只放数据，不碰任何客户端类：配置类 {@code SwClientConfig} 在专用服上也会加载，要能引用它。
 */
public enum UiThemeId {
    /** 图册：书与笔，原版书本贴图九宫格。默认主题。 */
    BOOK("5", "minecraft:book"),
    /** 经典菜单：泥土底，原版按钮贴图。 */
    CLASSIC("6", "minecraft:dirt"),
    /** 进度：原版进度界面的窗口框和条。 */
    ADVANCEMENT("10", "minecraft:knowledge_book"),
    /** 工坊：代码自绘的暖色界面（UiTheme 的取值）。 */
    WORKSHOP("warm", "minecraft:crafting_table");

    private final String prototype;
    private final String iconItem;

    UiThemeId(String prototype, String iconItem) {
        this.prototype = prototype;
        this.iconItem = iconItem;
    }

    /**
     * 主题列表里代表这套的物品 ID（经典菜单的主题行画成 32×32 物品图标）。只存字符串，
     * 由客户端界面自己去物品注册表里找。
     */
    public String iconItem() {
        return iconItem;
    }

    /** 对应的原型目录名（ui2/5、ui2/6、ui2/10、ui2/warm），对照截图时用。 */
    public String prototype() {
        return prototype;
    }

    /** 主题名的语言键。 */
    public String nameKey() {
        return "structworkshop.ui.theme." + name().toLowerCase(Locale.ROOT);
    }

    /** 主题一句话说明的语言键。 */
    public String descKey() {
        return nameKey() + ".desc";
    }
}
