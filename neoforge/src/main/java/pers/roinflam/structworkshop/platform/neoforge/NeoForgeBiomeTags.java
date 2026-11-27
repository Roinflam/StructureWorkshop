package pers.roinflam.structworkshop.platform.neoforge;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.ConventionTags;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.platform.PlatformBiomeTags;

/**
 * 1.20.1 存下的 #forge:X 换成 1.21 的写法：通用约定的部分查 {@link ConventionTags}（Fabric 1.21.1 共用那一份），
 * 只有 NeoForge 自己命名空间下的几个在这里补；两边都没有对应的原样保留，记一笔日志。
 */
public final class NeoForgeBiomeTags implements PlatformBiomeTags {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<String, String> NEOFORGE_ONLY = Map.of(
            "#forge:enderman_place_on_blacklist", "#neoforge:enderman_place_on_blacklist",
            "#forge:needs_wood_tool", "#neoforge:needs_wood_tool",
            "#forge:needs_gold_tool", "#neoforge:needs_gold_tool",
            "#forge:needs_netherite_tool", "#neoforge:needs_netherite_tool");

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    @Override
    public Optional<String> cardTag(String cardKey) {
        return SimpleMappings.BIOME_CARDS.stream()
                .filter(c -> c.key().equals(cardKey) && c.tag().startsWith("#forge:"))
                .map(c -> upgradeTag(c.tag()))
                .findFirst();
    }

    @Override
    public String upgradeTag(String stored) {
        String c = ConventionTags.fromForge(stored);
        if (c != null) {
            return c;
        }
        String key = stored.startsWith("#") ? stored : "#" + stored;
        String neo = NEOFORGE_ONLY.get(key);
        if (neo != null) {
            return stored.startsWith("#") ? neo : neo.substring(1);
        }
        if (REPORTED.add(stored)) {
            LOGGER.warn("structworkshop: tag {} has no 1.21 counterpart, kept as is", stored);
        }
        return stored;
    }
}
