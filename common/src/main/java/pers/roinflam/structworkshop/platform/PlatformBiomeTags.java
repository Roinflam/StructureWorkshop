package pers.roinflam.structworkshop.platform;

import java.util.Optional;

/** 各加载器的通用群系、方块标签写法不同（forge:is_plains / c:plains / c:is_plains）。 */
public interface PlatformBiomeTags {
    static PlatformBiomeTags get() {
        return Services.BiomeTagsHolder.INSTANCE;
    }

    Optional<String> cardTag(String cardKey);

    String upgradeTag(String stored);
}
