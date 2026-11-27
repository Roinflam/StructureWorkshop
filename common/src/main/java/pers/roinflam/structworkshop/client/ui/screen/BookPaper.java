package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 图册纸上排版用的几样小件：行高 14 的选项行、10 的文字行、42 宽的标签列、小标题、淡线、可点文字、圈字。
 * 字顶离行顶：14 高的行 3，10 高的行 1；方框（10 高）在 14 高的行里下移 2。
 */
final class BookPaper {
    static final float LABEL_W = 42f, OPT_H = 14f, LINE_H = 10f, SECTION_H = 19f, RULE_H = 9f;

    private BookPaper() {
    }

    static Paint gap(float h) {
        return Paint.fixed(h, (g, x, y, w, hh, mx, my, hov) -> {
        });
    }

    static HRow line(float h) {
        return TestPlaceCard.line(h);
    }

    /** 固定高的格子：子控件放在格子顶下 dy 处、高 ch，宽占满。 */
    static Box cell(SwWidget child, float h, float dy, float ch) {
        return new Box() {
            {
                add(child);
            }

            @Override
            protected void layout() {
                child.bounds(fx(), fy() + dy, fw(), ch);
            }

            @Override
            public float preferredHeight(float width) {
                return child.visible ? h : 0f;
            }
        };
    }

    /** 标签列 + 控件：标签在左边 labelW 宽里，控件占剩下的宽、顶对齐；整行至少 14 高，控件藏起来时整行不占地方。 */
    static Box labeled(Component label, BooleanSupplier enabled, float labelW, SwWidget control) {
        Paint lb = label(label, enabled);
        return new Box() {
            {
                add(lb);
                add(control);
            }

            private boolean shown(float width) {
                return control.visible && control.preferredHeight(Math.max(0f, width - labelW)) > 0f;
            }

            @Override
            protected void layout() {
                lb.visible = shown(fw());
                lb.bounds(fx(), fy(), labelW, OPT_H);
                float cw = Math.max(0f, fw() - labelW);
                control.bounds(fx() + labelW, fy(), cw, control.preferredHeight(cw));
            }

            @Override
            public float preferredHeight(float width) {
                return shown(width) ? Math.max(OPT_H, control.preferredHeight(Math.max(0f, width - labelW))) : 0f;
            }
        };
    }

    static Box labeled(Component label, BooleanSupplier enabled, SwWidget control) {
        return labeled(label, enabled, LABEL_W, control);
    }

    /** 左右两栏、顶对齐：右栏固定宽 rightW，中间隔 gap。 */
    static Box columns(SwWidget left, SwWidget right, float rightW, float gap) {
        return new Box() {
            {
                add(left);
                add(right);
            }

            @Override
            protected void layout() {
                float lw = Math.max(0f, fw() - rightW - gap);
                left.bounds(fx(), fy(), lw, left.preferredHeight(lw));
                right.bounds(fx() + lw + gap, fy(), rightW, right.preferredHeight(rightW));
            }

            @Override
            public float preferredHeight(float width) {
                float lw = Math.max(0f, width - rightW - gap);
                return Math.max(left.preferredHeight(lw), right.preferredHeight(rightW));
            }
        };
    }

    /** 一段不折行的字，放不下截短补「…」。 */
    static Paint text(Supplier<Component> text, Supplier<Tone> tone, float dy, float h) {
        return new Paint(w -> h, (g, x, y, w, hh, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(text.get(), (float) Math.floor(x), (float) Math.floor(y) + dy, w, TextRole.BODY,
                        Ui.text(tone.get()));
            }
        });
    }

    /** 选项行左边 42 宽的褪色墨标签（字顶下 3）；不适用时铅笔灰。 */
    static Paint label(Component t, BooleanSupplier enabled) {
        return text(() -> t, () -> enabled.getAsBoolean() ? Tone.SECONDARY : Tone.DISABLED, 3f, OPT_H);
    }

    static Paint label(Component t) {
        return label(t, () -> true);
    }

    /** 折行的一段字，行距 10，左边缩进 indent；没有字时高 0。 */
    static Paint para(Supplier<Component> text, Supplier<Tone> tone, float indent) {
        return new Paint(w -> {
            Component t = text.get();
            if (t == null || t.getString().isEmpty()) {
                return 0f;
            }
            return UiText.wrap(t, Math.max(1f, w - indent), TextRole.BODY).size() * LINE_H;
        }, (g, x, y, w, h, mx, my, hov) -> {
            Component t = text.get();
            if (t == null || t.getString().isEmpty()) {
                return;
            }
            List<FormattedCharSequence> lines = UiText.wrap(t, Math.max(1f, w - indent), TextRole.BODY);
            try (UiBatch b = UiBatch.begin(g)) {
                float ly = (float) Math.floor(y) + 1f;
                for (FormattedCharSequence l : lines) {
                    b.text(l, (float) Math.floor(x) + indent, ly, TextRole.BODY, Ui.text(tone.get()));
                    ly += LINE_H;
                }
            }
        });
    }

    static Paint para(Supplier<Component> text, Tone tone, float indent) {
        return para(text, () -> tone, indent);
    }

    /** 文件路径：只在「/」后面折行（原型第二轮）；单独一段比整行还宽时才在段里断开。 */
    static List<String> wrapPath(String path, float w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int i = 0;
        while (i < path.length()) {
            int j = path.indexOf('/', i);
            String seg = j < 0 ? path.substring(i) : path.substring(i, j + 1);
            i = j < 0 ? path.length() : j + 1;
            if (line.length() > 0 && UiText.width(Component.literal(line + seg), TextRole.BODY) > w) {
                out.add(line.toString());
                line.setLength(0);
            }
            line.append(seg);
            while (line.length() > 1 && UiText.width(Component.literal(line.toString()), TextRole.BODY) > w) {
                int k = line.length() - 1;
                while (k > 1 && UiText.width(Component.literal(line.substring(0, k)), TextRole.BODY) > w) {
                    k--;
                }
                out.add(line.substring(0, k));
                line.delete(0, k);
            }
        }
        if (line.length() > 0) {
            out.add(line.toString());
        }
        return out;
    }

    static Paint pathPara(String path, Tone tone) {
        return new Paint(w -> wrapPath(path, Math.max(1f, w)).size() * LINE_H, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float ly = (float) Math.floor(y) + 1f;
                for (String l : wrapPath(path, Math.max(1f, w))) {
                    b.text(Component.literal(l), (float) Math.floor(x), ly, TextRole.BODY, Ui.text(tone));
                    ly += LINE_H;
                }
            }
        });
    }

    /** 纸上的小标题：上空 7，褪色墨字，字后隔 4 一条淡线拉到头（线在字顶下 4），下空 4。 */
    static Paint section(Component title) {
        return Paint.fixed(SECTION_H, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float tx = (float) Math.floor(x);
                float ty = (float) Math.floor(y) + 7f;
                b.text(title, tx, ty, TextRole.BODY, Ui.text(Tone.SECONDARY));
                float lx = (float) Math.ceil(tx + UiText.width(title, TextRole.BODY)) + 4f;
                b.quad(lx, ty + 4f, (float) Math.floor(x + w), ty + 5f, BookSkin.RULE);
            }
        });
    }

    /** 能折的小标题：字前面一个 5 宽的蓝色小三角（朝下展开、朝右折起），隔 3 写字，点整行折叠；悬停字变黑。 */
    static Paint foldSection(Component title, BooleanSupplier open, java.util.function.Consumer<Boolean> toggle) {
        return new Paint(w -> SECTION_H, null) {
            @Override
            protected boolean clickable() {
                return true;
            }

            @Override
            protected Cursor hoverCursor(float mx, float my) {
                return Cursor.HAND;
            }

            @Override
            public void onClick(double mx, double my) {
                toggle.accept(!open.getAsBoolean());
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                try (UiBatch b = UiBatch.begin(g)) {
                    float x = (float) Math.floor(fx());
                    float ty = (float) Math.floor(fy()) + 7f;
                    int blue = Ui.text(Tone.LINK);
                    if (open.getAsBoolean()) {
                        for (int r = 0; r < 3; r++) {
                            b.quad(x + r, ty + 3f + r, x + 5f - r, ty + 4f + r, blue);
                        }
                    } else {
                        for (int r = 0; r < 5; r++) {
                            float len = 3 - Math.abs(2 - r);
                            b.quad(x + 1f, ty + 1f + r, x + 1f + len, ty + 2f + r, blue);
                        }
                    }
                    float tx = x + 8f;
                    b.text(title, tx, ty, TextRole.BODY, Ui.text(isHovered ? Tone.PRIMARY : Tone.SECONDARY));
                    float lx = (float) Math.ceil(tx + UiText.width(title, TextRole.BODY)) + 4f;
                    b.quad(lx, ty + 4f, (float) Math.floor(fx() + fw()), ty + 5f, BookSkin.RULE);
                }
            }
        };
    }

    /** 分隔淡线：上下各空 4。 */
    static Paint rule() {
        return Paint.fixed(RULE_H, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float ly = (float) Math.floor(y) + 4f;
                b.quad((float) Math.floor(x), ly, (float) Math.floor(x + w), ly + 1f, BookSkin.RULE);
            }
        });
    }

    static float width(Component t) {
        return (float) Math.ceil(UiText.width(t, TextRole.BODY));
    }

    /** 可点文字：蓝字 + 紧贴字下 1 像素同色下划线；悬停黑；危险红、轻危险橙；禁用铅笔灰。返回字宽。 */
    static float link(UiBatch b, Component label, float x, float ty, boolean hovered, boolean enabled, Tone base) {
        int c = Ui.text(!enabled ? Tone.DISABLED : hovered ? Tone.LINK_HOVER : base);
        b.text(label, x, ty, TextRole.BODY, c);
        float w = width(label);
        float uy = ty + UiText.glyphHeight(TextRole.BODY);
        b.quad(x, uy, x + w, uy + 1f, c);
        return w;
    }

    /** 一行里只有一个可点文字（左缩进 indent，字顶下 dy）；只有字上能点。 */
    static Paint linkLine(Supplier<Component> label, Runnable action, BooleanSupplier enabled, float indent,
            float dy, float h) {
        return new Paint(w -> h, null) {
            private boolean over(double mx, double my) {
                float lx = (float) Math.floor(fx()) + indent;
                return mx >= lx && mx < lx + width(label.get()) && my >= fy() && my < fy() + h;
            }

            @Override
            protected boolean clickable() {
                return enabled.getAsBoolean();
            }

            @Override
            protected Cursor hoverCursor(float mx, float my) {
                return enabled.getAsBoolean() && over(mx, my) ? Cursor.HAND : null;
            }

            @Override
            public void onClick(double mx, double my) {
                if (over(mx, my)) {
                    action.run();
                }
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                try (UiBatch b = UiBatch.begin(g)) {
                    link(b, label.get(), (float) Math.floor(fx()) + indent, (float) Math.floor(fy()) + dy,
                            isHovered && over(mx, my), enabled.getAsBoolean(), Tone.LINK);
                }
            }
        };
    }

    /**
     * 圈字一排（原型 .opts / .opt）：每项字宽左右各加 4、高 14，挨着排，放不下折行；选中的红圈，悬停灰圈。
     * 多选时选了几项就圈几项。
     */
    static Paint options(Supplier<List<Component>> labels, IntPredicate selected, IntConsumer click,
            BooleanSupplier enabled) {
        return options(labels, selected, i -> false, click, enabled);
    }

    /** 同上，disabled 为真的那项不能选：字铅笔灰、中间一道删除线（原型 .opt.dis）。 */
    static Paint options(Supplier<List<Component>> labels, IntPredicate selected, IntPredicate disabled,
            IntConsumer click, BooleanSupplier enabled) {
        return new Paint(w -> OPT_H * rows(labels.get(), w), null) {
            private float[][] boxes() {
                List<Component> ls = labels.get();
                float[][] out = new float[ls.size()][];
                float x0 = (float) Math.floor(fx());
                float cx = 0f;
                float cy = 0f;
                for (int i = 0; i < ls.size(); i++) {
                    float iw = width(ls.get(i)) + 8f;
                    if (cx > 0f && cx + iw > fw()) {
                        cx = 0f;
                        cy += OPT_H;
                    }
                    out[i] = new float[] {x0 + cx, (float) Math.floor(fy()) + cy, iw};
                    cx += iw;
                }
                return out;
            }

            private int at(double mx, double my) {
                float[][] bs = boxes();
                for (int i = 0; i < bs.length; i++) {
                    if (mx >= bs[i][0] && mx < bs[i][0] + bs[i][2] && my >= bs[i][1] && my < bs[i][1] + OPT_H) {
                        return i;
                    }
                }
                return -1;
            }

            @Override
            protected boolean clickable() {
                return enabled.getAsBoolean();
            }

            @Override
            protected Cursor hoverCursor(float mx, float my) {
                int i = enabled.getAsBoolean() ? at(mx, my) : -1;
                return i >= 0 && !disabled.test(i) ? Cursor.HAND : null;
            }

            @Override
            public void onClick(double mx, double my) {
                int i = at(mx, my);
                if (i >= 0 && !disabled.test(i)) {
                    click.accept(i);
                }
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                List<Component> ls = labels.get();
                float[][] bs = boxes();
                boolean on = enabled.getAsBoolean();
                int hov = isHovered && on ? at(mx, my) : -1;
                if (hov >= 0 && disabled.test(hov)) {
                    hov = -1;
                }
                try (UiBatch b = UiBatch.begin(g)) {
                    for (int i = 0; i < bs.length; i++) {
                        boolean sel = selected.test(i);
                        boolean dis = !on || disabled.test(i);
                        if (sel || hov == i) {
                            Ui.paint(b, Part.SEGMENT, PartState.of(hov == i ? 1f : 0f, 0f, dis, false, sel),
                                    bs[i][0], bs[i][1], bs[i][2], OPT_H);
                        }
                        int c = Ui.text(dis ? Tone.DISABLED : Tone.PRIMARY);
                        b.text(ls.get(i), bs[i][0] + 4f, bs[i][1] + 3f, TextRole.BODY, c);
                        if (on && disabled.test(i)) {
                            b.quad(bs[i][0] + 4f, bs[i][1] + 7f, bs[i][0] + bs[i][2] - 4f, bs[i][1] + 8f, c);
                        }
                    }
                }
            }
        };
    }

    record Link(Component label, int color, BooleanSupplier enabled, Runnable action) {
    }

    /** 一排可点文字（原型 .lnks）：行高 14、字顶下 3、项间隔 10；color 是平时的颜色（蓝、橙、红），悬停黑、禁用铅笔灰。 */
    static Paint links(List<Link> items) {
        return new Paint(w -> OPT_H, null) {
            private int at(double mx, double my) {
                float cx = (float) Math.floor(fx());
                for (int i = 0; i < items.size(); i++) {
                    float lw = width(items.get(i).label());
                    if (mx >= cx && mx < cx + lw && my >= fy() && my < fy() + OPT_H) {
                        return i;
                    }
                    cx += lw + 10f;
                }
                return -1;
            }

            @Override
            protected boolean clickable() {
                return true;
            }

            @Override
            protected Cursor hoverCursor(float mx, float my) {
                int i = at(mx, my);
                return i >= 0 && items.get(i).enabled().getAsBoolean() ? Cursor.HAND : null;
            }

            @Override
            public void onClick(double mx, double my) {
                int i = at(mx, my);
                if (i >= 0 && items.get(i).enabled().getAsBoolean()) {
                    items.get(i).action().run();
                }
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                int hov = isHovered ? at(mx, my) : -1;
                try (UiBatch b = UiBatch.begin(g)) {
                    float cx = (float) Math.floor(fx());
                    float ty = (float) Math.floor(fy()) + 3f;
                    for (int i = 0; i < items.size(); i++) {
                        Link l = items.get(i);
                        boolean on = l.enabled().getAsBoolean();
                        int c = !on ? BookSkin.PALE : hov == i ? BookSkin.INK : l.color();
                        float lw = width(l.label());
                        b.text(l.label(), cx, ty, TextRole.BODY, c);
                        b.quad(cx, ty + 8f, cx + lw, ty + 9f, c);
                        cx += lw + 10f;
                    }
                }
            }
        };
    }

    /** 红墨水 1 像素框起来的一块（原型 .dz）：内边距上 3、左右 5、下 2。 */
    static Box dangerZone(SwWidget body) {
        return new Box() {
            {
                add(body);
            }

            @Override
            protected void layout() {
                body.bounds(fx() + 5f, fy() + 3f, Math.max(0f, fw() - 10f), body.preferredHeight(Math.max(0f,
                        fw() - 10f)));
            }

            @Override
            public float preferredHeight(float width) {
                return 3f + body.preferredHeight(Math.max(0f, width - 10f)) + 2f;
            }

            @Override
            protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Ui.paint(b, Part.DANGER_ZONE, PartState.NORMAL, (float) Math.floor(fx()), (float) Math.floor(fy()),
                            (float) Math.floor(fw()), (float) Math.floor(fh()));
                }
            }
        };
    }

    /** 一排方框多选（原型 .cks）：方框 11 + 隔 2 + 字，项间隔 8，放不下折行（行高 10、行距 2）。 */
    static Paint checks(Supplier<List<Component>> labels, IntPredicate selected, IntConsumer click,
            BooleanSupplier enabled) {
        return new Paint(w -> {
            int n = checkBoxes(labels.get(), 0f, 0f, w).length;
            float[][] bs = checkBoxes(labels.get(), 0f, 0f, w);
            return n == 0 ? LINE_H : bs[n - 1][1] + LINE_H;
        }, null) {
            private int at(double mx, double my) {
                float[][] bs = checkBoxes(labels.get(), (float) Math.floor(fx()), (float) Math.floor(fy()), fw());
                for (int i = 0; i < bs.length; i++) {
                    if (mx >= bs[i][0] && mx < bs[i][0] + bs[i][2] && my >= bs[i][1] && my < bs[i][1] + LINE_H) {
                        return i;
                    }
                }
                return -1;
            }

            @Override
            protected boolean clickable() {
                return enabled.getAsBoolean();
            }

            @Override
            protected Cursor hoverCursor(float mx, float my) {
                return enabled.getAsBoolean() && at(mx, my) >= 0 ? Cursor.HAND : null;
            }

            @Override
            public void onClick(double mx, double my) {
                int i = at(mx, my);
                if (i >= 0) {
                    click.accept(i);
                }
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                List<Component> ls = labels.get();
                float[][] bs = checkBoxes(ls, (float) Math.floor(fx()), (float) Math.floor(fy()), fw());
                boolean on = enabled.getAsBoolean();
                int hov = isHovered && on ? at(mx, my) : -1;
                try (UiBatch b = UiBatch.begin(g)) {
                    for (int i = 0; i < bs.length; i++) {
                        Ui.paint(b, Part.CHECKBOX, PartState.of(hov == i ? 1f : 0f, 0f, !on, false, false)
                                .withSelectT(selected.test(i) ? 1f : 0f), bs[i][0], bs[i][1], 11f, 10f);
                        b.text(ls.get(i), bs[i][0] + 13f, bs[i][1] + 1f, TextRole.BODY,
                                Ui.text(on ? Tone.PRIMARY : Tone.DISABLED));
                    }
                }
            }
        };
    }

    /** 每项 [x, y, 宽]。 */
    private static float[][] checkBoxes(List<Component> ls, float x0, float y0, float w) {
        float[][] out = new float[ls.size()][];
        float cx = 0f;
        float cy = 0f;
        for (int i = 0; i < ls.size(); i++) {
            float iw = 13f + width(ls.get(i));
            if (cx > 0f && cx + iw > w) {
                cx = 0f;
                cy += LINE_H + 2f;
            }
            out[i] = new float[] {x0 + cx, y0 + cy, iw};
            cx += iw + 8f;
        }
        return out;
    }

    private static int rows(List<Component> ls, float w) {
        int n = ls.isEmpty() ? 0 : 1;
        float cx = 0f;
        for (Component c : ls) {
            float iw = width(c) + 8f;
            if (cx > 0f && cx + iw > w) {
                n++;
                cx = 0f;
            }
            cx += iw;
        }
        return n;
    }
}
