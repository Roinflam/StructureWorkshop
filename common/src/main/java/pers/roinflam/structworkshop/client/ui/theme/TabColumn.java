package pers.roinflam.structworkshop.client.ui.theme;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

/**
 * 贴在窗口边上的一列标签（进度主题的分类和详情页签）：一张挨一张，每张 {@link #tabH()} 高，分组之间多隔
 * {@link #groupGap()}。控件只管排到第几格、点了哪张；选中的那张往外凸多少、图标和字怎么摆由主题定。
 */
public interface TabColumn {
    float tabH();

    float groupGap();

    /** 这一列贴在窗口左边（否则右边）；area 是版式给这一列的区域。 */
    boolean left(Rect area);

    /** row 是这一张没选中时占的格；返回实际画、能点的矩形（选中的那张比格宽，往两边伸出去）。 */
    Rect cell(Rect row, boolean selected, boolean left);

    /** 名字能占多宽（只放图标的标签是 0）：放不下全名时控件给悬停提示。 */
    float nameWidth(Rect row, boolean left);

    /**
     * 画一张：row 是 {@link #cell} 给之前的那一格。icon 是规格 4.5 对照表里的键（找不到时不画图标）；
     * count 写在图标右下角；mine 为真时图标左边加自建分类的金条；small 是「新建分类」那种只放小加号的标签。
     */
    void paint(UiBatch b, Rect row, PartState st, boolean left, @Nullable String icon, Component name,
               @Nullable String count, boolean mine, boolean small);
}
