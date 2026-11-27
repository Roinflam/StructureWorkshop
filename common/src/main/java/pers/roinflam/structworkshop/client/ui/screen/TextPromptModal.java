package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;

/**
 * 只要一行字的小对话框（改 ID、新分类、自定义维度 ID）：一个输入框、可选的说明和候选标签，
 * validator 返回非空就把它当错误显示在框下面、确认键不可点（框还空着时只置灰确认键，不标红）。
 * 不允许留空的，validator 对空串也要返回错误。
 */
final class TextPromptModal extends SwModal {
    private final Component label;
    private final String initial;
    @Nullable
    private final Component note;
    private final List<String> suggestions;
    private final Function<String, Component> validator;
    private final Consumer<String> onOk;
    /** 框还空着时也把错误标出来（分类表满了这类和输入无关的错误）。 */
    private final boolean eager;
    private SwTextField field;
    private FieldRow row;
    private SwLabel errLine;
    private SwButton ok;

    private TextPromptModal(Component title, Component label, String initial, @Nullable Component note,
                            List<String> suggestions, Function<String, Component> validator, Consumer<String> onOk,
                            boolean eager) {
        super(title, 360f);
        this.label = label;
        this.initial = initial;
        this.note = note;
        this.suggestions = suggestions;
        this.validator = validator;
        this.onOk = onOk;
        this.eager = eager;
    }

    static void open(SwScreen parent, Component title, Component label, String initial, @Nullable Component note,
                     List<String> suggestions, Function<String, Component> validator, Consumer<String> onOk) {
        open(parent, title, label, initial, note, suggestions, validator, onOk, false);
    }

    /** 同上；eager 为真时框还空着也显示 validator 给的错误（和输入无关的错误，如自建分类已达上限）。 */
    static void open(SwScreen parent, Component title, Component label, String initial, @Nullable Component note,
                     List<String> suggestions, Function<String, Component> validator, Consumer<String> onOk,
                     boolean eager) {
        parent.pushModal(new TextPromptModal(title, label, initial, note, suggestions, validator, onOk, eager));
    }

    @Override
    protected void buildBody(SwPanel body) {
        field = new SwTextField(Component.empty(), 64, v -> revalidate());
        field.setValue(initial);
        field.onSubmit(v -> onEnter());
        boolean adv = pers.roinflam.structworkshop.client.ui.theme.Ui.skin().sectionBars();
        if (adv) {
            // 进度主题照原型：标签白字在输入框左边（宽按字宽 + 2，最宽 72），下面一行红字写错在哪
            float lw = Math.min(72f, AdvancementField.width(label) + 2f);
            body.add(new AdvancementField(label, field).label(lw, pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY));
            errLine = body.add(new SwLabel(Component.empty()).color(pers.roinflam.structworkshop.client.ui.theme.Tone.DANGER)
                    .maxLines(2));
        } else {
            row = body.add(new FieldRow(label, field).layout(FieldRow.Layout.STACKED));
        }
        if (note != null) {
            SwLabel n = body.add(new SwLabel(note).role(pers.roinflam.structworkshop.client.ui.kit.TextRole.CAPTION).maxLines(4));
            if (adv) {
                n.color(pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY);
            }
        }
        if (!suggestions.isEmpty()) {
            SwChipGroup<String> chips = body.add(new SwChipGroup<>(v -> {
                field.setValue(v);
                revalidate();
            }, null, null));
            chips.setChips(suggestions.stream().map(s -> new SwChipGroup.Chip<>(s, Component.literal(s),
                    SwChipGroup.ChipState.NORMAL, -1, false, false)).toList());
            chips.maxRows(3);
        }
        focusOnOpen(field);
    }

    @Override
    protected List<SwButton> buildButtons() {
        ok = new SwButton(Names.t("confirm.ok"), SwButton.Style.PRIMARY, this::onEnter);
        revalidate();
        return List.of(new SwButton(Names.t("confirm.cancel"), SwButton.Style.SECONDARY, this::close), ok);
    }

    private void revalidate() {
        if (field == null) {
            return;
        }
        String v = field.value().trim();
        Component err = validator.apply(v);
        // 还没输入时不急着标红，只把「确定」置灰、悬停说明原因
        if (row != null) {
            row.error(v.isEmpty() && !eager ? null : err);
        }
        if (errLine != null) {
            Component shown = v.isEmpty() && !eager ? null : err;
            errLine.text(shown == null ? Component.empty() : shown);
        }
        if (ok != null) {
            ok.enabled(err == null);
            ok.tooltip(err == null ? null : SwTooltip.of(err));
        }
    }

    @Override
    protected boolean centeredShell() {
        return true;
    }

    @Override
    protected boolean onEnter() {
        String v = field.value().trim();
        if (validator.apply(v) != null) {
            return true;
        }
        close();
        onOk.accept(v);
        return true;
    }
}
