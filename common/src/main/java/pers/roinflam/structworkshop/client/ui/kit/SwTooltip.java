package pers.roinflam.structworkshop.client.ui.kit;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/** 悬停提示的内容：标题、可选正文、可选脚注（设计 10.5）。物品悬停也用它。 */
public record SwTooltip(Component title, @Nullable Component body, @Nullable Component footnote) {
    public static SwTooltip of(Component title) {
        return new SwTooltip(title, null, null);
    }
}
