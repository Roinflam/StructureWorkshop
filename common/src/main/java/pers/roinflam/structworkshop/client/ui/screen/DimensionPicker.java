package pers.roinflam.structworkshop.client.ui.screen;

import pers.roinflam.structworkshop.client.ui.theme.Tone;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.CardGrid;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.platform.Platform;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 维度选择器（设计 10.3）：数据取 {@code ClientPacketListener.levels()}，原版三个固定译名，别的试
 * {@code dimension.<ns>.<path>} 翻译，没有就显示 ID + 模组名；最后一张「自定义维度 ID…」，格式不对不收，
 * 服务端没有这个维度只在校验里警告。顶部「包含 | 排除」决定这次点选进哪边。
 */
final class DimensionPicker extends SwModal {
    private final Set<ResourceLocation> include;
    private final Set<ResourceLocation> exclude;
    private final BiConsumer<List<ResourceLocation>, List<ResourceLocation>> onDone;
    private final Set<ResourceLocation> known = new LinkedHashSet<>();
    private boolean excludeMode;
    private CardGrid<ResourceLocation> grid;
    private SwLabel summary;

    private DimensionPicker(List<ResourceLocation> include, List<ResourceLocation> exclude, boolean excludeMode,
                            BiConsumer<List<ResourceLocation>, List<ResourceLocation>> onDone) {
        super(Names.t("dim.title"), 420f);
        this.include = new LinkedHashSet<>(include);
        this.exclude = new LinkedHashSet<>(exclude);
        this.excludeMode = excludeMode;
        this.onDone = onDone;
    }

    static void open(SwScreen parent, List<ResourceLocation> include, List<ResourceLocation> exclude,
                     BiConsumer<List<ResourceLocation>, List<ResourceLocation>> onDone, boolean excludeMode) {
        parent.pushModal(new DimensionPicker(include, exclude, excludeMode, onDone));
    }

    static List<ResourceLocation> knownDimensions() {
        Set<ResourceLocation> out = new LinkedHashSet<>(List.of(SimpleGenTab.OVERWORLD, SimpleGenTab.NETHER,
                SimpleGenTab.END));
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c != null) {
            for (ResourceKey<Level> k : c.levels()) {
                out.add(k.location());
            }
        }
        return new ArrayList<>(out);
    }

    /** 维度显示名；没有翻译时后面跟模组名。 */
    static Component label(ResourceLocation id) {
        Component name = Names.dim(id);
        if (!"minecraft".equals(id.getNamespace()) && name.getString().equals(id.toString())) {
            String mod = Platform.get().modDisplayName(id.getNamespace()).orElse(id.getNamespace());
            return Component.literal(id.toString()).append(Component.literal(" · " + mod));
        }
        return name;
    }

    @Override
    protected void buildBody(SwPanel body) {
        known.addAll(knownDimensions());
        known.addAll(include);
        known.addAll(exclude);
        SwSegmented<Boolean> mode = new SwSegmented<>(List.of(
                SwDropdown.Option.of(false, Names.t("dim.include")),
                SwDropdown.Option.of(true, Names.t("dim.exclude"))), excludeMode, v -> {
            excludeMode = v != null && v;
            refresh();
        });
        mode.fitContent(true);
        if (book()) {
            buildBook(body, mode);
            return;
        }
        body.gap(UiTheme.S4);
        body.add(mode);
        body.add(new SwLabel(Names.t("dim.hint")).role(TextRole.CAPTION).color(Tone.HINT).maxLines(2));
        grid = body.add(new CardGrid<>(this::toggle, this::toggleOther).minCardWidth(120f).cardHeight(26f));
        summary = body.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.SECONDARY)
                .maxLines(2));
        refresh();
    }

    // ================================================================ 图册

    /**
     * 图册照原型排：一行 16 是「包含 / 排除」圈字 + 右边褪色墨的说明，隔 2 一行一个维度（高 12：方框三态 + 名字），
     * 下面一行汇总。左键按上面的模式选，右键放进另一边。
     */
    private static final float BOOK_HEAD_H = 16f, BOOK_ROW = 12f, BOOK_LINE = 10f, BOOK_BOX_W = 11f,
            BOOK_LIST_MIN = 60f;

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    private void buildBook(SwPanel body, SwSegmented<Boolean> mode) {
        body.gap(0f);
        HRow head = body.add(TestPlaceCard.line(BOOK_HEAD_H));
        head.add(mode, mode.preferredWidth());
        head.add(Paint.fixed(BOOK_HEAD_H, (g, x, y, w, h, mx, my, hov) -> {
            Component t = Names.t("dim.hint");
            try (UiBatch b = UiBatch.begin(g)) {
                // 原型这一行在滚动区外面，右边比正文区多出滚动条那 6
                float right = x + w + 6f;
                float tw = Math.min(w, UiText.width(t, TextRole.BODY));
                b.textEllipsized(t, (float) Math.floor(right - tw), (float) Math.floor(y) + 4f, tw, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
        }), 0f);
        body.add(Paint.fixed(2f, (g, x, y, w, h, mx, my, hov) -> {
        }));
        // 原型的列表区至少 60 高，下面再空 6（收高时留的 4 + 2）；汇总字在它下面 5，书底离字顶 9.5
        body.add(new Paint(w -> Math.max(BOOK_LIST_MIN, known.size() * BOOK_ROW) + 6f, this::paintBookRows) {
            @Override
            protected boolean clickable() {
                return true;
            }

            @Override
            protected boolean onMouseDown(double mx, double my, int button) {
                if (button == 1) {
                    ResourceLocation id = rowAt(fy(), my);
                    if (id != null) {
                        toggleOther(id);
                    }
                    return true;
                }
                return super.onMouseDown(mx, my, button);
            }

            @Override
            public void onClick(double mx, double my) {
                ResourceLocation id = rowAt(fy(), my);
                if (id != null) {
                    toggle(id);
                }
            }
        });
        body.add(new Paint(w -> BOOK_LINE, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(summaryText(), (float) Math.floor(x), (float) Math.floor(y) + 5f, w, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
        }));
    }

    @Nullable
    private ResourceLocation rowAt(float y0, double my) {
        int i = (int) Math.floor((my - y0) / BOOK_ROW);
        if (i < 0 || i >= known.size()) {
            return null;
        }
        return new ArrayList<>(known).get(i);
    }

    /** 方框在行顶下 1，名字紧跟方框（11 宽里已留出勾尖），字在行顶下 2；排除的名字褪色墨加一道红线。 */
    private void paintBookRows(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float ry = (float) Math.floor(y);
            for (ResourceLocation id : known) {
                boolean in = include.contains(id);
                boolean ex = exclude.contains(id);
                boolean over = hov && my >= ry && my < ry + BOOK_ROW;
                Ui.paint(b, Part.CHECKBOX, PartState.of(over ? 1f : 0f, 0f, false, false, in).withExcluded(ex), x0,
                        ry + 1f, BOOK_BOX_W, 10f);
                Component name = label(id);
                float tx = x0 + BOOK_BOX_W;
                float room = w - BOOK_BOX_W - 2f;
                b.textEllipsized(name, tx, ry + 2f, room, TextRole.BODY, Ui.text(ex ? Tone.SECONDARY : Tone.PRIMARY));
                if (ex) {
                    float tw = Math.min(room, UiText.width(name, TextRole.BODY));
                    b.quad(tx, ry + 6f, (float) Math.ceil(tx + tw), ry + 7f, Ui.text(Tone.DANGER));
                }
                ry += BOOK_ROW;
            }
        }
    }

    private Component summaryText() {
        if (include.isEmpty() && exclude.isEmpty()) {
            return Names.t("dim.summary_all");
        }
        List<Component> in = new ArrayList<>();
        include.forEach(i -> in.add(Names.dim(i)));
        List<Component> ex = new ArrayList<>();
        exclude.forEach(i -> ex.add(Names.dim(i)));
        return Names.t("dim.summary", in.isEmpty() ? Names.t("dim.summary_any") : Names.joined(in, 4),
                ex.isEmpty() ? Names.t("dim.summary_none") : Names.joined(ex, 4));
    }

    private void toggle(ResourceLocation id) {
        if ("structworkshop".equals(id.getNamespace()) && "<custom>".equals(id.getPath())) {
            return;
        }
        Set<ResourceLocation> side = excludeMode ? exclude : include;
        Set<ResourceLocation> other = excludeMode ? include : exclude;
        if (!side.remove(id)) {
            side.add(id);
            other.remove(id);
        }
        refresh();
    }

    private void toggleOther(ResourceLocation id) {
        excludeMode = !excludeMode;
        toggle(id);
        excludeMode = !excludeMode;
        refresh();
    }

    private void refresh() {
        if (grid == null || summary == null) {
            return;
        }
        List<CardGrid.Item<ResourceLocation>> items = new ArrayList<>();
        for (ResourceLocation id : known) {
            CardGrid.State st = include.contains(id) ? CardGrid.State.SELECTED : exclude.contains(id)
                    ? CardGrid.State.EXCLUDED : CardGrid.State.NORMAL;
            items.add(CardGrid.Item.cube(id, label(id), st, WorldColors.dimension(id), -1));
        }
        grid.setItems(items);
        summary.text(summaryText());
    }

    private void addCustom() {
        SwScreen s = screen();
        if (s == null) {
            return;
        }
        TextPromptModal.open(s, Names.t("dim.custom"), Names.t("dim.custom_label"), "", Names.t("dim.custom_note"),
                List.of(), v -> validId(v) ? null : Names.t("dim.bad_id"), v -> {
                    ResourceLocation rl = ResourceLocation.tryParse(v.trim());
                    if (rl != null) {
                        known.add(rl);
                        (excludeMode ? exclude : include).add(rl);
                        (excludeMode ? include : exclude).remove(rl);
                        refresh();
                    }
                });
    }

    /** 自定义维度 ID 必须写成 ns:path。 */
    static boolean validId(String v) {
        String s = v.trim();
        return s.indexOf(':') > 0 && !s.endsWith(":") && ResourceLocation.tryParse(s) != null;
    }

    @Override
    protected List<SwButton> buildButtons() {
        return List.of(
                new SwButton(Names.t("dim.custom"), SwButton.Style.GHOST, this::addCustom).icon(UiIcon.PLUS),
                new SwButton(Names.t("confirm.cancel"), SwButton.Style.SECONDARY, this::close),
                new SwButton(Names.t("confirm.ok"), SwButton.Style.PRIMARY, this::done));
    }

    @Override
    protected Component context() {
        return BiomePickerModal.contextLine(screen(),
                Names.t(excludeMode ? "dim.context.exclude" : "dim.context.include"));
    }

    @Override
    protected boolean onEnter() {
        done();
        return true;
    }

    private void done() {
        close();
        onDone.accept(new ArrayList<>(include), new ArrayList<>(exclude));
    }
}
