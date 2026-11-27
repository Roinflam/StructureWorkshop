package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/** 结构集「分布」页的各行，绑一个结构集的参数行。 */
final class NativeSpreadRows {
    static final String FOLLOW = "follow", NONE = "none", CUSTOM = "custom";
    private static final double[] SPACING_SNAPS = {12, 20, 32, 48, 80, 128};
    private static final String[] DICE = {"#######", "#.....#", "#.#...#", "#..#..#", "#...#.#", "#.....#", "#######"};

    private final NativeParamRows rows;

    NativeSpreadRows(NativeParamRows rows) {
        this.rows = rows;
    }

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    private static Component chunks() {
        return Names.t("pro.unit.chunks");
    }

    void spacing(SwPanel p, boolean scaled) {
        if (scaled) {
            rows.note("spacing", () -> actual(true));
        }
        p.add(rows.intSlider("spacing", 1, 4096, SwSlider.Scale.LOG, SPACING_SNAPS, chunks()));
    }

    void separation(SwPanel p, boolean scaled) {
        if (scaled) {
            rows.note("separation", () -> actual(false));
        }
        p.add(rows.intNumber("separation", 0, 4095, chunks()));
    }

    void plainInt(SwPanel p, String path, int min, int max, @Nullable Component unit) {
        p.add(rows.intNumber(path, min, max, unit));
    }

    void frequency(SwPanel p) {
        rows.note("frequency", () -> {
            NativeDetail d = rows.detail();
            double f = rows.doubleValue("frequency");
            if (d == null || !"legacy_type_1".equals(d.frequencyMethod()) || f <= 0 || f >= 1) {
                return null;
            }
            return Names.t("native.spread.legacy_every", Math.round(1.0 / f));
        });
        p.add(rows.percentSlider("frequency", 0.1, new double[] {25, 50, 100}));
    }

    void spread(SwPanel p) {
        p.add(rows.stringSegmented("spread", List.of("linear", "triangular"), v -> Names.t("native.spread." + v)));
    }

    void salt(SwPanel p) {
        FieldRow row = rows.intNumber("salt", 0, Integer.MAX_VALUE, null);
        Runnable reroll = () -> rows.set("salt", new JsonPrimitive(ThreadLocalRandom.current().nextInt(0,
                Integer.MAX_VALUE)));
        if (book()) {
            // 图册：骰子是 7×7 的小图，跟在数字横线后面，和自存结构的分布页一样
            Paint dice = Paint.fixed(7f, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    int c = Ui.text(!rows.canEdit() ? Tone.DISABLED : hov ? Tone.LINK_HOVER : Tone.LINK);
                    for (int r = 0; r < DICE.length; r++) {
                        for (int k = 0; k < DICE[r].length(); k++) {
                            if (DICE[r].charAt(k) == '#') {
                                b.quad(x + k, y + r, x + k + 1f, y + r + 1f, c);
                            }
                        }
                    }
                }
            }).onClick(reroll);
            dice.tooltip(SwTooltip.of(Names.t("pro.salt.reroll")));
            p.add(row.after(dice, 7f, 7f, 3f));
            return;
        }
        SwIconButton dice = new SwIconButton(UiIcon.DICE, Names.t("pro.salt.reroll"), reroll);
        rows.onSync(() -> dice.enabled(rows.canEdit()));
        if (ParamRows.adv()) {
            p.add(row.after(dice, 20f, 20f, 0f));
            return;
        }
        // 详情列窄时这行是上下排，HRow 按整行居中会把骰子放到标签和数字框中间，这里对齐到数字框
        HRow r = new HRow() {
            @Override
            protected void layout() {
                super.layout();
                SwWidget c = row.control();
                dice.bounds(dice.fx(), (float) Math.floor(c.fy() + (c.fh() - dice.fh()) / 2f), dice.fw(), dice.fh());
            }
        }.gap(UiTheme.S2);
        r.add(row, -1f);
        r.add(dice);
        p.add(r);
    }

    /** 「统一倍率」三选一：跟随（不写）、不受影响（1）、单设（别的数，另起一行填）。 */
    void scale(SwPanel p) {
        float global = NativeClientState.get().global().scale();
        List<SwDropdown.Option<String>> opts = List.of(
                SwDropdown.Option.of(FOLLOW, Names.t("native.scale.follow", fmtScale(global))),
                SwDropdown.Option.of(NONE, Names.t("native.scale.none")),
                SwDropdown.Option.of(CUSTOM, Names.t("native.scale.custom")));
        SwSegmented<String> seg = new SwSegmented<>(opts, null, v -> {
            if (v == null || !rows.canEdit()) {
                return;
            }
            switch (v) {
                case FOLLOW -> rows.reset("scale");
                case NONE -> rows.set("scale", new JsonPrimitive(1.0));
                default -> {
                    if (!CUSTOM.equals(mode())) {
                        rows.set("scale", new JsonPrimitive(global != 1f ? global : 2.0));
                    }
                }
            }
        });
        seg.fitContent(book()).separate(ParamRows.adv()).wrap(ParamRows.adv());
        p.add(rows.row("scale", seg));
        rows.onSync(() -> seg.setValue(mode(), false));

        SwNumberField nf = new SwNumberField(0.25, 8, 0.05, false, Component.literal("×"),
                v -> rows.set("scale", new JsonPrimitive(ParamRows.roundTo(v, 2))));
        FieldRow custom = p.add(rows.plainRow("scale_custom", nf));
        rows.onSync(() -> {
            custom.visible = CUSTOM.equals(mode());
            if (!nf.isFocused()) {
                nf.setValue(rows.doubleValue("scale"), false);
            }
        });
    }

    String mode() {
        JsonElement v = rows.value("scale");
        if (v == null || v.isJsonNull()) {
            return FOLLOW;
        }
        return Math.abs(NativeDetail.floatOf(v, 1f) - 1f) < 1e-4f ? NONE : CUSTOM;
    }

    /** 现在这个集实际乘的倍率：草稿里单设了用它，没动过用服务端算好的，改回跟随的按统一倍率估。 */
    double factor() {
        NativeDetail d = rows.detail();
        if (d == null) {
            return 1.0;
        }
        JsonElement v = rows.value("scale");
        if (v != null && !v.isJsonNull()) {
            return NativeDetail.floatOf(v, 1f);
        }
        if (!d.overridden("scale")) {
            return d.scale();
        }
        return d.scaleApplies() ? NativeClientState.get().global().scale() : 1.0;
    }

    /** 和服务端一样：S' = clamp(round(S×k), 1, 4096)，P' = clamp(round(P×k), 0, S'−1)。 */
    @Nullable
    private Component actual(boolean spacing) {
        double k = factor();
        if (Math.abs(k - 1.0) < 1e-4) {
            return null;
        }
        int s = Math.max(1, Math.min(4096, (int) Math.round(rows.intValue("spacing") * k)));
        if (spacing) {
            return Names.t("native.spread.actual", fmtScale(k), s);
        }
        int sep = Math.max(0, Math.min(s - 1, (int) Math.round(rows.intValue("separation") * k)));
        return Names.t("native.spread.actual", fmtScale(k), sep);
    }

    static String fmtScale(double k) {
        return String.format(Locale.ROOT, "%.2f", k);
    }

    /** 摆放整段 JSON：解析失败时框下写原因，草稿不动。 */
    void placementJson(SwPanel p) {
        SwLabel err = new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.DANGER);
        err.visible = false;
        p.add(rows.jsonArea("placement", 4, 12, e -> {
            err.visible = e != null;
            if (e != null) {
                err.text(Names.t("native.spread.json_error", e));
            }
        }));
        p.add(err);
    }

    static SwWidget hint(Component text) {
        return new SwLabel(text).role(TextRole.CAPTION).color(Tone.HINT);
    }
}
