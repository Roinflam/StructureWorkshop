package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** 确认框：一问两按钮（可带一个勾选项），或者三选一之类的多按钮选择。 */
public final class ConfirmModal extends SwModal {
    private final Component bodyText;
    @Nullable
    private final Component confirmLabel;
    private final boolean danger;
    private boolean soft;
    @Nullable
    private final Component checkboxLabel;
    @Nullable
    private final BooleanConsumer onConfirm;
    private final List<Component> choiceLabels;
    private final int dangerIndex;
    @Nullable
    private final IntConsumer onChoice;
    private boolean checked;

    private ConfirmModal(Component title, Component bodyText, @Nullable Component confirmLabel, boolean danger,
                         @Nullable Component checkboxLabel, @Nullable BooleanConsumer onConfirm,
                         List<Component> choiceLabels, int dangerIndex, @Nullable IntConsumer onChoice) {
        super(title, 220f);
        // 经典菜单的正文最宽 300（原型笔记确认框一行）
        widthFor(pers.roinflam.structworkshop.client.ui.theme.UiThemeId.CLASSIC, 300f);
        this.bodyText = bodyText;
        this.confirmLabel = confirmLabel;
        this.danger = danger;
        this.checkboxLabel = checkboxLabel;
        this.onConfirm = onConfirm;
        this.choiceLabels = choiceLabels;
        this.dangerIndex = dangerIndex;
        this.onChoice = onChoice;
    }

    /**
     * 确认 / 取消两个按钮。onConfirm 只在点确认时调，取消和关闭不调；参数是勾选项的状态，
     * 不是「点没点确认」，没有勾选项（checkboxLabel 为 null）时恒为 false。
     */
    public static void open(SwScreen parent, Component title, Component body, Component confirmLabel, boolean danger,
                            @Nullable Component checkboxLabel, BooleanConsumer onConfirm) {
        parent.pushModal(new ConfirmModal(title, body, confirmLabel, danger, checkboxLabel, onConfirm, List.of(), -1,
                null));
    }

    /** 恢复默认这类能撤回的：确认按钮在按状态给字色的主题（经典菜单）里画成轻危险，别的主题照危险画。 */
    public static void openSoft(SwScreen parent, Component title, Component body, Component confirmLabel,
                                BooleanConsumer onConfirm) {
        ConfirmModal m = new ConfirmModal(title, body, confirmLabel, true, null, onConfirm, List.of(), -1, null);
        m.soft = true;
        parent.pushModal(m);
    }

    /** 多选一（继续编辑 / 放弃 / 应用后继续）：按钮按 labels 顺序排，dangerIndex 那个画成危险样式（−1 表示没有）。 */
    public static void openChoice(SwScreen parent, Component title, Component body, List<Component> labels,
                                  int dangerIndex, IntConsumer onChoice) {
        parent.pushModal(new ConfirmModal(title, body, null, false, null, null, List.copyOf(labels), dangerIndex,
                onChoice));
    }

    @Override
    protected void buildBody(SwPanel body) {
        // 经典菜单照原版确认框：正文每行居中
        // 图册的确认册子正文是黑墨（原型 dlg_confirm），别的主题仍是次要字色
        body.add(new SwLabel(bodyText).color(Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin
                ? Tone.PRIMARY : Tone.SECONDARY).centered(Ui.skin().plainControls())
                .lineHeight(Ui.skin().sectionBars() ? 10f : 0f));
        if (checkboxLabel != null) {
            body.add(new SwCheckbox(checkboxLabel, false, v -> checked = v));
        }
    }

    @Override
    protected List<SwButton> buildButtons() {
        List<SwButton> list = new ArrayList<>();
        if (onChoice != null) {
            int last = choiceLabels.size() - 1;
            for (int i = 0; i < choiceLabels.size(); i++) {
                final int index = i;
                // 第一个（通常是「继续编辑」）用幽灵样式，最后一个是主操作，危险的那个画成红色
                SwButton.Style style = i == dangerIndex ? SwButton.Style.DANGER
                        : i == last ? SwButton.Style.PRIMARY
                        : i == 0 ? cancelStyle() : SwButton.Style.SECONDARY;
                list.add(new SwButton(choiceLabels.get(i), style, () -> {
                    close();
                    onChoice.accept(index);
                }));
            }
        } else {
            list.add(new SwButton(CommonComponents.GUI_CANCEL, cancelStyle(), this::close));
            SwButton.Style style = !danger ? SwButton.Style.PRIMARY
                    : soft && pers.roinflam.structworkshop.client.ui.theme.Ui.skin().stateText()
                    ? SwButton.Style.DANGER_GHOST : SwButton.Style.DANGER;
            list.add(new SwButton(confirmLabel, style, this::confirm));
        }
        return list;
    }

    /** 工坊的幽灵按钮没有底，弹窗底栏里看着像只有一个按钮，取消改用次要样式，和别的弹窗一致。 */
    private static SwButton.Style cancelStyle() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin().id()
                == pers.roinflam.structworkshop.client.ui.theme.UiThemeId.WORKSHOP
                ? SwButton.Style.SECONDARY : SwButton.Style.GHOST;
    }

    private void confirm() {
        close();
        if (onConfirm != null) {
            onConfirm.accept(checked);
        }
    }

    @Override
    protected boolean centeredShell() {
        return true;
    }

    /** 回车确认；危险操作不响应回车，免得手快误删。 */
    @Override
    protected boolean onEnter() {
        if (onChoice == null && !danger) {
            confirm();
            return true;
        }
        return false;
    }

    /** 正文文字。 */
    public Component bodyText() {
        return bodyText;
    }
}
