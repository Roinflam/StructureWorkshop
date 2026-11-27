package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ToastKind;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;

/**
 * 专业页「分布」（设计 10.2）：分布方式；网格的边长、间隔、概率、格内分布、种子、优先级、权重；
 * 固定坐标列表 / 环形三项和「在当前世界重新选址」；离出生点距离；远离结构集；底部估算卡片。
 */
final class SpreadTab extends DetailTab {
    private EstimateCard estimate;
    private BookEstimate bookEstimate;

    SpreadTab(EditHost host) {
        super(host);
    }

    @Override
    boolean owns(String path) {
        return path.startsWith("placement.");
    }

    @Override
    String structureKey(StructureEntry e) {
        return e.placement().mode().name();
    }

    @Override
    void build(SwPanel panel, StructureEntry e) {
        // 图册：估算块和上面的组之间不要外层面板的行距，小标题自己留了上空
        boolean book = Ui.skin() instanceof BookSkin;
        SwPanel col = book ? panel.add(new SwPanel().gap(0f).padding(0f)) : panel;
        addGroups(col, e, List.of(
                group("mode", body -> body.add(rows.enumSegmented("placement.mode", PlacementMode.values()))),
                group("grid", this::gridRows).when(x -> x.placement().mode() == PlacementMode.GRID),
                group("fixed", this::fixedRows).when(x -> x.placement().mode() == PlacementMode.FIXED),
                group("rings", this::ringRows).when(x -> x.placement().mode() != PlacementMode.GRID
                        && x.placement().mode() != PlacementMode.FIXED),
                group("spawn", this::spawnRows),
                group("avoid", this::avoidRows)));

        if (book) {
            bookEstimate = col.add(new BookEstimate(host));
        } else {
            estimate = panel.add(new EstimateCard(host));
        }
    }

    /** 分布页的组都不能折叠，键是「spread.组」，标题是 pro.section.组。 */
    private static SettingGroup group(String key, Consumer<SwPanel> rows) {
        return SettingGroup.of("spread." + key, Names.t("pro.section." + key), rows);
    }

    private void gridRows(SwPanel panel) {
        panel.add(rows.intSlider("placement.spacing", 2, 4096, SwSlider.Scale.LOG,
                new double[] {12, 20, 32, 48, 80, 128}, Names.t("pro.unit.chunks")));
        panel.add(rows.intNumber("placement.separation", 0, 4095, Names.t("pro.unit.chunks")));
        panel.add(rows.percentSlider("placement.chance", 0.1, new double[] {25, 50, 100}));
        panel.add(rows.enumSegmented("placement.spread", RandomSpreadType.values()));
        panel.add(seedRow());
        panel.add(rows.intNumber("placement.priority", -100, 100, null));
        panel.add(rows.intNumber("placement.weight", 1, 1000, null));
        panel.add(new pers.roinflam.structworkshop.client.ui.screen.widget.Paint(w -> {
            StructureEntry x = host.working();
            if (x == null) {
                return 1f;
            }
            int n = pers.roinflam.structworkshop.client.ui.kit.UiText.wrap(SummaryText.estimateLine(x), w,
                    TextRole.CAPTION).size();
            return n * (ParamRows.adv() ? 10f : pers.roinflam.structworkshop.client.ui.kit.UiText.lineHeight(
                    TextRole.CAPTION));
        }, (g, x, y, w, h, mx, my, hov) -> {
            StructureEntry en = host.working();
            if (en == null) {
                return;
            }
            try (var b = pers.roinflam.structworkshop.client.ui.kit.UiBatch.begin(g)) {
                if (ParamRows.adv()) {
                    // 进度主题照原型：行距 10，字在行里下移 1
                    float ly = (float) Math.floor(y) + 1f;
                    for (var l : pers.roinflam.structworkshop.client.ui.kit.UiText.wrap(SummaryText.estimateLine(en),
                            w, TextRole.CAPTION)) {
                        b.text(l, (float) Math.floor(x), ly, TextRole.CAPTION, Ui.text(Tone.SECONDARY));
                        ly += 10f;
                    }
                    return;
                }
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.lines(pers.roinflam.structworkshop.client.ui.kit.UiText.wrap(SummaryText.estimateLine(en), w,
                        TextRole.CAPTION), x, y, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
            }
        }));
    }

    private void fixedRows(SwPanel panel) {
        ListEditor fixed = new ListEditor(host, "placement.fixed", 64, this::newFixedPoint, this::fixedRow,
                Names.t("pro.fixed.empty"));
        fixed.extra(new SwButton(Names.t("pro.fixed.here"), SwButton.Style.GHOST, () -> {
            JsonObject o = newFixedPoint();
            fixed.addItem(o);
        }).icon(UiIcon.LOCATE).size(SwButton.Size.SM));
        panel.add(rows.row("placement.fixed", fixed));
        rows.onSync(fixed::sync);
        panel.add(relocateButton());
    }

    private void ringRows(SwPanel panel) {
        panel.add(rows.intNumber("placement.rings.count", 1, 128, null));
        panel.add(rows.intNumber("placement.rings.distance", 1, 1024, Names.t("pro.unit.chunks")));
        panel.add(rows.intNumber("placement.rings.spread", 1, 64, null));
        panel.add(relocateButton());
    }

    private void spawnRows(SwPanel panel) {
        panel.add(rows.intNumber("placement.minSpawnDistance", 0, 1_000_000, Names.t("pro.unit.blocks")));
        panel.add(rows.intNumber("placement.maxSpawnDistance", 0, 1_000_000, Names.t("pro.unit.blocks")));
    }

    private void avoidRows(SwPanel panel) {
        ListEditor avoid = new ListEditor(host, "placement.avoid", 16, () -> {
            JsonObject o = new JsonObject();
            o.addProperty("set", "minecraft:villages");
            o.addProperty("chunks", 8);
            return o;
        }, this::avoidRow, Names.t("pro.avoid.empty"));
        panel.add(rows.row("placement.avoid", avoid));
        rows.onSync(avoid::sync);
        panel.add(rows.intNumber("placement.avoidAll", 0, 8, Names.t("pro.unit.chunks")));
        panel.add(rows.intNumber("placement.avoidOwn", 0, 16, Names.t("pro.unit.chunks")));
    }

    @Override
    void close() {
        if (bookEstimate != null) {
            bookEstimate.close();
        }
        if (estimate != null) {
            estimate.close();
        }
    }

    // ================================================================ 种子

    private static final String[] DICE = {"#######", "#.....#", "#.#...#", "#..#..#", "#...#.#", "#.....#", "#######"};

    private SwWidget seedRow() {
        if (Ui.skin() instanceof BookSkin) {
            // 图册：骰子是 7×7 的蓝色小图，跟在数字横线后面隔 4
            FieldRow row = rows.intNumber("placement.salt", 0, Integer.MAX_VALUE, null);
            Paint dice = Paint.fixed(7f, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    int c = Ui.text(!host.canEdit() ? Tone.DISABLED : hov ? Tone.LINK_HOVER : Tone.LINK);
                    for (int r = 0; r < DICE.length; r++) {
                        for (int k = 0; k < DICE[r].length(); k++) {
                            if (DICE[r].charAt(k) == '#') {
                                b.quad(x + k, y + r, x + k + 1f, y + r + 1f, c);
                            }
                        }
                    }
                }
            }).onClick(() -> {
                if (host.canEdit()) {
                    host.set("placement.salt", new JsonPrimitive(ThreadLocalRandom.current().nextInt(0,
                            Integer.MAX_VALUE)));
                }
            });
            dice.tooltip(SwTooltip.of(Names.t("pro.salt.reroll")));
            return row.after(dice, 7f, 7f, 3f);
        }
        var row = rows.intNumber("placement.salt", 0, Integer.MAX_VALUE, null);
        SwIconButton dice = new SwIconButton(UiIcon.DICE, Names.t("pro.salt.reroll"),
                () -> host.set("placement.salt", new JsonPrimitive(ThreadLocalRandom.current().nextInt(0, Integer.MAX_VALUE))));
        rows.onSync(() -> dice.enabled(host.canEdit()));
        if (ParamRows.adv()) {
            // 进度主题：20 见方的骰子钮跟在数字框后面隔 4，恢复默认仍在行尾那一列
            return row.after(dice, 20f, 20f, 0f);
        }
        HRow r = new HRow().gap(UiTheme.S2);
        r.add(row, -1f);
        r.add(dice);
        return r;
    }

    // ================================================================ 固定坐标

    private JsonObject newFixedPoint() {
        Minecraft mc = Minecraft.getInstance();
        JsonObject o = new JsonObject();
        if (mc.player != null) {
            o.addProperty("dim", mc.player.level().dimension().location().toString());
            o.addProperty("x", mc.player.getBlockX());
            o.addProperty("z", mc.player.getBlockZ());
        } else {
            o.addProperty("dim", "minecraft:overworld");
            o.addProperty("x", 0);
            o.addProperty("z", 0);
        }
        return o;
    }

    static List<SwDropdown.Option<String>> dimOptions(String current) {
        List<SwDropdown.Option<String>> out = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c != null) {
            for (ResourceKey<Level> k : c.levels()) {
                ids.add(k.location().toString());
            }
        }
        for (String s : List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end")) {
            if (!ids.contains(s)) {
                ids.add(s);
            }
        }
        if (!current.isEmpty() && !ids.contains(current)) {
            ids.add(current);
        }
        for (String s : ids) {
            ResourceLocation rl = ResourceLocation.tryParse(s);
            out.add(SwDropdown.Option.of(s, rl == null ? Component.literal(s) : Names.dim(rl)));
        }
        return out;
    }

    private Runnable fixedRow(HRow row, int index, java.util.function.Supplier<JsonObject> item,
                              ListEditor.ItemSetter set) {
        SwDropdown<String> dim = row.add(new SwDropdown<>(dimOptions(""), null, v -> {
            if (v != null) {
                set.set("dim", new JsonPrimitive(v));
            }
        }), -1.4f);
        SwNumberField x = row.add(new SwNumberField(-30_000_000, 30_000_000, 1, true, Component.literal("x"),
                v -> set.set("x", new JsonPrimitive((int) Math.round(v)))), -1f);
        SwNumberField z = row.add(new SwNumberField(-30_000_000, 30_000_000, 1, true, Component.literal("z"),
                v -> set.set("z", new JsonPrimitive((int) Math.round(v)))), -1f);
        return () -> {
            JsonObject o = item.get();
            String d = o.has("dim") ? o.get("dim").getAsString() : "";
            dim.setOptions(dimOptions(d));
            dim.setValue(d, false);
            if (!x.isFocused() && o.has("x")) {
                x.setValue(o.get("x").getAsDouble(), false);
            }
            if (!z.isFocused() && o.has("z")) {
                z.setValue(o.get("z").getAsDouble(), false);
            }
        };
    }

    private SwButton relocateButton() {
        SwButton b = new SwButton(Names.t("pro.relocate"), SwButton.Style.SECONDARY, () -> {
            StructureEntry e = host.working();
            if (e == null) {
                return;
            }
            ConfirmModal.open(host.screen(), Names.t("pro.relocate"), Names.t("pro.relocate_body"),
                    Names.t("pro.relocate_confirm"), false, null,
                    checked -> host.screen().entryAction(EntryAction.RELOCATE_FIXED, List.of(e.id()), "", null));
        }).icon(UiIcon.REFRESH).size(SwButton.Size.SM);
        b.tooltip(DetailPanel.tip(Names.t("pro.relocate_tip")));
        rows.onSync(() -> b.enabled(host.canEdit()));
        return b;
    }

    // ================================================================ 远离结构集

    private Runnable avoidRow(HRow row, int index, java.util.function.Supplier<JsonObject> item,
                              ListEditor.ItemSetter set) {
        SwButton pick = row.add(new SwButton(Component.empty(), SwButton.Style.SECONDARY, () -> {
            JsonObject o = item.get();
            StructureSetPicker.open(host.screen(), o.has("set") ? o.get("set").getAsString() : "",
                    Names.t("picker.context.avoid", index + 1), v -> set.set("set", new JsonPrimitive(v.toString())));
        }).icon(UiIcon.TAG).size(SwButton.Size.SM), -2f);
        SwNumberField chunks = row.add(new SwNumberField(1, 16, 1, true, Names.t("pro.unit.chunks"),
                v -> set.set("chunks", new JsonPrimitive((int) Math.round(v)))), -1f);
        return () -> {
            JsonObject o = item.get();
            pick.label(Component.literal(o.has("set") ? o.get("set").getAsString() : "?"));
            pick.enabled(host.canEdit());
            if (!chunks.isFocused() && o.has("chunks")) {
                chunks.setValue(o.get("chunks").getAsDouble(), false);
            }
        };
    }

    static void toastNoPermission(StructureLibraryScreen s) {
        s.toasts().show(ToastKind.WARN, Names.t("library.need_edit"));
    }
}
