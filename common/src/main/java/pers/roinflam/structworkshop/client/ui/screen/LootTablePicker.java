package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.data.LookupKind;

/** 战利品表选择器：列表来自 {@code C2SLookup LOOT_TABLES}，常用的在前。 */
final class LootTablePicker {
    private LootTablePicker() {
    }

    static void open(SwScreen parent, @Nullable ResourceLocation current, Consumer<ResourceLocation> onPick) {
        open(parent, current, null, onPick);
    }

    /** purpose 是标题下上下文行里结构名后面那段（哪个容器、还是整体默认）。 */
    static void open(SwScreen parent, @Nullable ResourceLocation current, @Nullable Component purpose,
                     Consumer<ResourceLocation> onPick) {
        LookupPickerModal.open(parent, new LookupPickerModal(Names.t("pro.loot.pick_title"), LookupKind.LOOT_TABLES,
                current, Names.t("pro.lookup.uses"), onPick).purpose(purpose));
    }
}
