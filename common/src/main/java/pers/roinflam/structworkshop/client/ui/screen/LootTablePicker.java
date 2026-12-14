package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.data.LookupKind;

final class LootTablePicker {
    private LootTablePicker() {
    }

    static void open(SwScreen parent, @Nullable ResourceLocation current, Consumer<ResourceLocation> onPick) {
        open(parent, current, null, onPick);
    }

    static void open(SwScreen parent, @Nullable ResourceLocation current, @Nullable Component purpose,
                     Consumer<ResourceLocation> onPick) {
        LookupPickerModal.open(parent, new LookupPickerModal(Names.t("pro.loot.pick_title"), LookupKind.LOOT_TABLES,
                current, Names.t("pro.lookup.uses"), onPick).purpose(purpose));
    }
}
