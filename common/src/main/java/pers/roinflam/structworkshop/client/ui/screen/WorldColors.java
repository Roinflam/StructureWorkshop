package pers.roinflam.structworkshop.client.ui.screen;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.SimplePlace;

/**
 * 群系卡、「放在」卡、维度卡上那个小方块的颜色，一处管全部。
 * 这些是数据色（代表某个群系 / 维度 / 落点），四套主题共用，不跟主题换。
 *
 * <p>主世界 / 下界 / 末地在维度卡（{@link #dimension}）和群系卡（{@link #biomeCard} 的 nether、end）上现在仍是两套值，
 * 先原样搬过来；要统一成一套时只改这里。
 */
public final class WorldColors {
    /** 没登记颜色的群系卡、别的模组的维度。 */
    public static final int FALLBACK = 0xFF7F7366;
    /** 卡片以外另选的单个群系或标签。 */
    public static final int PICKED_BIOME = 0xFF6FA8DC;

    private static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    private static final ResourceLocation NETHER = ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether");
    private static final ResourceLocation END = ResourceLocation.fromNamespaceAndPath("minecraft", "the_end");

    private static final Map<String, Integer> BIOME_CARDS = Map.ofEntries(
            Map.entry("plains", 0xFF8DB360),
            Map.entry("forest", 0xFF4E8A34),
            Map.entry("taiga", 0xFF3E6B4A),
            Map.entry("jungle", 0xFF3FA024),
            Map.entry("savanna", 0xFFB5A85A),
            Map.entry("desert", 0xFFE3D39C),
            Map.entry("badlands", 0xFFC2662F),
            Map.entry("swamp", 0xFF5A6B3A),
            Map.entry("snowy", 0xFFE8F0F2),
            Map.entry("hill", 0xFF7C9A5C),
            Map.entry("beach", 0xFFE8DCA0),
            Map.entry("river", 0xFF3F76E4),
            Map.entry("ocean", 0xFF2E5FB0),
            Map.entry("deep_ocean", 0xFF1F3F80),
            Map.entry("mushroom", 0xFFA07AA8),
            Map.entry("cave", 0xFF6B6560),
            Map.entry("nether", 0xFF8E2F2A),
            Map.entry("end", 0xFFD9D49A),
            Map.entry("mountain", 0xFF9A9A96));

    private static final Map<SimplePlace, Integer> PLACES = Map.of(
            SimplePlace.SURFACE, 0xFF6E9E44, SimplePlace.SEABED, 0xFF2F5D8A, SimplePlace.WATER_SURFACE, 0xFF4A8FD8,
            SimplePlace.SKY, 0xFFB9D6EE, SimplePlace.UNDERGROUND, 0xFF7B746C, SimplePlace.CAVE, 0xFF4A433D);

    private WorldColors() {
    }

    /** 简易页群系卡（键是 {@code SimpleMappings.BiomeCard.key()}）。 */
    public static int biomeCard(String key) {
        return BIOME_CARDS.getOrDefault(key, FALLBACK);
    }

    /** 「放在」卡；每种落点都登记了颜色。 */
    public static int place(SimplePlace p) {
        return PLACES.get(p);
    }

    /** 维度卡、维度选择框。 */
    public static int dimension(ResourceLocation d) {
        if (d.equals(OVERWORLD)) {
            return 0xFF5E9E3A;
        }
        if (d.equals(NETHER)) {
            return 0xFF9E3B30;
        }
        if (d.equals(END)) {
            return 0xFFD9D49A;
        }
        return FALLBACK;
    }
}
