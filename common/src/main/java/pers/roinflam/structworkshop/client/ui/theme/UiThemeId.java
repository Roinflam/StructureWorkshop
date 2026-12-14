package pers.roinflam.structworkshop.client.ui.theme;

import java.util.Locale;

// 配置键 ui.theme 存的就是这里的名字，不能改。
// 只放数据，不碰客户端类：SwClientConfig 在专用服上也会加载，要能引用它。
public enum UiThemeId {
    BOOK("5", "minecraft:book"),
    CLASSIC("6", "minecraft:dirt"),
    ADVANCEMENT("10", "minecraft:knowledge_book"),
    WORKSHOP("warm", "minecraft:crafting_table"),
    MOONLIT("moonlit", "minecraft:lantern");

    public static final UiThemeId DEFAULT = MOONLIT;

    private final String prototype;
    private final String iconItem;

    UiThemeId(String prototype, String iconItem) {
        this.prototype = prototype;
        this.iconItem = iconItem;
    }

    // 只存字符串，由客户端界面自己去物品注册表里找
    public String iconItem() {
        return iconItem;
    }

    public boolean codeDrawn() {
        return this == WORKSHOP || this == MOONLIT;
    }

    public String prototype() {
        return prototype;
    }

    public String nameKey() {
        return "structworkshop.ui.theme." + name().toLowerCase(Locale.ROOT);
    }

    public String descKey() {
        return nameKey() + ".desc";
    }
}
