package pers.roinflam.structworkshop.core;

import java.util.regex.Pattern;
import net.minecraftforge.common.ForgeConfigSpec;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;

/**
 * structworkshop-client.toml（ModConfig.Type.CLIENT）。键和默认值见设计 9.2。
 * 这里只放数据和枚举，不碰任何 net.minecraft.client 的类，专用服上加载也没事（那边不会读这份配置）。
 * 主题枚举 UiThemeId 虽然放在 client 包里，也是纯数据。
 */
public final class SwClientConfig {
    public static final ForgeConfigSpec SPEC;

    public enum UiMode { SIMPLE, PRO }

    public enum PreviewQuality { HIGH, MEDIUM, LOW }

    public enum HudAnchor { LEFT_MIDDLE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    public enum HudHints { AUTO, ALWAYS, NEVER }

    // ui
    public static final ForgeConfigSpec.EnumValue<UiThemeId> UI_THEME;
    public static final ForgeConfigSpec.EnumValue<UiMode> UI_DEFAULT_MODE;
    /** "auto" / "follow" / "1".."6"，含义见设计 10.1。 */
    public static final ForgeConfigSpec.ConfigValue<String> UI_SCALE;
    /** 强调色，"#RRGGBB"；只有工坊主题用。 */
    public static final ForgeConfigSpec.ConfigValue<String> UI_ACCENT;
    public static final ForgeConfigSpec.BooleanValue UI_REDUCE_MOTION;
    public static final ForgeConfigSpec.IntValue UI_TOOLTIP_DELAY_MS;

    // preview
    public static final ForgeConfigSpec.EnumValue<PreviewQuality> PREVIEW_QUALITY;
    public static final ForgeConfigSpec.IntValue PREVIEW_MAX_BLOCKS;
    public static final ForgeConfigSpec.IntValue PREVIEW_CACHE_MB;
    public static final ForgeConfigSpec.IntValue PREVIEW_DISK_CACHE_MB;
    public static final ForgeConfigSpec.BooleanValue PREVIEW_AUTO_ROTATE;
    public static final ForgeConfigSpec.BooleanValue PREVIEW_BLOCK_ENTITIES;

    // selection
    public static final ForgeConfigSpec.IntValue SELECTION_FAR_PICK_RANGE;
    public static final ForgeConfigSpec.BooleanValue SELECTION_GRID;
    public static final ForgeConfigSpec.BooleanValue SELECTION_ALWAYS_SHOW;

    // hud
    public static final ForgeConfigSpec.BooleanValue HUD_ENABLED;
    public static final ForgeConfigSpec.EnumValue<HudAnchor> HUD_ANCHOR;
    public static final ForgeConfigSpec.EnumValue<HudHints> HUD_HINTS;

    private static final Pattern SCALE = Pattern.compile("auto|follow|[1-6]");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.push("ui");
        UI_THEME = b.comment("Interface theme: BOOK, CLASSIC, ADVANCEMENT or WORKSHOP.")
                .defineEnum("theme", UiThemeId.WORKSHOP);
        UI_DEFAULT_MODE = b.comment("Library mode on open; the last one used is remembered.")
                .defineEnum("defaultMode", UiMode.SIMPLE);
        UI_SCALE = b.comment("auto, follow (the game's GUI scale) or 1..6.")
                .define("scale", "auto", o -> o instanceof String s && SCALE.matcher(s).matches());
        UI_ACCENT = b.comment("Accent colour as #RRGGBB (WORKSHOP theme only).")
                .define("accent", "#E08A4C", o -> o instanceof String s && COLOR.matcher(s).matches());
        UI_REDUCE_MOTION = b.comment("Turn off interface animations.").define("reduceMotion", false);
        UI_TOOLTIP_DELAY_MS = b.comment("Delay before tooltips show, in milliseconds.")
                .defineInRange("tooltipDelayMs", 450, 0, 5000);
        b.pop();

        b.push("preview");
        PREVIEW_QUALITY = b.comment("HIGH = block models with AO, MEDIUM = no AO, LOW = simplified voxels.")
                .defineEnum("quality", PreviewQuality.HIGH);
        PREVIEW_MAX_BLOCKS = b.comment("Structures with more blocks than this are previewed in simplified form.")
                .defineInRange("maxBlocks", 400000, 1000, 16777216);
        PREVIEW_CACHE_MB = b.comment("In-memory cache for templates, in MB.")
                .defineInRange("cacheMB", 256, 16, 4096);
        PREVIEW_DISK_CACHE_MB = b.comment("On-disk cache for templates received from servers, in MB.")
                .defineInRange("diskCacheMB", 512, 0, 16384);
        PREVIEW_AUTO_ROTATE = b.comment("Rotate the preview slowly by itself.").define("autoRotate", true);
        PREVIEW_BLOCK_ENTITIES = b.comment("Render block entities in the preview (experimental).")
                .define("blockEntities", false);
        b.pop();

        b.push("selection");
        SELECTION_FAR_PICK_RANGE = b.comment("How far the wand can pick a point with the far-pick key.")
                .defineInRange("farPickRange", 128, 8, 4096);
        SELECTION_GRID = b.comment("Draw a grid on the faces of the selection.").define("grid", true);
        SELECTION_ALWAYS_SHOW = b.comment("Show the selection even without the wand in hand.")
                .define("alwaysShow", false);
        b.pop();

        b.push("hud");
        HUD_ENABLED = b.comment("Show the selection panel.").define("enabled", true);
        HUD_ANCHOR = b.comment("Where the panel sits on the screen.").defineEnum("anchor", HudAnchor.LEFT_MIDDLE);
        HUD_HINTS = b.comment("AUTO keeps one line of hints after you have saved three times.")
                .defineEnum("hints", HudHints.AUTO);
        b.pop();

        SPEC = b.build();
    }

    private SwClientConfig() {
    }
}
