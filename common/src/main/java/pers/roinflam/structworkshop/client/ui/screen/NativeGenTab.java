package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.terrainfit.TerrainFitClientState;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeStructureSummary;

/**
 * 结构详情的「生成」页：权重（写在第一个结构集的记录上）、群系、排除的世界、地形贴合，最后几行只读信息。
 * 生成开关在详情头上，这里不再放一份。
 */
final class NativeGenTab {
    private static final String W = "weights.";
    /** 展开的默认群系清单最多列这么多个，再多的写「等 N 个」。 */
    private static final int BIOME_LIST_MAX = 60;
    private static boolean biomesOpen;

    private final NativeDetailPanel panel;
    private final NativeClientState st = NativeClientState.get();
    private final NativeStructureSummary s;
    private final NativeParamRows rows;

    NativeGenTab(NativeDetailPanel panel, NativeStructureSummary s) {
        this.panel = panel;
        this.s = s;
        this.rows = panel.rows(new Key(NativeKind.STRUCTURE, s.id()));
    }

    void build(SwPanel p) {
        List<NativeGroups.Group> groups = new ArrayList<>();
        if (!s.sets().isEmpty()) {
            groups.add(new NativeGroups.Group("gen.weight", Names.t("native.section.weight"), this::weightRows));
        }
        groups.add(new NativeGroups.Group("gen.biomes", Names.t("native.section.biomes"), this::biomeRows));
        groups.add(new NativeGroups.Group("gen.dims", Names.t("native.section.dims"), this::dimRows));
        groups.add(new NativeGroups.Group("gen.fit", Names.t("native.section.fit"), this::fitRows));
        groups.add(new NativeGroups.Group("gen.info", Names.t("native.section.info"), this::infoRows));
        NativeGroups.add(p, groups);
    }

    @Nullable
    private NativeDetail detail() {
        return rows.detail();
    }

    // 权重

    private void weightRows(SwPanel p) {
        ResourceLocation set = s.sets().get(0);
        NativeParamRows wr = panel.rows(new Key(NativeKind.SET, set));
        String path = W + s.id();
        wr.labelAs(path, "weight").note(path, () -> share(wr, path));
        SwNumberField nf = new SwNumberField(1, 10000, 1, true, null,
                v -> wr.set(path, new JsonPrimitive((int) Math.round(v))));
        wr.onSync(() -> {
            if (!nf.isFocused()) {
                nf.setValue(weightOf(wr, path), false);
            }
        });
        p.add(wr.row(path, nf));
    }

    /** 详情里没写这个结构的权重时退回成员表里的现值，免得显示 0。 */
    private int weightOf(NativeParamRows wr, String path) {
        JsonElement v = wr.value(path);
        if (v != null && !v.isJsonNull()) {
            return NativeDetail.intOf(v, 1);
        }
        NativeDetail d = wr.detail();
        if (d != null) {
            for (NativeDetail.Member m : d.members()) {
                if (m.id().equals(s.id())) {
                    return m.current();
                }
            }
        }
        return Math.max(1, s.weight());
    }

    @Nullable
    private Component share(NativeParamRows wr, String path) {
        NativeDetail d = wr.detail();
        if (d == null || d.members().size() < 2) {
            return null;
        }
        long total = 0;
        int mine = weightOf(wr, path);
        for (NativeDetail.Member m : d.members()) {
            if (m.id().equals(s.id())) {
                total += mine;
            } else {
                JsonElement v = wr.value(W + m.id());
                total += v != null && !v.isJsonNull() ? NativeDetail.intOf(v, m.current()) : m.current();
            }
        }
        if (total <= 0) {
            return null;
        }
        return Names.t("native.gen.weight_share", d.members().size(),
                ParamRows.fmtPct(Math.round(mine * 1000.0 / total) / 10.0));
    }

    // 群系

    private void biomeRows(SwPanel p) {
        SwLabel def = p.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.SECONDARY));
        HRow moreRow = p.add(new HRow());
        SwButton more = new SwButton(Names.t("native.gen.biomes_collapse"), SwButton.Style.GHOST, () -> {
            biomesOpen = !biomesOpen;
            panel.refresh();
        }).size(SwButton.Size.SM);
        // HRow 只在加进去时量一次宽，两份文案取宽的那个，换字后不截断
        float moreW = more.preferredWidth();
        more.label(Names.t("native.gen.biomes_expand"));
        moreRow.add(more, (float) Math.ceil(Math.max(moreW, more.preferredWidth())));
        SwLabel list = p.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.HINT));
        rows.onSync(() -> {
            NativeDetail d = detail();
            if (d == null) {
                return;
            }
            String src = d.biomesDefault();
            Component srcName = src.isEmpty() ? Names.t("native.gen.biomes_listed") : Names.biome(src);
            def.text(Names.t("native.gen.biomes_default", srcName, d.biomesTotal()));
            moreRow.visible = !d.biomesExpanded().isEmpty();
            more.label(Names.t(biomesOpen ? "native.gen.biomes_collapse" : "native.gen.biomes_expand"));
            list.visible = moreRow.visible && biomesOpen;
            if (list.visible) {
                list.text(biomeList(d));
            }
        });

        p.add(rows.stringSegmented("biomes.mode", List.of("adjust", "replace"),
                v -> Names.t("native.biomes_mode." + v)));
        p.add(rows.stringChips("biomes.add", this::pickBiomes, Names::biome));
        FieldRow remove = p.add(rows.stringChips("biomes.remove", this::pickBiomes, Names::biome));
        rows.onSync(() -> remove.control().enabled(!"replace".equals(rows.stringValue("biomes.mode"))));
    }

    private Component biomeList(NativeDetail d) {
        List<String> all = d.biomesExpanded();
        List<Component> names = new ArrayList<>();
        for (int i = 0; i < Math.min(all.size(), BIOME_LIST_MAX); i++) {
            names.add(Names.biome(all.get(i)));
        }
        MutableComponent out = Component.empty();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                out.append(Names.t("native.list_sep"));
            }
            out.append(names.get(i));
        }
        int rest = Math.max(d.biomesTotal(), all.size()) - names.size();
        if (rest > 0) {
            out.append(Names.t("native.gen.biomes_more", rest));
        }
        return out;
    }

    private void pickBiomes() {
        if (!rows.canEdit()) {
            return;
        }
        BiomePickerModal.open(panel.libScreen(), rows.stringList("biomes.add"), rows.stringList("biomes.remove"),
                (inc, exc) -> {
                    rows.setStrings("biomes.add", inc);
                    rows.setStrings("biomes.remove", exc);
                });
    }

    // 世界

    private void dimRows(SwPanel p) {
        FieldRow[] holder = new FieldRow[1];
        holder[0] = p.add(rows.stringChips("dimensions.exclude", () -> pickLevel(holder[0]),
                v -> {
                    ResourceLocation rl = ResourceLocation.tryParse(v);
                    return rl == null ? Component.literal(v) : Names.dim(rl);
                }));
        rows.note("dimensions.exclude", () -> {
            NativeDetail d = detail();
            if (d != null && !d.dimExcludeAvailable()) {
                int code = d.dimExcludeReason();
                return Names.t("native.dim_unavailable",
                        Names.t("native.unavailable." + (code >= 1 && code <= 4 ? code : 0)));
            }
            return Names.t("native.gen.dims_note");
        });
        rows.onSync(() -> {
            NativeDetail d = detail();
            holder[0].control().enabled(d == null || d.dimExcludeAvailable());
        });
    }

    private void pickLevel(FieldRow anchor) {
        NativeDetail d = detail();
        if (d == null || !rows.canEdit() || !d.dimExcludeAvailable()) {
            return;
        }
        List<String> cur = rows.stringList("dimensions.exclude");
        List<MenuPopover.Item> items = new ArrayList<>();
        for (ResourceLocation lv : d.levels()) {
            String id = lv.toString();
            boolean in = cur.contains(id);
            items.add(MenuPopover.Item.of(Names.dim(lv), in ? UiIcon.CHECK : null, () -> {
                List<String> next = rows.stringList("dimensions.exclude");
                if (!next.contains(id)) {
                    next.add(id);
                    rows.setStrings("dimensions.exclude", next);
                }
            }).disabled(in, null).note(Component.literal(id)));
        }
        if (items.isEmpty()) {
            return;
        }
        panel.libScreen().showPopover(new MenuPopover(anchor.control(), 220f, items));
    }

    // 地形贴合、只读信息

    private void fitRows(SwPanel p) {
        // 值域还是 default / on / off，界面只给一个开关显示「现在补不补」；拨到和默认一样时写 default，不留单设
        BooleanConsumer pick = v -> rows.set("terrainFit",
                new JsonPrimitive(v == s.fitDefaultOn() ? "default" : v ? "on" : "off"));
        int[] seen = {-1};
        Runnable tick = () -> {
            // 总开关是 58 号包推来的，不走详情同步，变了就整页同步一次
            int ver = TerrainFitClientState.get().version();
            if (ver != seen[0]) {
                seen[0] = ver;
                panel.refresh();
            }
        };
        SwWidget control;
        BooleanConsumer show;
        if (Ui.skin() instanceof BookSkin) {
            SwCheckbox c = new SwCheckbox(Component.empty(), false, pick) {
                @Override
                public void tickSw() {
                    super.tickSw();
                    tick.run();
                }
            };
            control = c;
            show = v -> c.setValue(v, false);
        } else {
            SwToggle t = new SwToggle(Component.empty(), false, pick) {
                @Override
                public void tickSw() {
                    super.tickSw();
                    tick.run();
                }
            };
            if (ParamRows.adv()) {
                t.square(20f).stateText(true);
            }
            control = t;
            show = v -> t.setValue(v, false);
        }
        rows.note("terrainFit", () -> masterFitOff() ? Names.t("native.fit.master_off") : null);
        rows.onSync(() -> {
            String v = rows.stringValue("terrainFit");
            show.accept("on".equals(v) || !"off".equals(v) && s.fitDefaultOn());
            control.enabled(!masterFitOff());
        });
        p.add(rows.row("terrainFit", control));
    }

    private static boolean masterFitOff() {
        TerrainFitClientState.Snapshot st = TerrainFitClientState.get();
        return st.known() && !st.enabled();
    }

    private void infoRows(SwPanel p) {
        p.add(rows.info("info.type", () -> {
            NativeDetail d = detail();
            return d == null ? "" : d.type();
        }));
        p.add(rows.info("info.step", () -> {
            NativeDetail d = detail();
            return d == null ? "" : d.step().toLowerCase(Locale.ROOT);
        }));
        p.add(rows.info("info.adaptation", () -> {
            NativeDetail d = detail();
            return d == null ? "" : d.adaptation();
        }));
        p.add(rows.info("info.dimensions", () -> {
            NativeDetail d = detail();
            if (d == null) {
                return "";
            }
            List<String> ids = new ArrayList<>();
            for (ResourceLocation r : d.dimensions()) {
                ids.add(r.toString());
            }
            return String.join(", ", ids);
        }));
    }
}
