package pers.roinflam.structworkshop.platform.fabric;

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
 * 1.21 的通用标签 NeoForge 和 Fabric 共用一套 c:，Forge 1.20.1 存下的 #forge:X 查 {@link ConventionTags}。
 * Fabric 1.20.1 存下的旧群系标签（#c:plains 这类不带 is_ 的，1.21.1 上已经是空的）先换回对应的 forge: 名再查同一张表。
 * 两边都没有对应的原样保留，记一笔日志。
 */
public final class FabricBiomeTags implements PlatformBiomeTags {
    private static final Logger LOGGER = LogUtils.getLogger();

    // Fabric 1.20.1 版换出来的群系标签 → 当初的 forge: 名（照 1.20.1 这个类的转换表反过来）
    private static final Map<String, String> FABRIC_120 = Map.ofEntries(
            Map.entry("climate_hot", "is_hot"),
            Map.entry("climate_cold", "is_cold"),
            Map.entry("climate_wet", "is_wet"),
            Map.entry("climate_dry", "is_dry"),
            Map.entry("vegetation_sparse", "is_sparse"),
            Map.entry("vegetation_dense", "is_dense"),
            Map.entry("tree_coniferous", "is_coniferous"),
            Map.entry("dead", "is_dead"),
            Map.entry("mushroom", "is_mushroom"),
            Map.entry("aquatic", "is_water"),
            Map.entry("desert", "is_desert"),
            Map.entry("plains", "is_plains"),
            Map.entry("swamp", "is_swamp"),
            Map.entry("snowy", "is_snowy"),
            Map.entry("wasteland", "is_wasteland"),
            Map.entry("void", "is_void"),
            Map.entry("underground", "is_underground"),
            Map.entry("caves", "is_cave"),
            Map.entry("mountain_peak", "is_peak"),
            Map.entry("mountain_slope", "is_slope"),
            Map.entry("mountain", "is_mountain"));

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
        boolean hash = stored.startsWith("#");
        String id = hash ? stored.substring(1) : stored;
        String old = id.startsWith("c:") ? FABRIC_120.get(id.substring(2)) : null;
        String forge = old != null ? (hash ? "#" : "") + "forge:" + old : stored;
        String c = ConventionTags.fromForge(forge);
        if (c != null) {
            return c;
        }
        if (REPORTED.add(stored)) {
            LOGGER.warn("structworkshop: tag {} has no 1.21 counterpart, kept as is", stored);
        }
        return stored;
    }
}
