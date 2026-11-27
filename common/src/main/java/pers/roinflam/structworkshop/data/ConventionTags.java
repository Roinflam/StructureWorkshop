package pers.roinflam.structworkshop.data;

import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Forge 1.20.1 的 forge: 通用标签在 1.21 通用约定（c:，NeoForge 和 Fabric 共用）里叫什么。
 * 群系表和方块表对着 NeoForge 21.1.265 jar 里 data/c/tags 下的文件逐个核过；
 * 同名搬过去的只列在 SAME 里，改了名的列在 RENAMED 里，带 /end、/overworld 这类后缀的按前半段换、后缀照留。
 */
public final class ConventionTags {
    private static final String FORGE = "forge:";

    private static final Set<String> SAME = Set.of(
            // 群系
            "is_cave", "is_cold", "is_dead", "is_desert", "is_dry", "is_hot", "is_lush", "is_magical", "is_modified",
            "is_mountain", "is_mushroom", "is_plains", "is_plateau", "is_rare", "is_sandy", "is_snowy", "is_spooky",
            "is_swamp", "is_underground", "is_void", "is_wasteland", "is_wet",
            // 方块
            "barrels", "bookshelves", "chests", "end_stones", "fence_gates", "fences", "glass_panes", "ores",
            "ore_bearing_ground", "ore_rates", "ores_in_ground", "storage_blocks");

    private static final Map<String, String> RENAMED = Map.ofEntries(
            Map.entry("is_coniferous", "is_tree/coniferous"),
            Map.entry("is_dense", "is_dense_vegetation"),
            Map.entry("is_sparse", "is_sparse_vegetation"),
            Map.entry("is_peak", "is_mountain/peak"),
            Map.entry("is_slope", "is_mountain/slope"),
            Map.entry("is_water", "is_aquatic"),
            Map.entry("cobblestone", "cobblestones"),
            Map.entry("glass", "glass_blocks"),
            Map.entry("gravel", "gravels"),
            Map.entry("netherrack", "netherracks"),
            Map.entry("obsidian", "obsidians"),
            Map.entry("sand", "sands"),
            Map.entry("sandstone", "sandstone/blocks"),
            Map.entry("stone", "stones"));

    // 整条换名的子标签：硅玻璃（沙子烧的，含染色、不含遮光）在 1.21 叫 cheap
    private static final Map<String, String> RENAMED_FULL = Map.of("glass/silica", "glass_blocks/cheap");

    // 1.21 里没有这几个子标签（染色玻璃按颜色、部分储存方块），整条不换
    private static final Set<String> NO_SUFFIX = Set.of("glass", "glass_panes", "storage_blocks", "sandstone");
    private static final Set<String> SUFFIX_OK = Set.of("glass/colorless", "glass/tinted", "glass_panes/colorless",
            "storage_blocks/coal", "storage_blocks/copper", "storage_blocks/diamond", "storage_blocks/emerald",
            "storage_blocks/gold", "storage_blocks/iron", "storage_blocks/lapis", "storage_blocks/netherite",
            "storage_blocks/raw_copper", "storage_blocks/raw_gold", "storage_blocks/raw_iron");

    private ConventionTags() {
    }

    /** "#forge:X" 或 "forge:X" 换成 c: 的写法（前面的 # 照留）；不是 forge: 的原样返回；forge: 但 1.21 没有对应的返回 null。 */
    @Nullable
    public static String fromForge(String stored) {
        boolean hash = stored.startsWith("#");
        String id = hash ? stored.substring(1) : stored;
        if (!id.startsWith(FORGE)) {
            return stored;
        }
        String path = id.substring(FORGE.length());
        String full = RENAMED_FULL.get(path);
        if (full != null) {
            return (hash ? "#" : "") + "c:" + full;
        }
        int slash = path.indexOf('/');
        String head = slash < 0 ? path : path.substring(0, slash);
        String tail = slash < 0 ? "" : path.substring(slash);
        if (!tail.isEmpty() && NO_SUFFIX.contains(head) && !SUFFIX_OK.contains(path)) {
            return null;
        }
        String mapped;
        if (SAME.contains(head)) {
            mapped = head;
        } else {
            mapped = RENAMED.get(head);
            if (mapped == null) {
                return null;
            }
        }
        return (hash ? "#" : "") + "c:" + mapped + tail;
    }
}
