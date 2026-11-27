package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeKind;

/**
 * 「统一设置」那一页：上面倍率卡、中间地形贴合一组、底下一行统计和「全部恢复默认」。没有管理权限时整页只读
 * （参数行按 Key.global() 判权限，自己就是只读的）。
 */
final class NativeSettingsPage {
    private final NativeDetailPanel panel;
    private final NativeClientState st = NativeClientState.get();
    private NativeParamRows rows;

    NativeSettingsPage(NativeDetailPanel panel) {
        this.panel = panel;
    }

    /** 统一设置的参数行（绑 Key.global()），倍率卡、地形贴合组都用这一份。 */
    NativeParamRows rows() {
        if (rows == null) {
            rows = panel.rows(Key.global());
        }
        return rows;
    }

    void build(SwPanel panel) {
        scaleGroup(panel);
        terrainGroup(panel);
        totalsRow(panel);
    }

    void scaleGroup(SwPanel panel) {
        NativeParamRows r = rows();
        NativeGroups.add(panel, new NativeGroups.Group("settings.scale", Names.t("native.section.scale"), g -> {
            g.add(r.floatSlider("spacing.scale", 0.25, 8, SwSlider.Scale.LOG, 0.05, SCALE_SNAPS,
                    Component.literal("×")));
            g.add(NativeSpreadRows.hint(Names.t("native.settings.scale_desc")));
            g.add(r.toggle("spacing.own"));
            g.add(r.toggle("spacing.rings"));
            g.add(r.toggle("spacing.approximate"));
            SwLabel same = g.add(new SwLabel(Component.empty()).tone(SwLabel.Tone.WARNING));
            r.onSync(() -> {
                List<String> mods = st.global().sameKindMods();
                same.visible = !mods.isEmpty();
                if (same.visible) {
                    same.text(Names.t("native.settings.same_kind", String.join(
                            Names.t("native.list_sep").getString(), mods)));
                }
            });
            SwButton show = new SwButton(Names.t("native.settings.show_scaled"), SwButton.Style.SECONDARY,
                    () -> this.panel.view().showScaledOnly()).size(SwButton.Size.SM);
            g.add(new ActionRow(this::scaleStats, show, () -> scaledCount() > 0, null));
        }));
    }

    private static final double[] SCALE_SNAPS = {0.5, 1, 1.5, 2, 3, 4};

    private int scaledCount() {
        NativeDetail d = st.detail(Key.global());
        return d == null ? 0 : d.scaledSets().size();
    }

    private Component scaleStats() {
        NativeDetail d = st.detail(Key.global());
        int excluded = d == null ? 0 : d.excludedSets().size();
        return Names.t("native.settings.scale_stats", excluded, scaledCount());
    }

    /** 地形贴合一组（标题、开关、说明、警告，前后各一条 UiDecor.dashedHLine），由地形贴合那条线填；这里不读它的状态。 */
    void terrainGroup(SwPanel panel) {
        new NativeTerrainGroup(this.panel).build(panel);
    }

    void totalsRow(SwPanel panel) {
        SwButton resetAll = new SwButton(Names.t("native.settings.reset_all"), SwButton.Style.DANGER,
                this::confirmResetAll).size(SwButton.Size.SM);
        panel.add(new ActionRow(() -> {
            NativeQuery.Totals t = NativeQuery.totals(st.structures(), st.sets());
            return Names.t("native.settings.totals", t.modifiedStructures(), t.modifiedSets(), t.templatesReplaced(),
                    t.structuresReplaced());
        }, resetAll, this::admin, Names.t("library.need_admin")));
    }

    private boolean admin() {
        return ClientSession.can(Perm.ADMIN) && st.available();
    }

    private void confirmResetAll() {
        if (!admin()) {
            return;
        }
        // 服务端的 RESET_ALL 不看 kind 和 ids，清整份改动表；confirm 必须为真，否则只回 NEED_CONFIRM
        ConfirmModal.open(this.panel.libScreen(), Names.t("native.confirm.reset_all_title"),
                Names.t("native.confirm.reset_all_body"), Names.t("native.confirm.ok"), true, null,
                ok -> st.action(NativeAction.RESET_ALL, NativeKind.GLOBAL, List.of(), "", true,
                        r -> this.panel.view().report(r, true)));
    }

    /** 统计文字在左、按钮在右；窄到字放不下一行半时按钮换到字下面，靠左。off 是按钮不可用时的悬停说明。 */
    private static final class ActionRow extends Box {
        private static final float STACK_BELOW = 260f;
        private final Supplier<Component> text;
        private final SwButton resetAll;
        private final BooleanSupplier enabled;
        @Nullable
        private final Component off;

        ActionRow(Supplier<Component> text, SwButton button, BooleanSupplier enabled, @Nullable Component off) {
            this.text = text;
            this.resetAll = add(button);
            this.enabled = enabled;
            this.off = off;
        }

        private Component text() {
            return text.get();
        }

        private boolean stacked(float w) {
            return w < STACK_BELOW;
        }

        private float textW(float w) {
            return stacked(w) ? w : Math.max(0f, w - resetAll.preferredWidth() - UiTheme.S4);
        }

        private List<FormattedCharSequence> lines(float w) {
            return UiText.wrap(text(), textW(w), TextRole.CAPTION);
        }

        @Override
        public float preferredHeight(float width) {
            float bh = resetAll.preferredHeight(width);
            float th = lines(width).size() * UiText.lineHeight(TextRole.CAPTION);
            return stacked(width) ? th + UiTheme.S2 + bh : Math.max(th, bh);
        }

        @Override
        protected void layout() {
            float bw = resetAll.preferredWidth();
            float bh = resetAll.preferredHeight(fw());
            if (stacked(fw())) {
                float th = lines(fw()).size() * UiText.lineHeight(TextRole.CAPTION);
                resetAll.bounds(fx(), fy() + th + UiTheme.S2, Math.min(bw, fw()), bh);
            } else {
                resetAll.bounds(fx() + fw() - bw, fy() + (float) Math.floor((fh() - bh) / 2f), bw, bh);
            }
            boolean on = enabled.getAsBoolean();
            resetAll.enabled(on);
            resetAll.tooltip(on || off == null ? null : SwTooltip.of(off));
        }

        @Override
        protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
            List<FormattedCharSequence> ls = lines(fw());
            float lh = UiText.lineHeight(TextRole.CAPTION);
            float y = stacked(fw()) ? fy() : fy() + (float) Math.floor((fh() - ls.size() * lh) / 2f);
            try (UiBatch b = UiBatch.begin(g)) {
                for (FormattedCharSequence l : ls) {
                    b.text(l, fx(), y, TextRole.CAPTION, Ui.text(Tone.SECONDARY));
                    y += lh;
                }
            }
        }
    }
}
