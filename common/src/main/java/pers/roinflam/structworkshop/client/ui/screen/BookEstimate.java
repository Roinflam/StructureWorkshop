package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.ChunkPos;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.logic.DensityModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 图册的「在当前世界估算」：小标题；左边 51×51 示意图（褪色墨框 + 淡方格，红点），右隔 6 一列字：估算说明、
 * 「开始估算」可点文字（有未应用的修改时后面跟一句提示字），估算完的结果；整块下面隔 2 一行「以你为中心 2048 格」。
 * 还没估算时图上画按参数推的示意点，估算过就画真实的预测点。
 */
final class BookEstimate extends Paint {
    private static final float MAP = 51f, GAP = 6f, LH = BookPaper.LINE_H;

    private final EditHost host;
    private final EstimateRequest est;
    private int lastSpacing = -1, lastSeparation = -1, lastSalt;
    private float lastChance = -1f;
    private DensityModel.Result model;

    BookEstimate(EditHost host) {
        super(w -> 0f, null);
        this.host = host;
        this.est = new EstimateRequest(host, () -> {
        });
    }

    void close() {
        est.stop();
    }

    private record Line(Component text, Tone tone) {
    }

    private List<Line> resultLines() {
        List<Line> out = new ArrayList<>();
        EstimateResult r = est.result();
        if (r == null) {
            return out;
        }
        int pct = r.candidates() <= 0 ? 0 : Math.round(r.passed() * 100f / r.candidates());
        out.add(new Line(Names.t("pro.estimate.pass", r.passed(), r.candidates(), pct), Tone.PRIMARY));
        out.add(new Line(Names.t("pro.estimate.per_million", SummaryText.fmt1(r.perMillion())), Tone.PRIMARY));
        out.add(new Line(r.nearestToSpawn() < 0 ? Names.t("pro.estimate.no_nearest")
                : Names.t("pro.estimate.nearest", r.nearestToSpawn()), Tone.PRIMARY));
        for (Component hint : r.hints()) {
            out.add(new Line(hint, Tone.WARNING));
        }
        int total = 0;
        for (int v : r.rejects().values()) {
            total += Math.max(0, v);
        }
        for (Map.Entry<RejectReason, Integer> en : EstimateCard.topRejects(r)) {
            int p = total <= 0 ? 0 : Math.round(en.getValue() * 100f / total);
            out.add(new Line(Component.translatable(en.getKey().langKey()).append(" " + p + "%"), Tone.SECONDARY));
        }
        return out;
    }

    private float textW(float w) {
        return Math.max(1f, w - MAP - GAP);
    }

    private List<FormattedCharSequence> lineWrap(float w) {
        StructureEntry e = host.working();
        return e == null ? List.of() : UiText.wrap(SummaryText.estimateLine(e), textW(w), TextRole.BODY);
    }

    /** 右边那列字的高：说明几行 + 隔 2 的链接行 + 每条结果一行（折行的按行算）。 */
    private float columnH(float w) {
        float h = lineWrap(w).size() * LH + 2f + LH;
        for (Line l : resultLines()) {
            h += UiText.wrap(l.text(), textW(w), TextRole.BODY).size() * LH;
        }
        return h;
    }

    private float bodyH(float w) {
        return Math.max(MAP, columnH(w));
    }

    @Override
    public float preferredHeight(float width) {
        return BookPaper.SECTION_H + bodyH(width) + 2f + LH;
    }

    private float linkY() {
        return (float) Math.floor(fy()) + BookPaper.SECTION_H + lineWrap(fw()).size() * LH + 2f;
    }

    private float linkX() {
        return (float) Math.floor(fx()) + MAP + GAP;
    }

    private Component linkLabel() {
        return est.running() ? Names.t("confirm.cancel") : Names.t("pro.estimate.run");
    }

    private boolean linkEnabled() {
        return est.running() || est.canStart();
    }

    private boolean overLink(double mx, double my) {
        float lx = linkX();
        float ly = linkY();
        return mx >= lx && mx < lx + BookPaper.width(linkLabel()) && my >= ly && my < ly + LH;
    }

    @Override
    protected boolean clickable() {
        return linkEnabled();
    }

    @Override
    protected Cursor hoverCursor(float mx, float my) {
        return linkEnabled() && overLink(mx, my) ? Cursor.HAND : null;
    }

    @Override
    public void onClick(double mx, double my) {
        if (!overLink(mx, my)) {
            return;
        }
        if (est.running()) {
            est.stop();
        } else {
            est.start();
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float x = (float) Math.floor(fx());
        float w = fw();
        float y0 = (float) Math.floor(fy()) + BookPaper.SECTION_H;
        try (UiBatch b = UiBatch.begin(g)) {
            // 小标题和 BookPaper.section 一样：上空 7，字后隔 4 一条淡线
            Component title = Names.t("pro.estimate.title");
            float sy = (float) Math.floor(fy()) + 7f;
            b.text(title, x, sy, TextRole.BODY, Ui.text(Tone.SECONDARY));
            b.quad(x + BookPaper.width(title) + 4f, sy + 4f, (float) Math.floor(x + w), sy + 5f, BookSkin.RULE);

            Ui.paint(b, Part.PREVIEW_FRAME, PartState.NORMAL, x, y0, MAP, MAP);
            paintDots(b, x + 1f, y0 + 1f);

            int sepia = Ui.text(Tone.SECONDARY);
            float tx = x + MAP + GAP;
            float tw = textW(w);
            float ty = y0 + 1f;
            for (FormattedCharSequence l : lineWrap(w)) {
                b.text(l, tx, ty, TextRole.BODY, sepia);
                ty += LH;
            }
            float ly = linkY();
            float lw = BookPaper.link(b, linkLabel(), tx, ly + 1f, isHovered && overLink(mx, my), linkEnabled(),
                    Tone.LINK);
            Component hint = null;
            EstimateResult r = est.result();
            if (est.running()) {
                hint = Names.t("pro.estimate.running", Math.round((r == null ? 0f : r.progress()) * 100));
            } else if (draftDirty()) {
                hint = Names.t("pro.estimate.draft");
            }
            if (hint != null) {
                float hx = tx + lw + 6f;
                b.textEllipsized(hint, hx, ly + 1f, Math.max(0f, tx + tw - hx), TextRole.BODY, Ui.text(Tone.HINT));
            }
            ty = ly + LH;
            for (Line l : resultLines()) {
                for (FormattedCharSequence s : UiText.wrap(l.text(), tw, TextRole.BODY)) {
                    b.text(s, tx, ty + 1f, TextRole.BODY, Ui.text(l.tone()));
                    ty += LH;
                }
            }
            float cy = y0 + bodyH(w) + 2f;
            b.text(Names.t("pro.estimate.map"), x, cy + 1f, TextRole.BODY, sepia);
        }
    }

    private boolean draftDirty() {
        StructureEntry e = host.working();
        if (e == null) {
            return false;
        }
        Draft d = LibraryClientState.get().draft(e.id());
        return d != null && d.dirty();
    }

    /** 点画在框里 49×49；原型：区域边长 512 格以上的点 2×2，更密的 1×1。 */
    private void paintDots(UiBatch b, float ix, float iy) {
        StructureEntry e = host.working();
        if (e == null || !e.enabled()) {
            return;
        }
        float dot = e.placement().mode() == PlacementMode.GRID && e.placement().spacing() * 16 >= 512 ? 2f : 1f;
        List<float[]> pts = new ArrayList<>();
        EstimateResult r = est.result();
        if (r != null) {
            ChunkPos c = est.center();
            int half = EstimateRequest.WINDOW / 32;
            for (long l : r.points()) {
                ChunkPos p = new ChunkPos(l);
                pts.add(new float[] {(p.x - c.x + half) / (float) (2 * half), (p.z - c.z + half) / (float) (2 * half)});
            }
        } else if (e.placement().mode() == PlacementMode.GRID) {
            pts = model(e).points();
        }
        for (float[] pnt : pts) {
            float px = (float) Math.floor(pnt[0] * 49f);
            float py = (float) Math.floor(pnt[1] * 49f);
            if (px >= 0f && py >= 0f && px + dot <= 49f && py + dot <= 49f) {
                b.quad(ix + px, iy + py, ix + px + dot, iy + py + dot, BookSkin.RED);
            }
        }
    }

    private DensityModel.Result model(StructureEntry e) {
        StructureEntry.PlacementRules p = e.placement();
        if (model == null || p.spacing() != lastSpacing || p.separation() != lastSeparation
                || p.chance() != lastChance || p.salt() != lastSalt) {
            model = DensityModel.compute(p.spacing(), p.separation(), p.chance(), p.salt());
            lastSpacing = p.spacing();
            lastSeparation = p.separation();
            lastChance = p.chance();
            lastSalt = p.salt();
        }
        return model;
    }
}
