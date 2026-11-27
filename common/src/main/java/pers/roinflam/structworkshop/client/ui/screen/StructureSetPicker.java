package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.data.LookupKind;

/** 结构集选择器（「远离这些结构集」用）：列表来自 {@code C2SLookup STRUCTURE_SETS}，数量是集里的结构数。 */
final class StructureSetPicker {
    private StructureSetPicker() {
    }

    static void open(SwScreen parent, String current, Consumer<ResourceLocation> onPick) {
        open(parent, current, null, onPick);
    }

    static void open(SwScreen parent, String current, @Nullable Component purpose, Consumer<ResourceLocation> onPick) {
        LookupPickerModal.open(parent, new LookupPickerModal(Names.t("pro.avoid.pick_title"),
                LookupKind.STRUCTURE_SETS, current.isEmpty() ? null : ResourceLocation.tryParse(current),
                Names.t("pro.lookup.structures"), onPick).purpose(purpose));
    }
}
