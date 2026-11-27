package pers.roinflam.structworkshop.platform;

import java.util.Optional;

/** 各加载器的通用群系、方块标签写法不同（forge:is_plains / c:plains / c:is_plains）。 */
public interface PlatformBiomeTags {
    static PlatformBiomeTags get() {
        return Services.BiomeTagsHolder.INSTANCE;
    }

    /** 简易页群系卡片在这个平台上用的标签，形如 "#forge:is_plains"；这张卡片用原版标签时为空。 */
    Optional<String> cardTag(String cardKey);

    /** 读进来的标签值（群系或方块，带不带 "#" 都行）转成这个平台的写法；转不了原样返回。 */
    String upgradeTag(String stored);
}
