package pers.roinflam.structworkshop.client.ui.theme;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

public interface TabColumn {
    float tabH();

    float groupGap();

    boolean left(Rect area);

    Rect cell(Rect row, boolean selected, boolean left);

    float nameWidth(Rect row, boolean left);

    void paint(UiBatch b, Rect row, PartState st, boolean left, @Nullable String icon, Component name,
               @Nullable String count, boolean mine, boolean small);
}
