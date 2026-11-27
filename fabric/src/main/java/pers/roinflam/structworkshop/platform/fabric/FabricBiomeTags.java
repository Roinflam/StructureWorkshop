package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.platform.PlatformBiomeTags;

/**
 * Fabric 1.20.1 的通用标签在 c: 下，群系标签不带 is_（c:plains），方块标签和 Forge 同名（c:ores）。
 * Forge 版存下的 #forge:is_X 按下表转；表里没有的 is_ 标签 Fabric 没有对应，原样保留并记一笔日志。
 */
public final class FabricBiomeTags implements PlatformBiomeTags {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FORGE = "forge:";

    // 对着 Fabric API 0.92.6 的 ConventionalBiomeTags 定；带 /overworld 这类后缀的一并归到不带后缀的那个
    private static final Map<String, String> BIOMES = Map.ofEntries(
            Map.entry("is_hot", "climate_hot"),
            Map.entry("is_cold", "climate_cold"),
            Map.entry("is_wet", "climate_wet"),
            Map.entry("is_dry", "climate_dry"),
            Map.entry("is_sparse", "vegetation_sparse"),
            Map.entry("is_dense", "vegetation_dense"),
            Map.entry("is_coniferous", "tree_coniferous"),
            Map.entry("is_dead", "dead"),
            Map.entry("is_mushroom", "mushroom"),
            Map.entry("is_water", "aquatic"),
            Map.entry("is_desert", "desert"),
            Map.entry("is_plains", "plains"),
            Map.entry("is_swamp", "swamp"),
            Map.entry("is_snowy", "snowy"),
            Map.entry("is_wasteland", "wasteland"),
            Map.entry("is_void", "void"),
            Map.entry("is_underground", "underground"),
            Map.entry("is_cave", "caves"),
            Map.entry("is_peak", "mountain_peak"),
            Map.entry("is_slope", "mountain_slope"),
            Map.entry("is_mountain", "mountain"));

    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    @Override
    public Optional<String> cardTag(String cardKey) {
        return SimpleMappings.BIOME_CARDS.stream()
                .filter(c -> c.key().equals(cardKey) && c.tag().startsWith("#" + FORGE))
                .map(c -> upgradeTag(c.tag()))
                .findFirst();
    }

    @Override
    public String upgradeTag(String stored) {
        boolean hash = stored.startsWith("#");
        String id = hash ? stored.substring(1) : stored;
        if (!id.startsWith(FORGE)) {
            return stored;
        }
        String path = id.substring(FORGE.length());
        String converted;
        if (path.startsWith("is_")) {
            int slash = path.indexOf('/');
            converted = BIOMES.get(slash < 0 ? path : path.substring(0, slash));
            if (converted == null) {
                if (REPORTED.add(stored)) {
                    LOGGER.warn("structworkshop: tag {} has no Fabric counterpart, kept as is", stored);
                }
                return stored;
            }
        } else {
            converted = path;
        }
        return (hash ? "#" : "") + "c:" + converted;
    }
}
