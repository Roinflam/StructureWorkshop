package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwTextArea;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDraft;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.Severity;

/**
 * 游戏内结构详情的一行一个字段，照 {@link ParamRows}：绑一个 (面板, Key)，按路径读草稿或详情、写进草稿，
 * 带「↺ 恢复默认」、说明脚注、错误和「重启后生效」。控件建一次，草稿或详情变了调 {@link #sync()}。
 */
final class NativeParamRows {
    private final NativeDetailPanel panel;
    private final Key key;
    private final NativeClientState st = NativeClientState.get();
    private final List<Runnable> syncs = new ArrayList<>();
    private final Map<String, String> labelKeys = new HashMap<>();
    private final Map<String, Supplier<Component>> notes = new HashMap<>();

    NativeParamRows(NativeDetailPanel panel, Key key) {
        this.panel = panel;
        this.key = key;
    }

    Key key() {
        return key;
    }

    void sync() {
        if (detail() == null) {
            return;
        }
        for (Runnable r : syncs) {
            r.run();
        }
    }

    void onSync(Runnable r) {
        syncs.add(r);
    }

    @Nullable
    NativeDetail detail() {
        return st.detail(key);
    }

    @Nullable
    NativeDraft draft() {
        return st.draft(key);
    }

    boolean canEdit() {
        return ClientSession.can(key.kind() == NativeKind.GLOBAL ? Perm.ADMIN : Perm.EDIT) && st.available();
    }

    // 取值和写回

    @Nullable
    JsonElement value(String path) {
        NativeDraft d = draft();
        if (d != null) {
            return d.value(path);
        }
        NativeDetail det = detail();
        return det == null ? null : det.current(path);
    }

    int intValue(String path) {
        return NativeDetail.intOf(value(path), 0);
    }

    double doubleValue(String path) {
        return NativeDetail.floatOf(value(path), 0f);
    }

    boolean boolValue(String path) {
        return NativeDetail.boolOf(value(path), false);
    }

    String stringValue(String path) {
        return NativeDetail.strOf(value(path), "");
    }

    List<String> stringList(String path) {
        return new ArrayList<>(NativeDetail.strings(value(path)));
    }

    void set(String path, JsonElement v) {
        if (!canEdit() || detail() == null) {
            return;
        }
        st.draftOrCreate(key).set(path, v);
        panel.onDraftChanged(key);
    }

    void setStrings(String path, List<String> values) {
        JsonArray a = new JsonArray();
        for (String s : values) {
            a.add(s);
        }
        set(path, a);
    }

    /** 恢复成默认（草稿里记 JsonNull，提交时删掉这项改动）。 */
    void reset(String path) {
        if (!canEdit() || detail() == null) {
            return;
        }
        st.draftOrCreate(key).reset(path);
        panel.onDraftChanged(key);
    }

    static Component label(String path) {
        return Names.t("native.param." + path);
    }

    /** 路径里带 ID 的（weights.<结构ID>）标签和说明另用一个固定键。 */
    NativeParamRows labelAs(String path, String labelPath) {
        labelKeys.put(path, labelPath);
        return this;
    }

    /** 控件下面的一行小字（实际值、占比这类），和「重启后生效」写在同一处；返回 null 不写。 */
    NativeParamRows note(String path, Supplier<Component> note) {
        notes.put(path, note);
        return this;
    }

    // 行

    /** 不直接对应一个路径的行（只读信息、倍率单设的数）：没有恢复默认和说明，只跟着权限变只读。 */
    FieldRow plainRow(String labelPath, SwWidget control) {
        FieldRow fr = new FieldRow(label(labelPath), control).showResetSlot(true).stackWhenPlain(true)
                .proColumns(ParamRows.adv());
        fr.compact(panel.libScreen().compactDensity());
        syncs.add(() -> control.readOnly(!canEdit()));
        return fr;
    }

    FieldRow row(String path, SwWidget control) {
        String lk = labelKeys.getOrDefault(path, path);
        FieldRow fr = new FieldRow(label(lk), control).showResetSlot(true).stackWhenPlain(true)
                .proColumns(ParamRows.adv());
        fr.compact(panel.libScreen().compactDensity());
        syncs.add(() -> {
            NativeDetail det = detail();
            NativeDraft d = draft();
            boolean differs = d != null ? d.differsFromDefault(path) : det != null && det.overridden(path);
            fr.onReset(canEdit() && differs ? () -> reset(path) : null);
            JsonElement def = det == null ? null : det.defaultValue(path);
            MutableComponent help = Names.t("native.param." + lk + ".help").copy().append("\n").append(
                    Names.t("pro.footnote", def == null ? "—" : display(def), path)
                            .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.text(Tone.HINT) & 0xFFFFFF))));
            fr.help(help);
            fr.error(errorFor(path));
            fr.footnote(footnote(path));
            control.readOnly(!canEdit());
        });
        return fr;
    }

    @Nullable
    private Component errorFor(String path) {
        NativeDraft d = draft();
        FieldError local = d == null ? null : d.errorFor(path);
        if (local != null) {
            return ParamRows.text(local);
        }
        return ParamRows.errorText(panel.serverErrors(key, path), Severity.ERROR);
    }

    /** 警告优先；没有警告时要重启才生效的字段写一行「重启后生效」。 */
    @Nullable
    private Component footnote(String path) {
        // 草稿里有没应用的改动（哪怕改的是倍率）时，服务端算的「重启后」已经不准，照常写
        NativeDraft d = draft();
        Component later = d != null && d.dirty() ? null : restartLines(detail(), path);
        if (later != null) {
            // 在用的还是旧值，「×k 后实际为」说的正是重启后的值，换成这两行，不再重复
            Component warn = warnNote(path);
            return warn == null ? later : warn.copy().append("\n").append(later);
        }
        Supplier<Component> ns = notes.get(path);
        Component note = ns == null ? null : ns.get();
        Component state = stateNote(path);
        if (note == null) {
            return state;
        }
        MutableComponent n = note.copy().withStyle(s -> s.withColor(TextColor.fromRgb(Ui.text(Tone.HINT) & 0xFFFFFF)));
        return state == null ? n : n.append(Component.literal(" · ")).append(state);
    }

    @Nullable
    private Component warnNote(String path) {
        Component warn = ParamRows.errorText(panel.serverErrors(key, path), Severity.WARNING);
        if (warn == null) {
            return null;
        }
        return Component.literal("⚠ ").append(warn)
                .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.palette().issueWarn() & 0xFFFFFF)));
    }

    @Nullable
    private Component stateNote(String path) {
        Component warn = warnNote(path);
        if (warn != null) {
            return warn;
        }
        NativeDetail det = detail();
        boolean restart = NativeDraft.restartPath(key.kind(), det == null ? null : det.placement(), path)
                || det != null && det.restartPending(path);
        if (!restart) {
            return null;
        }
        return Names.t("native.restart").copy()
                .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.text(Tone.WARNING) & 0xFFFFFF)));
    }

    /**
     * 服务端说重启后会变的项写两行：现在实际在用的值，和服务器重启后的值（同 /sw … info 的口径）。
     * 没有要等重启的差别时返回 null。
     */
    @Nullable
    static Component restartLines(@Nullable NativeDetail det, String path) {
        JsonElement later = det == null ? null : det.afterRestart(path);
        if (later == null) {
            return null;
        }
        JsonElement now = det.effectiveValue(path);
        // 间距和间隔是成对发的，没变的那个不写
        if (later.equals(now)) {
            return null;
        }
        MutableComponent out = (now == null ? Names.t("native.restart.now_absent")
                : Names.t("native.restart.now", display(now))).copy()
                .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.text(Tone.HINT) & 0xFFFFFF)));
        return out.append("\n").append(Names.t("native.restart.later", display(later)).copy()
                .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.text(Tone.WARNING) & 0xFFFFFF))));
    }

    static String display(JsonElement e) {
        if (e.isJsonPrimitive()) {
            JsonPrimitive p = e.getAsJsonPrimitive();
            if (p.isNumber()) {
                double v = p.getAsDouble();
                return v == Math.rint(v) && Math.abs(v) < 1e9 ? Long.toString((long) v)
                        : String.format(Locale.ROOT, "%.3f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            return p.getAsString();
        }
        if (e.isJsonArray() && e.getAsJsonArray().isEmpty()) {
            return "[]";
        }
        String s = e.toString();
        return s.length() > 40 ? s.substring(0, 39) + "…" : s;
    }

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    // 各类控件

    FieldRow intNumber(String path, int min, int max, @Nullable Component unit) {
        SwNumberField nf = new SwNumberField(min, max, 1, true, unit,
                v -> set(path, new JsonPrimitive((int) Math.round(v))));
        syncs.add(() -> {
            if (!nf.isFocused()) {
                nf.setValue(intValue(path), false);
            }
        });
        return row(path, nf);
    }

    private FieldRow ruler(String path, double min, double max, boolean log, boolean integer, @Nullable Component unit,
                           java.util.function.DoubleConsumer commit, java.util.function.DoubleSupplier value) {
        BookRuler r = new BookRuler(min, max, log, integer, unit, 1f, 1f, commit);
        syncs.add(() -> r.setValue(value.getAsDouble()));
        return row(path, r);
    }

    FieldRow intSlider(String path, int min, int max, SwSlider.Scale scale, double[] snaps, @Nullable Component unit) {
        if (book()) {
            return ruler(path, min, max, scale == SwSlider.Scale.LOG, true, unit,
                    v -> set(path, new JsonPrimitive((int) Math.round(v))), () -> intValue(path));
        }
        SwSlider sl = new SwSlider(min, max, min, scale, 1, snaps,
                v -> Component.literal(Integer.toString((int) Math.round(v))), v -> {
        }, v -> set(path, new JsonPrimitive((int) Math.round(v))));
        sl.withNumberField(unit, true).captioned(Component.empty()).barTrack(ParamRows.adv());
        syncs.add(() -> sl.setValue(intValue(path), false));
        return row(path, sl);
    }

    /** 小数滑条（倍率），数字框按两位小数显示。 */
    FieldRow floatSlider(String path, double min, double max, SwSlider.Scale scale, double step, double[] snaps,
                         @Nullable Component unit) {
        if (book()) {
            return ruler(path, min, max, scale == SwSlider.Scale.LOG, false, unit,
                    v -> set(path, new JsonPrimitive(ParamRows.roundTo(v, 2))), () -> doubleValue(path));
        }
        SwSlider sl = new SwSlider(min, max, min, scale, step, snaps,
                v -> Component.literal(String.format(Locale.ROOT, "%.2f", v)), v -> {
        }, v -> set(path, new JsonPrimitive(ParamRows.roundTo(v, 2))));
        sl.withNumberField(unit, false).captioned(Component.empty()).barTrack(ParamRows.adv());
        syncs.add(() -> sl.setValue(doubleValue(path), false));
        return row(path, sl);
    }

    /** 只读的一行：值放不下时省略，悬停看全文。labelPath 照 native.param.<labelPath> 取标签。 */
    FieldRow info(String labelPath, Supplier<String> value) {
        SwLabel v = new SwLabel(Component.empty()).maxLines(1).color(Tone.SECONDARY);
        FieldRow fr = plainRow(labelPath, v);
        syncs.add(() -> {
            String s = value.get();
            v.text(Component.literal(s.isEmpty() ? "—" : s));
            v.tooltip(s.isEmpty() ? null : SwTooltip.of(Component.literal(s)));
        });
        return fr;
    }

    /** 0..1 的小数按百分比显示。 */
    FieldRow percentSlider(String path, double step, double[] snapsPct) {
        if (book()) {
            return ruler(path, 0, 100, false, step >= 1, Component.literal("%"),
                    v -> set(path, new JsonPrimitive(ParamRows.roundTo(v / 100.0, 4))), () -> doubleValue(path) * 100.0);
        }
        SwSlider sl = new SwSlider(0, 100, 100, SwSlider.Scale.LINEAR, step, snapsPct,
                v -> Component.literal(ParamRows.fmtPct(v) + "%"), v -> {
        }, v -> set(path, new JsonPrimitive(ParamRows.roundTo(v / 100.0, 4))));
        sl.withNumberField(Component.literal("%"), false).captioned(Component.empty()).barTrack(ParamRows.adv());
        syncs.add(() -> sl.setValue(doubleValue(path) * 100.0, false));
        return row(path, sl);
    }

    FieldRow toggle(String path) {
        if (book()) {
            SwCheckbox c = new SwCheckbox(Component.empty(), false, v -> set(path, new JsonPrimitive(v)));
            syncs.add(() -> c.setValue(boolValue(path), false));
            return row(path, c);
        }
        SwToggle t = new SwToggle(Component.empty(), false, v -> set(path, new JsonPrimitive(v)));
        if (ParamRows.adv()) {
            t.square(20f).stateText(true);
        }
        syncs.add(() -> t.setValue(boolValue(path), false));
        return row(path, t);
    }

    /** 字符串取值的几选一（spread 的 linear / triangular、三选一的 default / on / off）。 */
    FieldRow stringSegmented(String path, List<String> values, Function<String, Component> label) {
        List<SwDropdown.Option<String>> opts = new ArrayList<>();
        for (String v : values) {
            opts.add(SwDropdown.Option.of(v, label.apply(v)));
        }
        SwSegmented<String> seg = new SwSegmented<>(opts, null, v -> {
            if (v != null) {
                set(path, new JsonPrimitive(v));
            }
        });
        seg.fitContent(book()).separate(ParamRows.adv()).wrap(ParamRows.adv());
        syncs.add(() -> {
            String cur = stringValue(path);
            seg.setValue(values.contains(cur) ? cur : null, false);
        });
        return row(path, seg);
    }

    /** 字符串列表（ID 或 #标签）：可删的标签 + 「添加」，onAdd 负责弹选择器，选完调 setStrings。 */
    FieldRow stringChips(String path, @Nullable Runnable onAdd, Function<String, Component> label) {
        SwChipGroup<String> chips = new SwChipGroup<String>(v -> {
        }, null, v -> {
            List<String> cur = stringList(path);
            cur.remove(v);
            setStrings(path, cur);
        }).bars(ParamRows.adv());
        chips.addButton(Names.t("pro.add"), onAdd);
        syncs.add(() -> {
            boolean edit = canEdit();
            List<SwChipGroup.Chip<String>> list = new ArrayList<>();
            for (String s : stringList(path)) {
                boolean tag = s.startsWith("#");
                list.add(new SwChipGroup.Chip<>(s, tag ? Component.literal(s.substring(1)) : label.apply(s),
                        SwChipGroup.ChipState.NORMAL, -1, edit, tag));
            }
            chips.setChips(list);
            chips.addButton(edit && onAdd != null ? Names.t("pro.add") : null, edit ? onAdd : null);
        });
        return row(path, chips);
    }

    /**
     * 多行 JSON（摆放整段）：解析成功才写草稿，失败时把解析错误交给 onError（框下写错，草稿不动）。
     * 正在输入的框不被同步覆盖。
     */
    FieldRow jsonArea(String path, int minLines, int maxLines, Consumer<Component> onError) {
        SwTextArea ta = new SwTextArea(Component.empty(), 8192, v -> {
            try {
                JsonElement parsed = com.google.gson.JsonParser.parseString(v);
                onError.accept(null);
                set(path, parsed);
            } catch (RuntimeException ex) {
                String msg = ex.getMessage() == null ? "" : ex.getMessage();
                onError.accept(Component.literal(msg));
            }
        }).minLines(minLines).maxLines(maxLines);
        syncs.add(() -> {
            if (!ta.isFocused()) {
                JsonElement cur = value(path);
                String text = cur == null || cur.isJsonNull() ? "" : cur.toString();
                if (!text.equals(ta.value())) {
                    ta.setValue(text);
                }
            }
        });
        return row(path, ta);
    }
}
