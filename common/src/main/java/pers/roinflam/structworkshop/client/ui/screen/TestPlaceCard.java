package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.client.preview.GhostPlacement;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.widget.Card;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.core.Teleports;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.LocateStatus;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SLocate;
import pers.roinflam.structworkshop.net.c2s.C2STestPlace;
import pers.roinflam.structworkshop.net.c2s.C2SUndo;
import pers.roinflam.structworkshop.net.s2c.S2CLocateResult;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;

/**
 * 概览页的测试区（设计 10.2）：「找最近的一个」、「在面前放一个 [按规则 ▾]」（可选用虚影摆）、「撤销上一次」，
 * 下面逐条列出检查结果（✔ / ✘ + 细节），放好了附范围。有未应用的修改时按草稿试放，卡片上注明。
 */
final class TestPlaceCard extends Card {
    private static final int LOCATE_RADIUS = 6400;

    private final EditHost host;
    private final SwButton locate;
    private final SwButton place;
    @Nullable
    private final SwDropdown<PlaceMode> mode;
    @Nullable
    private final pers.roinflam.structworkshop.client.ui.kit.SwSegmented<PlaceMode> modeOpts;
    private final SwCheckbox ghost;
    private final SwButton undo;
    private final SwButton tp;
    private PlaceMode placeMode = PlaceMode.RULES;
    @Nullable
    private Paint classicLocate;

    private int locateReq;
    private int placeReq;
    @Nullable
    private Component locateText;
    @Nullable
    private LocateHit locateHit;
    @Nullable
    private ResourceKey<Level> locateDim;
    @Nullable
    private PlaceOutcome outcome;
    private boolean outcomeFromDraft;
    @Nullable
    private Component progress;

    TestPlaceCard(EditHost host) {
        this.host = host;
        if (book()) {
            // 图册：标题由概览页按纸上的小标题画，这里只有三行可点文字（原型概览「测试」：.ln 10、.lo 14 隔 2、.ln 10）
            pad(0f);
            content().gap(0f);
            HRow r1 = content().add(line(10f).gap(10f));
            locate = r1.add(new SwButton(Names.t("test.locate"), SwButton.Style.SECONDARY, this::locate)
                    .size(SwButton.Size.SM), linkW("test.locate"));
            tp = r1.add(new SwButton(Names.t("test.teleport"), SwButton.Style.GHOST, this::teleport)
                    .size(SwButton.Size.SM), linkW("test.teleport"));
            tp.tooltip(SwTooltip.of(Names.t("test.tp_need_perm")));
            r1.add(Paint.fixed(10f, this::paintLocate), 0f);
            content().add(Paint.fixed(2f, (g, x, y, w, h, mx, my, hov) -> {
            }));
            HRow r2 = content().add(line(14f).gap(6f));
            place = r2.add(new SwButton(Names.t("test.place"), SwButton.Style.PRIMARY, this::place)
                    .size(SwButton.Size.SM), linkW("test.place"));
            mode = null;
            modeOpts = new pers.roinflam.structworkshop.client.ui.kit.SwSegmented<>(modeOptions(true), PlaceMode.RULES, v -> {
                        placeMode = v == null ? PlaceMode.RULES : v;
                        refresh();
                    }).fitContent(true);
            r2.add(modeOpts, modeOpts.preferredWidth());
            undo = r2.add(new SwButton(Names.t("test.undo"), SwButton.Style.GHOST, this::undo)
                    .size(SwButton.Size.SM), linkW("test.undo"));
            HRow r3 = content().add(line(10f));
            ghost = r3.add(new SwCheckbox(Names.t("test.ghost"), false, v -> {
            }), 0f);
            content().add(new Paint(this::resultHeight, this::paintResult));
            refresh();
            return;
        }
        if (adv()) {
            // 进度主题照原型「测试」节：两颗按钮、找到的位置灰字、分隔线、放 / 撤销、试放方式一排、虚影复选框；
            // 节标题和框由概览页画
            pad(0f);
            content().gap(4f);
            HRow r1 = content().add(new HRow().gap(4f));
            locate = r1.add(new SwButton(Names.t("test.locate"), SwButton.Style.SECONDARY, this::locate));
            tp = r1.add(new SwButton(Names.t("test.teleport"), SwButton.Style.SECONDARY, this::teleport));
            tp.tooltip(SwTooltip.of(Names.t("test.tp_need_perm")));
            classicLocate = content().add(new Paint(w -> locateText == null ? 0f
                    : UiText.wrap(locateText, w, TextRole.BODY).size() * 10f, (g, x, y, w, h, mx, my, hov) -> {
                        if (locateText == null) {
                            return;
                        }
                        try (UiBatch b = UiBatch.begin(g)) {
                            float ly = (float) Math.floor(y) + 1f;
                            for (var line : UiText.wrap(locateText, w, TextRole.BODY)) {
                                b.text(line, (float) Math.floor(x), ly, TextRole.BODY, pers.roinflam.structworkshop
                                        .client.ui.theme.Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY));
                                ly += 10f;
                            }
                        }
                    }));
            // 原型 .hr：上下各空 5，2 高的凹线（上黑下 #3a3a3a）；块距 4 已占掉 4
            content().add(Paint.fixed(4f, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    float lx = (float) Math.floor(x), rx = (float) Math.floor(x + w), ly = (float) Math.floor(y) + 1f;
                    b.quad(lx, ly, rx, ly + 1f, 0xFF000000);
                    b.quad(lx, ly + 1f, rx, ly + 2f, 0xFF3A3A3A);
                }
            }));
            HRow r2 = content().add(new HRow().gap(4f));
            place = r2.add(new SwButton(Names.t("test.place"), SwButton.Style.PRIMARY, this::place));
            undo = r2.add(new SwButton(Names.t("test.undo"), SwButton.Style.SECONDARY, this::undo));
            mode = null;
            HRow r3 = content().add(new HRow().gap(0f));
            modeOpts = r3.add(new pers.roinflam.structworkshop.client.ui.kit.SwSegmented<>(modeOptions(true), PlaceMode.RULES, v -> {
                        placeMode = v == null ? PlaceMode.RULES : v;
                        refresh();
                    }).fitContent(true));
            ghost = content().add(new SwCheckbox(Names.t("test.ghost"), false, v -> {
            }));
            content().add(new Paint(this::resultHeight, this::paintResult));
            refresh();
            return;
        }
        if (pers.roinflam.structworkshop.client.ui.theme.Ui.skin().plainControls()) {
            // 经典菜单照原型 overviewTest：黄字段头，两列等宽按钮（隔 8），试放方式一排三个，虚影复选框，再两列按钮
            pad(0f);
            content().gap(6f);
            content().add(DetailTab.section(Names.t("test.title")));
            HRow r1 = content().add(new HRow().gap(8f));
            locate = r1.add(new SwButton(Names.t("test.locate"), SwButton.Style.SECONDARY, this::locate), -1f);
            tp = r1.add(new SwButton(Names.t("test.teleport"), SwButton.Style.SECONDARY, this::teleport), -1f);
            tp.tooltip(SwTooltip.of(Names.t("test.tp_need_perm")));
            classicLocate = content().add(new Paint(w -> UiText.lineHeight(TextRole.BODY),
                    (g, x, y, w, h, mx, my, hov) -> {
                        if (locateText == null) {
                            return;
                        }
                        try (UiBatch b = UiBatch.begin(g)) {
                            b.textEllipsized(locateText, x, y, w, TextRole.BODY, pers.roinflam.structworkshop.client
                                    .ui.theme.Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY));
                        }
                    }));
            mode = null;
            modeOpts = content().add(new pers.roinflam.structworkshop.client.ui.kit.SwSegmented<>(modeOptions(true), PlaceMode.RULES, v -> {
                        placeMode = v == null ? PlaceMode.RULES : v;
                        refresh();
                    }));
            ghost = content().add(new SwCheckbox(Names.t("test.ghost"), false, v -> {
            }));
            // 试放结果紧跟在按钮下面，没有结果时不占块距
            pers.roinflam.structworkshop.client.ui.kit.SwPanel tail = content().add(
                    new pers.roinflam.structworkshop.client.ui.kit.SwPanel().gap(0f).padding(0f));
            HRow r4 = tail.add(new HRow().gap(8f));
            place = r4.add(new SwButton(Names.t("test.place"), SwButton.Style.SECONDARY, this::place), -1f);
            undo = r4.add(new SwButton(Names.t("test.undo"), SwButton.Style.SECONDARY, this::undo), -1f);
            tail.add(new Paint(this::resultHeight, this::paintResult));
            refresh();
            return;
        }
        modeOpts = null;
        content().gap(UiTheme.S3);
        content().add(Paint.fixed(14f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float mark = pers.roinflam.structworkshop.client.ui.kit.UiDecor.SECTION_MARK;
                pers.roinflam.structworkshop.client.ui.kit.UiDecor.sectionMark(b, x,
                        y + 1f + (UiText.glyphHeight(TextRole.BODY) - mark) / 2f, mark);
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.text(Names.t("test.title"), x + pers.roinflam.structworkshop.client.ui.kit.UiDecor.sectionMarkAdvance(),
                        y + 1f, TextRole.BODY, UiTheme.TEXT_PRIMARY);
            }
        }));
        HRow r1 = content().add(new HRow().gap(UiTheme.S3));
        locate = r1.add(new SwButton(Names.t("test.locate"), SwButton.Style.SECONDARY, this::locate)
                .icon(UiIcon.LOCATE).size(SwButton.Size.SM));
        r1.add(Paint.fixed(16f, this::paintLocate), -2f);
        tp = r1.add(new SwButton(Names.t("test.teleport"), SwButton.Style.GHOST, this::teleport)
                .size(SwButton.Size.SM));
        tp.tooltip(SwTooltip.of(Names.t("test.tp_need_perm")));
        // 窄的时候（SM）三个放不下，「撤销上一次」折到下一行
        HRow r2 = content().add(new HRow().gap(UiTheme.S3).wrap(true));
        place = r2.add(new SwButton(Names.t("test.place"), SwButton.Style.PRIMARY, this::place).icon(UiIcon.PLACE)
                .size(SwButton.Size.SM));
        mode = r2.add(new SwDropdown<>(modeOptions(false), PlaceMode.RULES, v -> {
                    placeMode = v == null ? PlaceMode.RULES : v;
                    refresh();
                }), 84f);
        undo = r2.add(new SwButton(Names.t("test.undo"), SwButton.Style.GHOST, this::undo).icon(UiIcon.UNDO)
                .size(SwButton.Size.SM));
        ghost = content().add(new SwCheckbox(Names.t("test.ghost"), false, v -> {
        }));
        content().add(new Paint(this::resultHeight, this::paintResult));
        refresh();
    }

    void refresh() {
        boolean canPlace = ClientSession.can(Perm.PLACE);
        boolean canView = ClientSession.can(Perm.VIEW);
        Component need = Names.t("test.need_place");
        place.enabled(canPlace && placeReq == 0);
        place.loading(placeReq != 0);
        place.tooltip(canPlace ? null : SwTooltip.of(need));
        undo.enabled(canPlace);
        if (mode != null) {
            mode.enabled(canPlace);
        }
        if (modeOpts != null) {
            modeOpts.enabled(canPlace);
        }
        ghost.visible = placeMode == PlaceMode.RULES;
        ghost.enabled(canPlace);
        locate.enabled(canView);
        locate.loading(locateReq != 0);
        if (classicLocate != null) {
            // 经典菜单的传送钮一直在，没找到时禁用；找到的位置写在按钮下一行
            classicLocate.visible = locateText != null;
            tp.enabled(locateHit != null);
            return;
        }
        tp.visible = locateHit != null;
    }

    /**
     * 试放方式。从游戏内结构拿进库的条目多一项「原样摆出」：不转不补地基，放完服务端把选区设成它，
     * 改完直接用选区更新库里的模板。
     */
    private List<SwDropdown.Option<PlaceMode>> modeOptions(boolean segmented) {
        List<SwDropdown.Option<PlaceMode>> out = new ArrayList<>(List.of(
                SwDropdown.Option.of(PlaceMode.RULES, Names.t("test.mode.rules")),
                SwDropdown.Option.of(PlaceMode.FORCE, Names.t("test.mode.force")),
                SwDropdown.Option.of(PlaceMode.CHECK, Names.t("test.mode.check"))));
        StructureEntry w = host.working();
        if (w != null && !w.origin().kind().isEmpty()) {
            // 下拉框宽度有限，全名会被截成「原样摆出（…」，「编辑用」放进菜单行右边的小字
            out.add(new SwDropdown.Option<>(PlaceMode.RAW, Names.t("native.place.raw_short"),
                    segmented ? null : Names.t("native.place.raw_desc"), null));
        }
        return out;
    }

    private static boolean adv() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin().sectionBars();
    }

    /** 进度主题的测试放在概览页的节框里，自己不再套框。 */
    @Override
    protected void drawBack(net.minecraft.client.gui.GuiGraphics g, float mx, float my, float pt) {
        if (!adv()) {
            super.drawBack(g, mx, my, pt);
        }
    }

    private static boolean book() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /** 纸上一行：高度固定，子控件按给的宽从左排。 */
    static HRow line(float h) {
        return new HRow() {
            @Override
            public float preferredHeight(float width) {
                return h;
            }
        }.gap(0f);
    }

    /** 可点文字照字宽给宽（SwButton 把字居中在给的宽里）。 */
    private static float linkW(String key) {
        return (float) Math.ceil(UiText.width(Names.t(key), TextRole.BODY));
    }

    private String id() {
        StructureEntry w = host.working();
        return w == null ? "" : w.id();
    }

    @Nullable
    private String draftJson() {
        Draft d = LibraryClientState.get().draft(id());
        if (d == null || !d.dirty()) {
            return null;
        }
        return Draft.toJson(d.changes());
    }

    // ================================================================ 定位

    private void locate() {
        String id = id();
        if (id.isEmpty()) {
            return;
        }
        cancelLocate();
        locateText = Names.t("test.locating");
        locateHit = null;
        Minecraft mc = Minecraft.getInstance();
        // 服务端在玩家当时所在的维度里找
        locateDim = mc.level != null ? mc.level.dimension() : null;
        locateReq = ClientRequests.send(r -> new C2SLocate(r, id, LOCATE_RADIUS, false), this::onLocateReply);
        refresh();
    }

    private void onLocateReply(Object reply) {
        if (reply instanceof S2CProgress p) {
            locateText = Names.t("test.locating_pct", Math.round(p.fraction() * 100));
            return;
        }
        locateReq = 0;
        if (reply instanceof S2CLocateResult r) {
            if (r.status() == LocateStatus.OK && !r.hits().isEmpty()) {
                locateHit = r.hits().get(0);
                locateText = Names.t(locateHit.verified() ? "test.nearest_verified" : "test.nearest",
                        locateHit.pos().getX(), locateHit.pos().getZ(), locateHit.distance());
            } else if (r.status() == LocateStatus.NONE) {
                locateText = Names.t("test.none_within", LOCATE_RADIUS);
            } else {
                locateText = Names.t("test.locate." + r.status().getSerializedName());
            }
        } else if (reply instanceof S2CRequestFailed f) {
            locateText = f.message();
        }
        refresh();
    }

    private void cancelLocate() {
        if (locateReq != 0) {
            ClientRequests.cancel(locateReq);
            SwNetwork.toServer(new C2SCancel(locateReq));
            locateReq = 0;
        }
    }

    private void teleport() {
        if (locateHit == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            BlockPos p = locateHit.pos();
            ResourceKey<Level> dim = locateDim != null ? locateDim : mc.player.level().dimension();
            mc.player.connection.sendCommand(Teleports.command(dim, p.getX(), String.valueOf(p.getY()), p.getZ())
                    .substring(1));
        }
    }

    // ================================================================ 试放

    /**
     * 玩家面前：往视线水平方向走到结构最近的一边离玩家 2 格。按规则 / 只检查时服务端把这个点当水平中心，
     * 强制放时当最小角（不转不镜像），所以强制模式要再退半个尺寸。只走固定 3 格的话，十来格宽的结构会直接压在玩家身上。
     */
    private static BlockPos inFront(StructureEntry w, PlaceMode m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return BlockPos.ZERO;
        }
        int sx = Math.max(1, w.template().size().getX());
        int sz = Math.max(1, w.template().size().getZ());
        // 按规则时可能随机转 90 度，按长边算
        int half = (Math.max(sx, sz) + 1) / 2;
        Direction d = mc.player.getDirection();
        BlockPos center = mc.player.blockPosition().relative(d, half + 2);
        return m == PlaceMode.FORCE || m == PlaceMode.RAW ? center.offset(-sx / 2, 0, -sz / 2) : center;
    }

    private void place() {
        StructureEntry w = host.working();
        if (w == null || placeReq != 0) {
            return;
        }
        if (placeMode == PlaceMode.RULES && ghost.value()) {
            startGhost(w);
            return;
        }
        sendPlace(inFront(w, placeMode), null, null, placeMode, false);
    }

    private void sendPlace(BlockPos pos, @Nullable net.minecraft.world.level.block.Rotation rot,
                           @Nullable net.minecraft.world.level.block.Mirror mirror, PlaceMode m, boolean confirm) {
        String id = id();
        Draft d = LibraryClientState.get().draft(id);
        int base = d != null ? d.baseRevision() : host.working() == null ? 0 : host.working().revision();
        String json = draftJson();
        outcomeFromDraft = json != null;
        progress = null;
        placeReq = ClientRequests.send(r -> new C2STestPlace(r, id, base, json, pos, rot, mirror, m, confirm),
                reply -> onPlaceReply(reply, pos, rot, mirror, m));
        refresh();
    }

    private void onPlaceReply(Object reply, BlockPos pos, @Nullable net.minecraft.world.level.block.Rotation rot,
                              @Nullable net.minecraft.world.level.block.Mirror mirror, PlaceMode m) {
        if (reply instanceof S2CProgress p) {
            progress = Names.t("test.progress", Math.round(p.fraction() * 100));
            return;
        }
        placeReq = 0;
        progress = null;
        if (reply instanceof S2CPlaceResult r) {
            if (r.outcome().status() == PlaceStatus.NEED_CONFIRM_NO_UNDO) {
                ConfirmModal.open(host.screen(), Names.t("test.no_undo_title"), Names.t("test.no_undo_body"),
                        Names.t("test.no_undo_confirm"), true, null, checked -> sendPlace(pos, rot, mirror, m, true));
            } else {
                outcome = r.outcome();
            }
        } else if (reply instanceof S2CRequestFailed f) {
            host.screen().toasts().show(ToastKind.ERROR, f.message());
        }
        refresh();
    }

    private void undo() {
        if (placeReq != 0) {
            return;
        }
        progress = null;
        placeReq = ClientRequests.send(C2SUndo::new, reply -> {
            if (reply instanceof S2CProgress p) {
                progress = Names.t("test.progress", Math.round(p.fraction() * 100));
                return;
            }
            placeReq = 0;
            progress = null;
            if (reply instanceof S2CPlaceResult r) {
                host.screen().toasts().show(r.outcome().status() == PlaceStatus.PLACED ? ToastKind.OK : ToastKind.WARN,
                        Names.t("test.undo_status." + r.outcome().status().getSerializedName()));
                outcome = null;
            } else if (reply instanceof S2CRequestFailed f) {
                host.screen().toasts().show(ToastKind.ERROR, f.message());
            }
            refresh();
        });
        refresh();
    }

    /** 用虚影摆：关界面，交给预览模块的 GhostPlacement；回包里要确认不可撤销时重新打开结构库问。 */
    private void startGhost(StructureEntry w) {
        Draft d = LibraryClientState.get().draft(w.id());
        Map<String, JsonElement> changes = d != null && d.dirty() ? d.changes() : null;
        String id = w.id();
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        GhostPlacement.start(w, changes, res -> {
            PlaceOutcome o = res.outcome();
            if (o.status() == PlaceStatus.NEED_CONFIRM_NO_UNDO) {
                StructureLibraryScreen lib = new StructureLibraryScreen(id);
                mc.setScreen(lib);
                ConfirmModal.open(lib, Names.t("test.no_undo_title"), Names.t("test.no_undo_body"),
                        Names.t("test.no_undo_confirm"), true, null, checked -> {
                            String json = changes == null ? null : Draft.toJson(changes);
                            ClientRequests.send(r -> new C2STestPlace(r, id, w.revision(), json, res.pos(),
                                    res.rotation(), res.mirror(), PlaceMode.RULES, true), reply -> {
                                if (reply instanceof S2CPlaceResult pr) {
                                    SwClientServices.toasts().show(statusKind(pr.outcome()),
                                            Names.t("test.status." + pr.outcome().status().getSerializedName()),
                                            true);
                                }
                            });
                        });
                return;
            }
            SwClientServices.toasts().show(statusKind(o), outcomeLine(o), true);
        });
    }

    private static ToastKind statusKind(PlaceOutcome o) {
        return switch (o.status()) {
            case PLACED, CHECK_PASSED -> ToastKind.OK;
            case CHECK_FAILED -> ToastKind.WARN;
            default -> ToastKind.ERROR;
        };
    }

    /** 世界提示里放不下逐条结果：一句状态，失败时带第一条没过的原因（多选时前几种没过不算，放下了就不带）。 */
    private static Component outcomeLine(PlaceOutcome o) {
        net.minecraft.network.chat.MutableComponent t = Names.t("test.status." + o.status().getSerializedName());
        boolean success = o.status() == PlaceStatus.PLACED || o.status() == PlaceStatus.CHECK_PASSED;
        for (CheckLine c : success ? List.<CheckLine>of() : o.checks()) {
            if (!c.ok() && !c.isHeader()) {
                t.append(Names.t("overview.summary.sep")).append(Component.translatable(c.reason().langKey()));
                break;
            }
        }
        return t;
    }

    void close() {
        cancelLocate();
        if (placeReq != 0) {
            ClientRequests.cancel(placeReq);
            placeReq = 0;
        }
    }

    // ================================================================ 绘制

    private void paintLocate(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        if (locateText == null) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.textEllipsized(locateText, x, UiText.centerY(y, h, TextRole.CAPTION), w, TextRole.CAPTION,
                    UiTheme.TEXT_SECONDARY);
        }
    }

    private float resultHeight(float w) {
        float lh = UiText.lineHeight(TextRole.CAPTION);
        float h = 0f;
        if (progress != null) {
            h += lh + 2f;
        }
        if (outcome != null) {
            h += lh + 4f;
            if (outcomeFromDraft) {
                h += lh;
            }
            h += outcome.checks().size() * lh;
            if (outcome.box() != null) {
                h += lh;
            }
        }
        return h;
    }

    private void paintResult(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        float lh = UiText.lineHeight(TextRole.CAPTION);
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y;
            if (progress != null) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.text(progress, x, cy, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                cy += lh + 2f;
            }
            if (outcome == null) {
                return;
            }
            PlaceStatus st = outcome.status();
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            int c = st == PlaceStatus.PLACED || st == PlaceStatus.CHECK_PASSED ? UiTheme.SUCCESS
                    : st == PlaceStatus.CHECK_FAILED ? UiTheme.AMBER : UiTheme.DANGER;
            b.quad(x, cy, x + w, cy + b.px(), UiTheme.DIVIDER);
            cy += 3f;
            b.text(Names.t("test.status." + st.getSerializedName()), x, cy, TextRole.CAPTION, c);
            cy += lh;
            if (outcomeFromDraft) {
                b.text(Names.t("test.draft_note"), x, cy, TextRole.CAPTION, UiTheme.AMBER);
                cy += lh;
            }
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            for (CheckLine line : outcome.checks()) {
                Component mark = Component.literal(line.isHeader() ? "▸ " : line.ok() ? "✔ " : "✘ ");
                b.text(mark, x, cy, TextRole.CAPTION, line.isHeader() ? UiTheme.TEXT_SECONDARY
                        : line.ok() ? UiTheme.SUCCESS : UiTheme.DANGER);
                float mw = UiText.width(mark, TextRole.CAPTION);
                Component t = line.label();
                b.textEllipsized(t, x + mw, cy, w - mw, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                cy += lh;
            }
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            BoundingBox box = outcome.box();
            if (box != null) {
                b.text(Names.t("test.range", box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()),
                        x, cy, TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
            }
        }
    }
}
