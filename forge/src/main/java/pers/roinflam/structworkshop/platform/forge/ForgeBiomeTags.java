package pers.roinflam.structworkshop.platform.forge;

import java.util.Optional;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.platform.PlatformBiomeTags;

public final class ForgeBiomeTags implements PlatformBiomeTags {
    @Override
    public Optional<String> cardTag(String cardKey) {
        return SimpleMappings.BIOME_CARDS.stream()
                .filter(c -> c.key().equals(cardKey) && c.tag().startsWith("#forge:"))
                .map(SimpleMappings.BiomeCard::tag)
                .findFirst();
    }

    // 已发布的版本存的本来就是 forge: 的写法
    @Override
    public String upgradeTag(String stored) {
        return stored;
    }
}
