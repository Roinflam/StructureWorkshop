package pers.roinflam.structworkshop.client.ui.screen;

import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.terrainfit.TerrainFitClientState;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;

/**
 * 统一设置页的「地形贴合」一组。总开关是服务端配置，点了直接发 57，不进应用条；显示的值只认服务端回的 58，
 * 被拒时 58 带回旧值，开关跟着弹回去。
 */
final class NativeTerrainGroup {
    private final NativeDetailPanel detail;
    private SwWidget control;
    private BooleanConsumer setControl;
    private SwLabel warn;
    private int seen = -1;

    NativeTerrainGroup(NativeDetailPanel detail) {
        this.detail = detail;
    }

    void build(SwPanel panel) {
        NativeGroups.add(panel, new NativeGroups.Group("terrain", Component.translatable("terrainfit.settings.title"),
                this::rows));
    }

    private void rows(SwPanel body) {
        if (Ui.skin() instanceof BookSkin) {
            SwCheckbox c = new SwCheckbox(Component.empty(), false, this::send);
            control = c;
            setControl = v -> c.setValue(v, false);
        } else {
            SwToggle t = new SwToggle(Component.empty(), false, this::send);
            if (ParamRows.adv()) {
                t.square(20f).stateText(true);
            }
            control = t;
            setControl = v -> t.setValue(v, false);
        }
        // 版式参数和 NativeParamRows.row 一样，跟倍率卡那几行的控件列对齐
        FieldRow head = new FieldRow(Component.translatable("terrainfit.settings.enabled"), control) {
            @Override
            public void tickSw() {
                super.tickSw();
                sync();
            }
        }.showResetSlot(true).stackWhenPlain(true).proColumns(ParamRows.adv());
        head.compact(detail.libScreen().compactDensity());
        head.help(Component.translatable("terrainfit.settings.help"));
        body.add(head);
        body.add(new SwLabel(Component.translatable("terrainfit.settings.desc")).role(TextRole.CAPTION)
                .color(Tone.SECONDARY));
        body.add(new SwLabel(Component.translatable("terrainfit.settings.perStructure")).role(TextRole.CAPTION)
                .color(Tone.HINT));
        warn = body.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).tone(SwLabel.Tone.WARNING));
        sync();
    }

    private void send(boolean v) {
        if (TerrainFitClientState.known() && ClientSession.can(Perm.ADMIN)) {
            SwNetwork.toServer(new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, v));
        }
    }

    private void sync() {
        TerrainFitClientState.Snapshot s = TerrainFitClientState.get();
        if (s.version() != seen) {
            seen = s.version();
            setControl.accept(s.enabled());
        }
        boolean admin = ClientSession.can(Perm.ADMIN);
        control.enabled(admin && s.known());
        control.tooltip(!admin ? SwTooltip.of(Names.t("library.need_admin"))
                : !s.known() ? SwTooltip.of(Component.translatable("terrainfit.settings.loading")) : null);
        warn.visible = s.known() && !s.available();
        if (warn.visible) {
            int code = s.reasonCode();
            warn.text(code >= 1 && code <= 3
                    ? Component.translatable("terrainfit.settings.unavailable",
                            Component.translatable("terrainfit.unavailable." + code))
                    : Component.translatable("terrainfit.settings.unavailable_plain"));
        }
    }
}
