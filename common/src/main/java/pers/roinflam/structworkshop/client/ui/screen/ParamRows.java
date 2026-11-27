package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Severity;

/**
 * 专业页一行一个字段的绑定：按路径从草稿读值、改了按路径写回、同步错误 / 警告、「↺ 恢复默认」和「?」说明。
 * 控件建一次，之后每次草稿变了调 {@link #sync()} 把值推回控件（正在输入的框不动，免得光标乱跳）。
 */
final class ParamRows {
    private final EditHost host;
    private final List<Runnable> syncs = new ArrayList<>();

    ParamRows(EditHost host) {
        this.host = host;
    }

    void sync() {
        if (host.working() == null) {
            return;
        }
        for (Runnable r : syncs) {
            r.run();
        }
    }

    void onSync(Runnable r) {
        syncs.add(r);
    }

    // ================================================================ 取值

    @Nullable
    JsonElement value(String path) {
        return EntryPaths.get(host.tree(), path);
    }

    int intValue(String path) {
        JsonElement e = value(path);
        return e != null && e.isJsonPrimitive() ? e.getAsInt() : 0;
    }

    double doubleValue(String path) {
        JsonElement e = value(path);
        return e != null && e.isJsonPrimitive() ? e.getAsDouble() : 0.0;
    }

    boolean boolValue(String path) {
        JsonElement e = value(path);
        return e != null && e.isJsonPrimitive() && e.getAsBoolean();
    }

    String stringValue(String path) {
        JsonElement e = value(path);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    List<String> stringList(String path) {
        List<String> out = new ArrayList<>();
        JsonElement e = value(path);
        if (e instanceof JsonArray a) {
            for (JsonElement x : a) {
                if (x.isJsonPrimitive()) {
                    out.add(x.getAsString());
                }
            }
        }
        return out;
    }

    void setStrings(String path, List<String> values) {
        JsonArray a = new JsonArray();
        for (String v : values) {
            a.add(v);
        }
        host.set(path, a);
    }

    // ================================================================ 行

    /** 包一行：字段名、「?」说明（末尾带默认值和字段路径）、恢复默认、错误和警告。 */
    FieldRow row(String path, SwWidget control) {
        FieldRow fr = new FieldRow(Names.param(path), control).showResetSlot(true).stackWhenPlain(true)
                .proColumns(adv());
        fr.compact(host.screen().compactDensity());
        syncs.add(() -> {
            JsonElement cur = value(path);
            JsonElement def = EntryPaths.get(host.defaultTree(), path);
            // morePlaces 整个列表恢复默认就是删光其它放法，不给这个入口
            boolean canReset = host.canEdit() && def != null && !Objects.equals(cur, def)
                    && !path.equals("morePlaces");
            fr.onReset(canReset ? () -> host.set(path, def.deepCopy()) : null);
            MutableComponent help = Names.help(path).copy().append("\n").append(
                    Names.t("pro.footnote", def == null ? "—" : display(def), path)
                            .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.text(Tone.HINT) & 0xFFFFFF))));
            fr.help(help);
            List<FieldError> errs = host.errorsFor(path);
            fr.error(errorText(errs, Severity.ERROR));
            Component warn = errorText(errs, Severity.WARNING);
            // 脚注字色每次同步时问当前主题（换主题后跟着变）；警告用问题标记的琥珀色
            fr.footnote(warn == null ? null : Component.literal("⚠ ").append(warn)
                    .withStyle(s -> s.withColor(TextColor.fromRgb(Ui.palette().issueWarn() & 0xFFFFFF))));
            control.readOnly(!host.canEdit());
        });
        return fr;
    }

    /** 第一条指定严重程度的问题，转成文字（参数里是字段路径的换成字段名）。 */
    @Nullable
    static Component errorText(List<FieldError> errs, Severity sev) {
        for (FieldError fe : errs) {
            if (fe.severity() == sev) {
                return text(fe);
            }
        }
        return null;
    }

    static MutableComponent text(FieldError fe) {
        Object[] args = new Object[fe.args().size()];
        for (int i = 0; i < args.length; i++) {
            String a = fe.args().get(i);
            args[i] = EntryPaths.info(a) != null ? Names.param(a) : a;
        }
        return Component.translatable(fe.langKey(), args);
    }

    private static String display(JsonElement e) {
        if (e.isJsonPrimitive()) {
            JsonPrimitive p = e.getAsJsonPrimitive();
            if (p.isNumber()) {
                double d = p.getAsDouble();
                return d == Math.rint(d) && Math.abs(d) < 1e9 ? Long.toString((long) d)
                        : String.format(Locale.ROOT, "%.3f", d).replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            return p.getAsString();
        }
        if (e.isJsonArray() && e.getAsJsonArray().isEmpty()) {
            return "[]";
        }
        String s = e.toString();
        return s.length() > 40 ? s.substring(0, 39) + "…" : s;
    }

    // ================================================================ 各类控件

    FieldRow intNumber(String path, int min, int max, @Nullable Component unit) {
        SwNumberField nf = new SwNumberField(min, max, 1, true, unit, v -> host.set(path, new JsonPrimitive((int)
                Math.round(v))));
        syncs.add(() -> {
            if (!nf.isFocused()) {
                nf.setValue(intValue(path), false);
            }
        });
        return row(path, nf);
    }

    static boolean adv() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
    }

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /** 图册：刻度尺 + 数字横线 + 单位（尺子框、横线框都离行顶 1）。 */
    private FieldRow ruler(String path, double min, double max, boolean log, boolean integer, @Nullable Component unit,
            java.util.function.DoubleConsumer commit, java.util.function.DoubleSupplier value) {
        BookRuler r = new BookRuler(min, max, log, integer, unit, 1f, 1f, commit);
        syncs.add(() -> r.setValue(value.getAsDouble()));
        return row(path, r);
    }

    FieldRow intSlider(String path, int min, int max, SwSlider.Scale scale, double[] snaps, @Nullable Component unit) {
        if (book()) {
            return ruler(path, min, max, scale == SwSlider.Scale.LOG, true, unit,
                    v -> host.set(path, new JsonPrimitive((int) Math.round(v))), () -> intValue(path));
        }
        SwSlider sl = new SwSlider(min, max, min, scale, 1, snaps, v -> Component.literal(Integer.toString((int)
                Math.round(v))), v -> {
        }, v -> host.set(path, new JsonPrimitive((int) Math.round(v))));
        sl.withNumberField(unit, true).captioned(Component.empty()).barTrack(adv());
        syncs.add(() -> sl.setValue(intValue(path), false));
        return row(path, sl);
    }

    /** 0..1 的小数按百分比显示，步长 step（百分比单位）。 */
    FieldRow percentSlider(String path, double step, double[] snapsPct) {
        if (book()) {
            return ruler(path, 0, 100, false, step >= 1, Component.literal("%"),
                    v -> host.set(path, new JsonPrimitive(roundTo(v / 100.0, 4))), () -> doubleValue(path) * 100.0);
        }
        SwSlider sl = new SwSlider(0, 100, 100, SwSlider.Scale.LINEAR, step, snapsPct,
                v -> Component.literal(fmtPct(v) + "%"), v -> {
        }, v -> host.set(path, new JsonPrimitive(roundTo(v / 100.0, 4))));
        sl.withNumberField(Component.literal("%"), false).captioned(Component.empty()).barTrack(adv());
        syncs.add(() -> sl.setValue(doubleValue(path) * 100.0, false));
        return row(path, sl);
    }

    static String fmtPct(double v) {
        return v == Math.rint(v) ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }

    static double roundTo(double v, int digits) {
        double m = Math.pow(10, digits);
        return Math.round(v * m) / m;
    }

    FieldRow toggle(String path) {
        if (book()) {
            pers.roinflam.structworkshop.client.ui.kit.SwCheckbox c = new pers.roinflam.structworkshop.client.ui.kit
                    .SwCheckbox(Component.empty(), false, v -> host.set(path, new JsonPrimitive(v)));
            syncs.add(() -> c.setValue(boolValue(path), false));
            return row(path, c);
        }
        SwToggle t = new SwToggle(Component.empty(), false, v -> host.set(path, new JsonPrimitive(v)));
        if (adv()) {
            t.square(20f).stateText(true);
        }
        syncs.add(() -> t.setValue(boolValue(path), false));
        return row(path, t);
    }

    <E extends Enum<E>> FieldRow enumDropdown(String path, E[] values, boolean describe) {
        List<SwDropdown.Option<E>> opts = new ArrayList<>();
        for (E v : values) {
            opts.add(new SwDropdown.Option<>(v, Names.enumName(v), describe ? Names.enumDesc(v) : null, null));
        }
        SwDropdown<E> dd = new SwDropdown<>(opts, null, v -> {
            if (v != null) {
                host.set(path, new JsonPrimitive(Names.serialized(v)));
            }
        });
        syncs.add(() -> dd.setValue(find(values, stringValue(path)), false));
        return row(path, dd);
    }

    <E extends Enum<E>> FieldRow enumSegmented(String path, E[] values) {
        List<SwDropdown.Option<E>> opts = new ArrayList<>();
        for (E v : values) {
            opts.add(SwDropdown.Option.of(v, Names.enumName(v)));
        }
        SwSegmented<E> seg = new SwSegmented<>(opts, null, v -> {
            if (v != null) {
                host.set(path, new JsonPrimitive(Names.serialized(v)));
            }
        });
        seg.fitContent(book()).separate(adv()).wrap(adv());
        syncs.add(() -> seg.setValue(find(values, stringValue(path)), false));
        return row(path, seg);
    }

    @Nullable
    static <E extends Enum<E>> E find(E[] values, String serialized) {
        for (E v : values) {
            if (Names.serialized(v).equals(serialized)) {
                return v;
            }
        }
        return null;
    }

    /** 枚举集合（允许的朝向、镜像）：一排可切换的标签，至少留一个由校验器管。 */
    <E extends Enum<E>> FieldRow enumSet(String path, E[] values) {
        if (book()) {
            List<Component> labels = new ArrayList<>();
            for (E v : values) {
                labels.add(Names.enumName(v));
            }
            return row(path, BookPaper.checks(() -> labels, i -> stringList(path).contains(Names.serialized(values[i])),
                    i -> {
                        List<String> cur = stringList(path);
                        String sv = Names.serialized(values[i]);
                        if (!cur.remove(sv)) {
                            cur.add(sv);
                        }
                        List<String> ordered = new ArrayList<>();
                        for (E x : values) {
                            if (cur.contains(Names.serialized(x))) {
                                ordered.add(Names.serialized(x));
                            }
                        }
                        setStrings(path, ordered);
                    }, host::canEdit));
        }
        SwChipGroup<E> chips = new SwChipGroup<E>(v -> {
            List<String> cur = stringList(path);
            String s = Names.serialized(v);
            if (cur.contains(s)) {
                cur.remove(s);
            } else {
                cur.add(s);
            }
            // 按枚举顺序写回，文件里稳定
            List<String> ordered = new ArrayList<>();
            for (E x : values) {
                if (cur.contains(Names.serialized(x))) {
                    ordered.add(Names.serialized(x));
                }
            }
            setStrings(path, ordered);
        }, null, null).bars(adv());
        syncs.add(() -> {
            List<String> cur = stringList(path);
            List<SwChipGroup.Chip<E>> list = new ArrayList<>();
            for (E v : values) {
                boolean on = cur.contains(Names.serialized(v));
                list.add(new SwChipGroup.Chip<>(v, Names.enumName(v), on ? SwChipGroup.ChipState.SELECTED
                        : SwChipGroup.ChipState.NORMAL, -1, false, false));
            }
            chips.setChips(list);
        });
        return row(path, chips);
    }

    /** 字符串列表（ID 或 #标签）：可删的标签 + 「添加」。onAdd 负责弹选择器或输入框，最后自己调 setStrings。 */
    FieldRow stringChips(String path, @Nullable Runnable onAdd, Function<String, Component> label) {
        SwChipGroup<String> chips = new SwChipGroup<String>(v -> {
        }, null, v -> {
            List<String> cur = stringList(path);
            cur.remove(v);
            setStrings(path, cur);
        }).bars(adv());
        chips.addButton(Names.t("pro.add"), onAdd);
        syncs.add(() -> {
            List<SwChipGroup.Chip<String>> list = new ArrayList<>();
            for (String s : stringList(path)) {
                boolean tag = s.startsWith("#");
                list.add(new SwChipGroup.Chip<>(s, tag ? Component.literal(s.substring(1)) : label.apply(s),
                        SwChipGroup.ChipState.NORMAL, -1, host.canEdit(), tag));
            }
            chips.setChips(list);
            chips.addButton(host.canEdit() ? Names.t("pro.add") : null, host.canEdit() ? onAdd : null);
        });
        return row(path, chips);
    }

    /** 一行文本（方块 ID、战利品表 ID）：输入时实时写进草稿。 */
    FieldRow text(String path, int maxLen, Consumer<String> onChange) {
        SwTextField tf = new SwTextField(Component.empty(), maxLen, onChange);
        // 图册纸上的输入只有一条横线，字和线左端对齐
        tf.flush(book());
        syncs.add(() -> {
            if (!tf.isFocused()) {
                String v = stringValue(path);
                if (!v.equals(tf.value())) {
                    tf.setValue(v);
                }
            }
        });
        return row(path, tf);
    }

    FieldRow text(String path, int maxLen) {
        return text(path, maxLen, v -> host.set(path, new JsonPrimitive(v)));
    }
}
