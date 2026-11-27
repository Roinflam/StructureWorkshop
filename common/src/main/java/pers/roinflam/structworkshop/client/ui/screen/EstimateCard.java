package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Card;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 分布页底部的「在当前世界估算」：以玩家为中心 2048×2048 格跑一遍真实的放置判断（带未应用的修改），
 * 结果卡片列通过率、各失败原因的条形、每 1000×1000 格约几个、离出生点最近的距离，右边画预测点小地图。
 */
final class EstimateCard extends Card {
    static final int WINDOW = EstimateRequest.WINDOW;
    private static final float MAP = 96f;

    private final EditHost host;
    private final EstimateRequest est;
    private final SwButton run;
    private final SwButton cancel;

    EstimateCard(EditHost host) {
        this.host = host;
        this.est = new EstimateRequest(host, this::refresh);
        content().add(Paint.fixed(UiText.lineHeight(TextRole.BODY), (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.icon(UiIcon.GLOBE, x, y + 1f, UiTheme.ICON, UiTheme.accent());
                b.text(Names.t("pro.estimate.title"), x + UiTheme.ICON + UiTheme.S2, y, TextRole.BODY,
                        UiTheme.TEXT_PRIMARY);
            }
        }));
        content().add(new Paint(this::textHeight, this::paintText));
        HRow buttons = content().add(new HRow().gap(UiTheme.S2));
        run = buttons.add(new SwButton(Names.t("pro.estimate.run"), SwButton.Style.SECONDARY, est::start)
                .icon(UiIcon.GLOBE).size(SwButton.Size.SM));
        cancel = buttons.add(new SwButton(Names.t("confirm.cancel"), SwButton.Style.GHOST, est::stop)
                .size(SwButton.Size.SM));
        content().add(new Paint(this::resultHeight, this::paintResult));
        refresh();
    }

    private void refresh() {
        run.visible = !est.running();
        cancel.visible = est.running();
        run.enabled(est.canStart());
    }

    void close() {
        est.stop();
    }

    // ================================================================ 文字

    private List<Component> lines() {
        List<Component> out = new ArrayList<>();
        StructureEntry e = host.working();
        if (e != null) {
            out.add(SummaryText.estimateLine(e));
        }
        EstimateResult result = est.result();
        if (est.running()) {
            out.add(Names.t("pro.estimate.running", Math.round((result == null ? 0f : result.progress()) * 100)));
        }
        return out;
    }

    private float textHeight(float w) {
        float h = 0f;
        for (Component c : lines()) {
            h += UiText.wrap(c, w, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION);
        }
        return Math.max(h, 1f);
    }

    private void paintText(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y;
            for (Component c : lines()) {
                var l = UiText.wrap(c, w, TextRole.CAPTION);
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.lines(l, x, cy, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                cy += l.size() * UiText.lineHeight(TextRole.CAPTION);
            }
            EstimateResult result = est.result();
            if (est.running() && result != null) {
                float py = y + h - 2f;
                b.quad(x, py, x + w, py + 2f, UiTheme.SURFACE_3);
                b.quad(x, py, x + w * Math.max(0f, Math.min(1f, result.progress())), py + 2f, UiTheme.accent());
            }
        }
    }

    private List<Map.Entry<RejectReason, Integer>> rejects() {
        return topRejects(est.result());
    }

    /** 失败原因按次数从多到少，最多 6 条（图册的估算也用）。 */
    static List<Map.Entry<RejectReason, Integer>> topRejects(@Nullable EstimateResult result) {
        if (result == null) {
            return List.of();
        }
        List<Map.Entry<RejectReason, Integer>> list = new ArrayList<>(result.rejects().entrySet());
        list.removeIf(en -> en.getValue() <= 0);
        list.sort(Map.Entry.<RejectReason, Integer>comparingByValue(Comparator.reverseOrder()));
        return list.size() > 6 ? list.subList(0, 6) : list;
    }

    private float resultHeight(float w) {
        EstimateResult result = est.result();
        if (result == null) {
            return 0f;
        }
        float lh = UiText.lineHeight(TextRole.CAPTION);
        float text = lh * (3 + (est.fromDraft() ? 1 : 0) + result.hints().size()) + rejects().size() * (lh + 2f);
        return Math.max(text, MAP + lh) + UiTheme.S2;
    }

    private void paintResult(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        EstimateResult r = est.result();
        if (r == null) {
            return;
        }
        float lh = UiText.lineHeight(TextRole.CAPTION);
        boolean map = w >= 260f;
        float tw = map ? w - MAP - UiTheme.S4 : w;
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y + UiTheme.S1;
            int pct = r.candidates() <= 0 ? 0 : Math.round(r.passed() * 100f / r.candidates());
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.textEllipsized(Names.t("pro.estimate.pass", r.passed(), r.candidates(), pct), x, cy, tw,
                    TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
            cy += lh;
            b.textEllipsized(Names.t("pro.estimate.per_million", SummaryText.fmt1(r.perMillion())), x, cy, tw,
                    TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
            cy += lh;
            b.textEllipsized(r.nearestToSpawn() < 0 ? Names.t("pro.estimate.no_nearest")
                            : Names.t("pro.estimate.nearest", r.nearestToSpawn()), x, cy, tw, TextRole.CAPTION,
                    UiTheme.TEXT_SECONDARY);
            cy += lh;
            if (est.fromDraft()) {
                b.textEllipsized(Names.t("pro.estimate.draft"), x, cy, tw, TextRole.CAPTION, UiTheme.AMBER);
                cy += lh;
            }
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            for (Component hint : r.hints()) {
                b.textEllipsized(hint, x, cy, tw, TextRole.CAPTION, UiTheme.AMBER);
                cy += lh;
            }
            int total = 0;
            for (int v : r.rejects().values()) {
                total += Math.max(0, v);
            }
            for (Map.Entry<RejectReason, Integer> en : rejects()) {
                float frac = total <= 0 ? 0f : en.getValue() / (float) total;
                Component label = Component.translatable(en.getKey().langKey());
                float labelW = Math.min(tw * 0.5f, 110f);
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(label, x, cy, labelW, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                float bx = x + labelW + UiTheme.S2;
                float bw = tw - labelW - UiTheme.S2 - 28f;
                UiDraw.roundRect(b, bx, cy + 2f, bw, lh - 5f, 1.5f, UiTheme.SURFACE_3);
                UiDraw.roundRect(b, bx, cy + 2f, Math.max(2f, bw * frac), lh - 5f, 1.5f,
                        UiTheme.withAlpha(UiTheme.DANGER, 0.8f));
                b.text(Component.literal(Math.round(frac * 100) + "%"), bx + bw + 3f, cy, TextRole.CAPTION,
                        UiTheme.TEXT_TERTIARY);
                cy += lh + 2f;
            }
            if (map) {
                paintMap(b, r, x + w - MAP, y + UiTheme.S1);
            }
        }
    }

    private void paintMap(UiBatch b, EstimateResult r, float x, float y) {
        // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
        UiDraw.roundRect(b, x, y, MAP, MAP, UiTheme.R_SM, UiTheme.BLUEPRINT);
        UiDraw.roundRectStroke(b, x, y, MAP, MAP, UiTheme.R_SM, 1f, UiTheme.BLUEPRINT_BORDER);
        int half = WINDOW / 32;
        ChunkPos c = est.center();
        for (long l : r.points()) {
            ChunkPos p = new ChunkPos(l);
            float fx = (p.x - c.x + half) / (float) (2 * half);
            float fz = (p.z - c.z + half) / (float) (2 * half);
            if (fx < 0f || fx > 1f || fz < 0f || fz > 1f) {
                continue;
            }
            float px = x + fx * MAP;
            float pz = y + fz * MAP;
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.quad(px - 1.2f, pz - 1.2f, px + 1.2f, pz + 1.2f, UiTheme.AMBER);
        }
        float cx = x + MAP / 2f;
        float cy = y + MAP / 2f;
        b.tri(cx, cy - 3f, UiTheme.TEXT_PRIMARY, cx - 2.5f, cy + 2.5f, UiTheme.TEXT_PRIMARY, cx + 2.5f, cy + 2.5f,
                UiTheme.TEXT_PRIMARY);
        UiDecor.cornerBrackets(b, x, y, MAP, MAP, 1f, 6f, 1f, UiTheme.withAlpha(UiTheme.accent(), 0.8f));
        Component cap = Names.t("pro.estimate.map");
        b.text(cap, x + (MAP - UiText.width(cap, TextRole.CAPTION)) / 2f, y + MAP + 1f, TextRole.CAPTION,
                UiTheme.TEXT_TERTIARY);
    }
}
