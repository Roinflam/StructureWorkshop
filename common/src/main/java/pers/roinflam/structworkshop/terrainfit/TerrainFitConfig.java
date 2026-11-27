package pers.roinflam.structworkshop.terrainfit;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraftforge.common.ForgeConfigSpec;
import pers.roinflam.structworkshop.core.SwConfig;

/** structworkshop-common.toml 的 terrainFit 段（DESIGN 19.10）。由 SwConfig 的静态块调 define。 */
public final class TerrainFitConfig {
    public static final List<String> DEFAULT_DIMENSION_BLACKLIST = List.of(
            "minecraft:the_nether", "minecraft:the_end", "aether:the_aether");

    public static ForgeConfigSpec.BooleanValue ENABLED;
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> DIMENSION_BLACKLIST;
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> INCLUDE;
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> EXCLUDE;
    public static ForgeConfigSpec.IntValue SKIRT_WIDTH;
    public static ForgeConfigSpec.IntValue MAX_DEPTH;
    public static ForgeConfigSpec.IntValue WATER_MAX_DEPTH;
    public static ForgeConfigSpec.BooleanValue CUT_ENABLED;
    public static ForgeConfigSpec.IntValue CUT_WIDTH;
    public static ForgeConfigSpec.IntValue CUT_MAX_DEPTH;
    public static ForgeConfigSpec.BooleanValue LOG_STATS;

    // 开关对照看过：多数地方削了看不出差别，个别地方反倒多出一条窄沟，所以默认关、留给服主自己开。
    // FitParams.DEFAULT.cut() 还是 true，那是测试削高本身用的参数，不是配置默认值
    public static final boolean CUT_DEFAULT = false;

    private TerrainFitConfig() {
    }

    public static void define(ForgeConfigSpec.Builder b) {
        b.push("terrainFit");
        ENABLED = b.comment("Master switch. When on, structures get the overhanging ground around and below them",
                        "filled in as they generate; with cutEnabled on, ground rising above their base next to them",
                        "is also cut back into a slope. Changes apply to newly generated chunks only.")
                .define("enabled", true);
        DIMENSION_BLACKLIST = b.comment("Dimensions where terrain is never filled in. Dimensions with a ceiling",
                        "(such as the Nether) are always skipped.")
                .defineListAllowEmpty(List.of("dimensionBlacklist"), () -> DEFAULT_DIMENSION_BLACKLIST, o -> o instanceof String);
        INCLUDE = b.comment("Structures to fill around even if skipped by default.",
                        "Entries: \"modid:path\", \"modid:*\" or \"#namespace:tag\".")
                .defineListAllowEmpty(List.of("include"), () -> List.of(), o -> o instanceof String);
        EXCLUDE = b.comment("Structures never to fill around, written as for include.",
                        "An entry here wins over the same structure in include.",
                        "The built-in skip list is the structure tag structworkshop:terrain_fit_skip.")
                .defineListAllowEmpty(List.of("exclude"), () -> List.of(), o -> o instanceof String);
        SKIRT_WIDTH = b.comment("How far out from a structure's edges the added slope may reach. The slope always",
                        "meets the surrounding ground before this limit and never leaves a step taller than two",
                        "blocks; a structure is never given a slope wider than its own footprint. 0 fills directly",
                        "beneath only.")
                .defineInRange("skirtWidth", FitParams.DEFAULT.skirtWidth(), 0, FitParams.MAX_SKIRT);
        MAX_DEPTH = b.comment("Structures floating higher than this above the terrain are left alone,",
                        "and no single column is filled deeper than this.")
                .defineInRange("maxDepth", FitParams.DEFAULT.maxDepth(), 4, 48);
        WATER_MAX_DEPTH = b.comment("Columns under more water than this are left alone.")
                .defineInRange("waterMaxDepth", FitParams.DEFAULT.waterMax(), 0, 32);
        CUT_ENABLED = b.comment("Also lower ground that stands above a structure's base right next to it, shaping it",
                        "into a slope that rises back to the surrounding terrain. Applies to the same structures as",
                        "filling and is also governed by the master switch and the per-structure settings.",
                        "Off by default.")
                .define("cutEnabled", CUT_DEFAULT);
        CUT_WIDTH = b.comment("How far out from a structure's edges ground may be cut down. The slope rises one block",
                        "for every two outward, so a structure can sink at most half this far below the surrounding ground",
                        "and still meet it with a slope. 0 disables cutting.")
                .defineInRange("cutWidth", FitParams.DEFAULT.cutWidth(), 0, FitParams.MAX_CUT_WIDTH);
        CUT_MAX_DEPTH = b.comment("At most this many blocks are removed from any column. Columns that would need more,",
                        "such as those against a cliff, are left untouched and the slope around them is raised to match.")
                .defineInRange("cutMaxDepth", FitParams.DEFAULT.cutDepth(), 1, FitParams.MAX_CUT_DEPTH);
        LOG_STATS = b.comment("Write one line of statistics to the log every 5 minutes.")
                .define("logStats", false);
        b.pop();
    }

    /** 没挂进主配置、或文件还没读进来时取默认值。 */
    static <T> T read(@Nullable ForgeConfigSpec.ConfigValue<T> v, T def) {
        if (v == null || !SwConfig.SPEC.isLoaded()) {
            return def;
        }
        return v.get();
    }

    @SuppressWarnings("unchecked")
    static List<String> readList(@Nullable ForgeConfigSpec.ConfigValue<List<? extends String>> v, List<String> def) {
        return (List<String>) read(v, (List<? extends String>) def);
    }
}
