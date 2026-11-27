package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

import java.util.List;
import java.util.Map;

/**
 * 进度主题：把结构库画成一个原版进度窗口（规格 3.3）。按钮、输入框、复选、滑条都从进度界面的标题条和进度框改出来，
 * 贴图在资源重载时从原版图派生（{@link SkinTextures}），派生不了时整套用代码画同样配色的框（{@link AdvancementPaint}）。
 * 不动画，滚动按整格，字带原版阴影（窗口框上的字除外）。
 */
public final class AdvancementSkin implements UiSkin {
    public static final AdvancementSkin INSTANCE = new AdvancementSkin();

    static final int WHITE = 0xFFFFFFFF, GRAY = 0xFFAAAAAA, HINT = 0xFF707070, INPUT_TEXT = 0xFFE0E0E0,
            DISABLED = 0xFFA0A0A0, HOVER = 0xFFFFFFA0, YELLOW = 0xFFFFFF55, RED = 0xFFFF5555, GREEN = 0xFF55FF55,
            ORANGE = 0xFFFFAA00, CHROME = 0xFF404040;

    private static final Palette PALETTE = new Palette(
            0xC0101010, 0xFFC6C6C6, 0xFF7F7F7F, 0xFF212121, 0xFF2F2F2F, 0xFF212121, 0xC0101010, 0xD0101010,
            0xFF555555, 0xFFFFFFFF, 0xFF555555,
            0xFF036A96, 0xFF0489C1, 0xFF012E40, 0xFF036A96, 0xFF0489C1, 0xFFFFFFFF,
            0xFFDBA213, YELLOW, RED, RED, 0xFF036A96,
            List.of(0xFFAAAAAA, 0xFFFFFFFF, 0xFF55FF55, 0xFFFFFF55, 0xFF55FFFF, 0xFFFF88FF),
            YELLOW, RED,
            0xFF212121, 0xFF5B8731, 0xFF3E5E22, 0xFF555555,
            1f);

    private static final Metrics METRICS = new Metrics(
            20, 16, 20, 7, 20,
            20,
            20, 20, 44,
            28, 0, 0,
            26, 26, 16,
            18, 20,
            20, 30,
            18, 2,
            6, 8, 20,
            7, 8, 6,
            2, 4, 4,
            88, 18, 20,
            56,
            28,
            160, 32, 5000,
            200, 4,
            0,
            0,
            (int) AdvancementDialog.TITLE_TOP, (int) AdvancementDialog.FOOTER);

    private static final Motion MOTION = new Motion(false, 0, 0, 0, 0, 300, false, Motion.ToastMotion.SLIDE_RIGHT);

    /**
     * 规格 4.5 的原版物品图标（物品 ID），界面接图标来源时按这张表取：分类、详情页签、稀有度六档、更多菜单和详情「…」菜单、
     * 提示条、预览工具条。
     */
    public static final Map<String, String> ITEM_ICONS = Map.ofEntries(
            Map.entry("filter", "minecraft:hopper"),
            Map.entry("locate", "minecraft:compass"),
            Map.entry("menu.trash", "minecraft:bucket"),
            Map.entry("menu.import", "minecraft:structure_block"),
            Map.entry("menu.reload", "minecraft:clock"),
            Map.entry("menu.theme", "minecraft:painting"),
            Map.entry("menu.mode", "minecraft:comparator"),
            Map.entry("detail.rename", "minecraft:name_tag"),
            Map.entry("detail.duplicate", "minecraft:book"),
            Map.entry("detail.changeId", "minecraft:writable_book"),
            Map.entry("detail.move", "minecraft:chest_minecart"),
            Map.entry("detail.export", "minecraft:structure_block"),
            Map.entry("detail.delete", "minecraft:barrier"),
            Map.entry("detail.update", "structworkshop:selection_wand"),
            Map.entry("rarity.0", "minecraft:iron_nugget"),
            Map.entry("rarity.1", "minecraft:iron_ingot"),
            Map.entry("rarity.2", "minecraft:gold_ingot"),
            Map.entry("rarity.3", "minecraft:emerald"),
            Map.entry("rarity.4", "minecraft:diamond"),
            Map.entry("rarity.5", "minecraft:nether_star"),
            Map.entry("category.all", "minecraft:filled_map"),
            Map.entry("category.house", "minecraft:oak_door"),
            Map.entry("category.ruin", "minecraft:brush"),
            Map.entry("category.dungeon", "minecraft:iron_pickaxe"),
            Map.entry("category.tower", "minecraft:spyglass"),
            Map.entry("category.decor", "minecraft:flower_pot"),
            Map.entry("category.custom", "minecraft:paper"),
            Map.entry("category.none", "minecraft:map"),
            Map.entry("page.overview", "minecraft:knowledge_book"),
            Map.entry("page.gen", "minecraft:oak_sapling"),
            Map.entry("page.containers", "minecraft:chest"),
            Map.entry("page.spread", "minecraft:map"),
            Map.entry("page.position", "minecraft:compass"),
            Map.entry("page.placing", "minecraft:scaffolding"),
            Map.entry("page.advanced", "minecraft:comparator"),
            Map.entry("preview.rotate", "minecraft:recovery_compass"),
            Map.entry("preview.view", "minecraft:spyglass"),
            Map.entry("preview.layers", "minecraft:smooth_stone_slab"),
            Map.entry("preview.ground", "minecraft:grass_block"),
            Map.entry("preview.grid", "minecraft:map"),
            Map.entry("preview.select", "minecraft:wooden_axe"),
            Map.entry("preview.fullscreen", "minecraft:item_frame"),
            // 原型没有这两样工具：方块实体用箱子，复位视角用钟
            Map.entry("preview.blockEntities", "minecraft:chest"),
            Map.entry("preview.reset", "minecraft:clock"),
            Map.entry("toast.saved", "minecraft:structure_block"),
            Map.entry("toast.deleted", "minecraft:barrier"),
            Map.entry("toast.category", "minecraft:name_tag"),
            Map.entry("toast.denied", "minecraft:writable_book"));

    private AdvancementSkin() {
    }

    @Override
    public UiThemeId id() {
        return UiThemeId.ADVANCEMENT;
    }

    @Override
    public Palette palette() {
        return PALETTE;
    }

    @Override
    public Metrics metrics() {
        return METRICS;
    }

    @Override
    public Motion motion() {
        return MOTION;
    }

    @Override
    public LayoutStrategy libraryLayout() {
        return AdvancementLayout.INSTANCE;
    }

    @Override
    public DialogStrategy dialogLayout() {
        return AdvancementDialog.INSTANCE;
    }

    @Override
    public Decor decor() {
        return Decor.NONE;
    }

    /**
     * 窗口框上的字（窗口标题、底部状态字）是 #404040 不带阴影；别处的字带原版阴影（字色 × 0.25，由 Font 自己算）。
     * 按钮上的字白色、禁用 #A0A0A0；提示框第一行白、其余灰；提示条标题黄。
     */
    @Override
    public TextStyle text(Tone tone, Surface on) {
        if (on == Surface.CHROME) {
            return TextStyle.plain(CHROME);
        }
        if (on == Surface.TOAST && tone == Tone.TITLE) {
            return TextStyle.shadowed(YELLOW);
        }
        if (on == Surface.TOOLTIP && (tone == Tone.SECONDARY || tone == Tone.HINT)) {
            return TextStyle.shadowed(GRAY);
        }
        int c = switch (tone) {
            case PRIMARY, TITLE, SELECTED, ON_ACCENT, ON_DANGER, LINK, LINK_PRESSED -> WHITE;
            case SECONDARY -> GRAY;
            case HINT -> HINT;
            case VALUE -> INPUT_TEXT;
            case DISABLED, SELECTED_DISABLED -> DISABLED;
            case LINK_HOVER -> HOVER;
            case ACCENT -> ORANGE;
            case DANGER, DANGER_SOFT -> RED;
            case WARNING -> YELLOW;
            case SUCCESS -> GREEN;
        };
        return TextStyle.shadowed(c);
    }

    @Override
    public boolean sectionBars() {
        return true;
    }

    /** 原型的滚动条：6 宽黑槽常显，灰滑块，内容让出 8。 */
    @Override
    public float fixedScrollbar() {
        return 6f;
    }

    /** 状态字在凹槽下面那条窗口框上，和窗口标题同色，不画分隔线。 */
    @Override
    public int footerText() {
        return CHROME;
    }

    @Override
    public int footerRule() {
        return 0;
    }

    /** 原版风：所有字级都是一个字体像素合 s 个物理像素，标题不放大。 */
    @Override
    public int textScale(TextRole role, int s) {
        return s;
    }

    /** 分类和详情页签是贴在窗口两边的 tabs.png 标签。 */
    @Override
    public TabColumn tabColumn() {
        return AdvancementTabs.INSTANCE;
    }

    /** 按钮悬停 #FFFFA0、禁用 #A0A0A0、选中白字，都由控件按状态取。 */
    @Override
    public boolean stateText() {
        return true;
    }

    /** 只传颜色的字：窗口框上的深灰字不带影，别的（都写在凹槽、暗条、提示框上）照原版带影。 */
    @Override
    public boolean shadowColorOnly(int argb) {
        return (argb & 0xFFFFFF) != (CHROME & 0xFFFFFF);
    }

    /** 稀有度六档是一排 26 的进度框，隔 4（notes §4「稀有度」）。 */
    @Override
    public float stepCell() {
        return AdvancementPaint.STRUCT_ROW_H;
    }

    @Override
    public float stepGap() {
        return 4f;
    }

    @Override
    public void paintStep(UiBatch b, int i, PartState st, float x, float y, float size) {
        AdvancementPaint.rarityStep(b, i, st, x, y);
    }

    @Override
    public boolean icon(UiBatch b, pers.roinflam.structworkshop.client.ui.kit.UiIcon icon, float x, float y,
                        float size, int argb) {
        return AdvancementPaint.icon(b, icon, x, y, size);
    }

    @Override
    public void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        AdvancementPaint.paint(b, part, v, st, x, y, w, h);
    }

    @Override
    public void paintFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        AdvancementPaint.focus(b, part, x, y, w, h);
    }
}
