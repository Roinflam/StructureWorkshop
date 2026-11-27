package pers.roinflam.structworkshop.core;

import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;
import pers.roinflam.structworkshop.data.SubstituteOverlap;
import pers.roinflam.structworkshop.terrainfit.TerrainFitConfig;

/**
 * structworkshop-common.toml（ModConfig.Type.COMMON）：服务端和内置服读。
 * 客户端需要的上限经 S2CHello 下发，不直接读这里。键、默认值、范围见设计 9.1。
 */
public final class SwConfig {
    public static final ForgeConfigSpec SPEC;

    // worldgen
    public static final ForgeConfigSpec.BooleanValue WORLDGEN_ENABLED;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> WORLDGEN_DIMENSION_BLACKLIST;
    public static final ForgeConfigSpec.BooleanValue WORLDGEN_LOG_PLACEMENTS;
    public static final ForgeConfigSpec.IntValue WORLDGEN_TEMPLATE_CACHE_MB;
    public static final ForgeConfigSpec.IntValue WORLDGEN_ESTIMATE_MAX_CANDIDATES;
    public static final ForgeConfigSpec.IntValue WORLDGEN_LOCATE_TIME_LIMIT;
    public static final ForgeConfigSpec.EnumValue<SubstituteOverlap> WORLDGEN_SUBSTITUTE_OVERLAP;

    // permissions
    public static final ForgeConfigSpec.IntValue PERM_VIEW;
    public static final ForgeConfigSpec.IntValue PERM_EDIT;
    public static final ForgeConfigSpec.IntValue PERM_PLACE;
    public static final ForgeConfigSpec.IntValue PERM_ADMIN;
    public static final ForgeConfigSpec.BooleanValue PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS;

    // selection
    public static final ForgeConfigSpec.IntValue SELECTION_MAX_AXIS;
    public static final ForgeConfigSpec.IntValue SELECTION_MAX_VOLUME;
    public static final ForgeConfigSpec.IntValue SELECTION_MAX_CHUNKS;
    public static final ForgeConfigSpec.IntValue SELECTION_MAX_PICK_DISTANCE;

    // capture
    public static final ForgeConfigSpec.IntValue CAPTURE_TICK_BUDGET_MS;
    public static final ForgeConfigSpec.IntValue CAPTURE_CHUNK_WAIT_SECONDS;
    public static final ForgeConfigSpec.IntValue CAPTURE_MAX_ENTITIES;
    public static final ForgeConfigSpec.BooleanValue CAPTURE_STRIP_COMMAND_BLOCKS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CAPTURE_REMAP;

    // placement
    public static final ForgeConfigSpec.IntValue PLACEMENT_TICK_BUDGET_MS;
    public static final ForgeConfigSpec.IntValue PLACEMENT_MAX_TEST_DISTANCE;
    public static final ForgeConfigSpec.IntValue PLACEMENT_UNDO_PER_PLAYER;
    public static final ForgeConfigSpec.IntValue PLACEMENT_MAX_UNDO_VOLUME;

    // storage
    public static final ForgeConfigSpec.IntValue STORAGE_HISTORY_KEEP;
    public static final ForgeConfigSpec.IntValue STORAGE_TRASH_KEEP_DAYS;
    public static final ForgeConfigSpec.BooleanValue STORAGE_WATCH_FOLDER;
    public static final ForgeConfigSpec.BooleanValue LIBRARY_PRESET_CATEGORIES;

    // network
    public static final ForgeConfigSpec.IntValue NETWORK_PREVIEW_BYTES_PER_TICK;
    public static final ForgeConfigSpec.IntValue NETWORK_MAX_PREVIEW_BYTES;
    public static final ForgeConfigSpec.BooleanValue NETWORK_ALLOW_UPLOAD;
    public static final ForgeConfigSpec.BooleanValue NETWORK_ALLOW_DOWNLOAD;
    public static final ForgeConfigSpec.IntValue NETWORK_UPLOAD_MAX_BYTES;

    // natives
    public static final ForgeConfigSpec.BooleanValue NATIVES_ENABLED;
    public static final ForgeConfigSpec.BooleanValue NATIVES_RECONCILE;
    public static final ForgeConfigSpec.IntValue NATIVES_TEMPLATE_SCAN_LIMIT;
    public static final ForgeConfigSpec.ConfigValue<String> NATIVES_FALLBACK_LANGUAGE;

    // command
    public static final ForgeConfigSpec.ConfigValue<String> COMMAND_ALIAS;

    /** capture.remap 的默认值：Lootr 的几种箱子换回原版方块（抓取时用，格式 "源方块=目标方块"）。 */
    public static final List<String> DEFAULT_REMAP = List.of(
            "lootr:lootr_chest=minecraft:chest",
            "lootr:lootr_inventory=minecraft:chest",
            "lootr:lootr_barrel=minecraft:barrel",
            "lootr:lootr_trapped_chest=minecraft:trapped_chest",
            "lootr:lootr_shulker=minecraft:shulker_box");

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("worldgen");
        WORLDGEN_ENABLED = b.comment("Master switch. When off, no workshop structure generates naturally.")
                .define("enabled", true);
        WORLDGEN_DIMENSION_BLACKLIST = b.comment("Dimensions where nothing generates, e.g. [\"minecraft:the_end\"].")
                .<String>defineListAllowEmpty(List.of("dimensionBlacklist"), List::of, o -> o instanceof String);
        WORLDGEN_LOG_PLACEMENTS = b.comment("Write one log line per accepted start (for troubleshooting).")
                .define("logPlacements", false);
        WORLDGEN_TEMPLATE_CACHE_MB = b.comment("In-memory template cache size in MB.")
                .defineInRange("templateCacheMB", 256, 32, 4096);
        WORLDGEN_ESTIMATE_MAX_CANDIDATES = b.comment("Estimates sample randomly above this many candidates.")
                .defineInRange("estimateMaxCandidates", 2000, 100, 20000);
        // 默认 10 秒：比 Spigot 看门狗的 30 秒小得多；搜索本身分在多个 tick 里，不会让服务器停住
        WORLDGEN_LOCATE_TIME_LIMIT = b.comment(
                        "Longest time in seconds that /locate structure and /sw native locate may search.",
                        "The search is spread over server ticks, so the server keeps running while it searches.",
                        "When the limit is reached, the search stops and reports that nothing was found in time.",
                        "0 means no limit: /locate structure then runs exactly as in vanilla, in a single tick.")
                .defineInRange("locateTimeLimitSeconds", 10, 0, 600);
        WORLDGEN_SUBSTITUTE_OVERLAP = b.comment(
                        "What to do when a structure replaced as a whole (/sw native replace) would overlap",
                        "a nearby structure, whether from vanilla, another mod or the workshop library.",
                        "ORIGINAL: generate the original structure at that location instead.",
                        "SKIP: generate nothing at that location.",
                        "IGNORE: place the replacement without checking for overlaps.",
                        "Only overlaps that the original structure would not have caused are counted.",
                        "Takes effect for newly generated chunks.")
                .defineEnum("substituteOverlap", SubstituteOverlap.ORIGINAL);
        b.pop();

        b.push("permissions");
        PERM_VIEW = b.comment("OP level for structworkshop.view (open the library, preview, locate, estimate).")
                .defineInRange("view", 2, 0, 4);
        PERM_EDIT = b.comment("OP level for structworkshop.edit (select, save, change settings, import/export).")
                .defineInRange("edit", 2, 0, 4);
        PERM_PLACE = b.comment("OP level for structworkshop.place (test placement, undo).")
                .defineInRange("place", 2, 0, 4);
        PERM_ADMIN = b.comment("OP level for structworkshop.admin (purge trash, reload, cache prune, debug).")
                .defineInRange("admin", 3, 0, 4);
        // 键名换过（原来叫 allowSingleplayerOwnerWithoutCheats、默认 false）：旧配置文件里的 false 作废，用新默认值
        PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS = b.comment(
                        "Let the owner of a singleplayer world use every function even with cheats off.",
                        "Other players who join through Open to LAN, and every player on a dedicated server,",
                        "still go by the OP levels above. Set to false to require cheats in singleplayer too.")
                .define("singleplayerOwnerAlwaysAllowed", true);
        b.pop();

        b.push("selection");
        // 键名换过（原来的 maxAxis / maxVolume / maxPickDistance 上限太小）：旧配置文件里的值作废，用新默认值
        SELECTION_MAX_AXIS = b.comment("Maximum selection length along each axis.")
                .defineInRange("axisLimit", 8192, 16, 30000);
        // 抓取数组和拼模板时的数组同时在内存里，每格约 8 字节；两人同时保存时默认上限下合计约 1 GB
        SELECTION_MAX_VOLUME = b.comment("Maximum selection volume in blocks. Saving needs about 8 bytes of memory per block.")
                .defineInRange("volumeLimit", 67108864, 1, 1073741824);
        SELECTION_MAX_CHUNKS = b.comment("Maximum number of chunks a selection may span when saving.",
                        "Every chunk in the selection is loaded, or generated if it does not exist yet, before reading starts.")
                .defineInRange("chunkLimit", 4096, 1, 1048576);
        SELECTION_MAX_PICK_DISTANCE = b.comment("Server-side limit for far-pick distance.")
                .defineInRange("pickDistanceLimit", 1024, 8, 4096);
        b.pop();

        b.push("capture");
        CAPTURE_TICK_BUDGET_MS = b.comment("Milliseconds per tick spent reading a selection.")
                .defineInRange("tickBudgetMs", 4, 1, 40);
        CAPTURE_CHUNK_WAIT_SECONDS = b.comment("How long to wait for chunks to load before giving up.")
                .defineInRange("chunkWaitSeconds", 30, 5, 300);
        CAPTURE_MAX_ENTITIES = b.comment("Maximum entities stored per structure.")
                .defineInRange("maxEntities", 256, 0, 4096);
        CAPTURE_STRIP_COMMAND_BLOCKS = b.comment("Replace command blocks with air when saving or importing.")
                .define("stripCommandBlocks", true);
        CAPTURE_REMAP = b.comment("Block replacements applied while saving, as \"source=target\".")
                .<String>defineListAllowEmpty(List.of("remap"), () -> DEFAULT_REMAP, o -> o instanceof String);
        b.pop();

        b.push("placement");
        PLACEMENT_TICK_BUDGET_MS = b.comment("Milliseconds per tick spent on test placement and undo.")
                .defineInRange("tickBudgetMs", 4, 1, 40);
        PLACEMENT_MAX_TEST_DISTANCE = b.comment("Maximum distance from the player for test placement.")
                .defineInRange("maxTestDistance", 128, 16, 1024);
        PLACEMENT_UNDO_PER_PLAYER = b.comment("Undo snapshots kept per player.")
                .defineInRange("undoPerPlayer", 5, 0, 50);
        PLACEMENT_MAX_UNDO_VOLUME = b.comment("Placements larger than this cannot be undone.")
                .defineInRange("maxUndoVolume", 8388608, 0, 67108864);
        b.pop();

        b.push("storage");
        STORAGE_HISTORY_KEEP = b.comment("Old template versions kept per structure.")
                .defineInRange("historyKeep", 10, 1, 100);
        STORAGE_TRASH_KEEP_DAYS = b.comment("Days deleted structures stay in the trash.")
                .defineInRange("trashKeepDays", 30, 1, 3650);
        STORAGE_WATCH_FOLDER = b.comment("Reload automatically when files in config/structworkshop/structures change.")
                .define("watchFolder", false);
        b.pop();

        b.push("library");
        LIBRARY_PRESET_CATEGORIES = b.comment("Always show the five built-in categories (house, ruin, dungeon, tower, decor).",
                        "When off, a built-in category is shown only while some structure uses it.")
                .define("presetCategories", true);
        b.pop();

        b.push("network");
        NETWORK_PREVIEW_BYTES_PER_TICK = b.comment("Template bytes sent to each player per tick.")
                .defineInRange("previewBytesPerTick", 65536, 16384, 4194304);
        NETWORK_MAX_PREVIEW_BYTES = b.comment("Templates larger than this are previewed as an outline only.")
                .defineInRange("previewByteLimit", 268435456, 1048576, 1073741824);
        NETWORK_ALLOW_UPLOAD = b.comment("Allow players to upload template files from their computer.")
                .define("allowUpload", true);
        NETWORK_ALLOW_DOWNLOAD = b.comment("Allow players to download templates to their computer.")
                .define("allowDownload", true);
        NETWORK_UPLOAD_MAX_BYTES = b.comment("Maximum size of an uploaded file.")
                .defineInRange("uploadMaxBytes", 8388608, 65536, 268435456);
        b.pop();

        b.push("natives");
        NATIVES_ENABLED = b.comment("Apply the changes in config/structworkshop/overrides.json to vanilla and other mods' structures.",
                        "Turn off to put every game structure back to its default. Needs a restart.")
                .define("enabled", true);
        NATIVES_RECONCILE = b.comment("When the server finishes starting, change back fields that another mod changed after",
                        "Structure Workshop applied its settings. Turn off to let the other mod win.")
                .define("reconcile", true);
        NATIVES_TEMPLATE_SCAN_LIMIT = b.comment("Most templates collected when listing the templates of one structure.")
                .defineInRange("templateScanLimit", 4096, 256, 65536);
        // 不在这里校验语言名：jar 里有哪些语言要等加载语言表时才知道，认不出时退回 zh_cn
        NATIVES_FALLBACK_LANGUAGE = b.comment("Language used for command replies sent to players without Structure Workshop installed,",
                        "e.g. zh_cn or en_us.")
                .define("fallbackLanguage", "zh_cn", o -> o instanceof String);
        b.pop();

        b.push("command");
        COMMAND_ALIAS = b.comment("Short alias for /structworkshop; leave empty for none. Needs a restart.")
                .define("alias", "sw");
        b.pop();

        TerrainFitConfig.define(b);

        SPEC = b.build();
    }

    private SwConfig() {
    }
}
