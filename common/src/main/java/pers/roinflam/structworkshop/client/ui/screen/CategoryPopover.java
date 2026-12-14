package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwPopover;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;

final class CategoryPopover extends SwPopover {
    private final CategoryList.Host host;
    private final boolean includeAll;
    private final List<Category> cats;
    @Nullable
    private final String reveal;
    private CategoryList list;
    private boolean revealed;

    CategoryPopover(SwWidget anchor, float width, CategoryList.Host host, boolean includeAll, List<Category> cats,
                    @Nullable String reveal) {
        super(anchor, width);
        this.host = host;
        this.includeAll = includeAll;
        this.cats = cats;
        this.reveal = reveal;
    }

    @Override
    protected void buildBody(SwPanel body) {
        list = body.add(new CategoryList(host, includeAll, true, false) {
            @Override
            protected boolean inPopover() {
                return true;
            }

            @Override
            protected void draw(net.minecraft.client.gui.GuiGraphics g, float mx, float my, float pt) {
                // 第一帧才排好位置，这时把选中的那一项滚进弹层的可视范围
                if (!revealed && reveal != null) {
                    revealed = true;
                    Rect r = rowRect(reveal);
                    if (r != null) {
                        float top = r.y() - body().fy();
                        scrollView().ensureVisible(top, top + r.h(), false);
                    }
                }
                super.draw(g, mx, my, pt);
            }
        });
        list.setCategories(cats);
    }
}
