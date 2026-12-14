package pers.roinflam.structworkshop.client.ui.kit;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

public record SwTooltip(Component title, @Nullable Component body, @Nullable Component footnote) {
    public static SwTooltip of(Component title) {
        return new SwTooltip(title, null, null);
    }
}
