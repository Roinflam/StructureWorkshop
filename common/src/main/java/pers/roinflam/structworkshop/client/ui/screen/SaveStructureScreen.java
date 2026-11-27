package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.SpawnerBlock;
import net.minecraft.world.level.block.StructureBlock;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.client.preview.PreviewSource;
import pers.roinflam.structworkshop.client.preview.StructurePreview;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwScrollView;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.SwStepSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwTextArea;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.SaveIds;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
import pers.roinflam.structworkshop.client.ui.theme.BookChrome;
import pers.roinflam.structworkshop.client.ui.theme.ClassicPaint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.DialogStrategy;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Fixed;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.ConflictPolicy;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.library.RegionCapturer;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.SaveForm;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.c2s.C2SSaveRequest;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;

/**
 * 保存对话框（设计 10.3、6.3）：浮在世界上的模态框，宽 min(460, W − 16)，窄于 400 时预览挪到表单上面。
 * 左边是客户端世界里的选区预览，右边名称（重名时二选一「另存为新的 / 更新它的模板」）、分类、ID（自动，✎ 可改）、
 * 尺寸和方块数（逐 tick 数完）、立即生成、稀有度、放在、维度、群系，下面一行行警告，技术选项收在「更多选项」里。
 * 更新模式（「用当前选区更新模板」）锁定名称和 ID，只露出抓取相关的选项，发 conflict = OVERWRITE。
 */
public final class SaveStructureScreen extends SwScreen {
    private static final float MAX_W = 460f;
    private static final int SCAN_PER_TICK = 65536;

    /** 上次保存时用的分类、更多选项是否展开，整个游戏进程内记住。 */
    private static String lastCategory = "";
    private static boolean moreOpen;

    static {
        // 上次用的分类跟着分类表走：改名换成新键，失效了回到未分类（设计 15.2「客户端」）
        LibraryClientState.get().addKeyFixer(f -> lastCategory = f.applyOne(lastCategory));
    }

    @Nullable
    private final Screen parent;
    @Nullable
    private final String updateId;
    private final String updateName;
    @Nullable
    private SelectionBox box;

    // 表单状态（重建界面时保留）
    private String name = "";
    private String id = "";
    private boolean idManual;
    private boolean idEditing;
    /** 打开时手里那份列表的代数；之后收到新的一份（或者结构库开着、一直在收推送）才拿它推 ID。 */
    private final int listGenAtOpen;
    private String category = LibraryClientState.get().categoryFix().applyOne(lastCategory);
    private boolean generate = true;
    private Rarity rarity = Rarity.NORMAL;
    private SimplePlace place = SimplePlace.SURFACE;
    private final List<ResourceLocation> dims = new ArrayList<>();
    private final List<String> biomes = new ArrayList<>();
    private final List<String> excludeBiomes = new ArrayList<>();
    private boolean updateExisting;
    private String description = "";
    private final List<String> tags = new ArrayList<>();
    private CaptureAir air = CaptureAir.SMART;
    private EntityFilter entities = EntityFilter.NONE;
    private final List<String> ignore = new ArrayList<>();
    private int sink = -1;
    private boolean stripStructureBlocks = true;

    // 数方块
    @Nullable
    private BoundingBox scanBox;
    private long scanIndex;
    private long blocks;
    private int blockEntities;
    private int containers;
    private int spawners;
    private int commandBlocks;
    private int structureBlocks;
    private boolean unloaded;
    private boolean scanDone;
    /** 选区里除玩家、掉落物、经验球外的实体数（客户端看得到的）；-1 = 统计不到。 */
    private int entityCount = -1;
    private int entityCountAge;

    // 提交
    private int req;
    @Nullable
    private Component progress;
    @Nullable
    private Component error;
    private final List<Component> serverErrors = new ArrayList<>();

    // 控件
    private Box root;
    private SwScrollView scroll;
    private SwButton saveButton;
    private SwButton cancelButton;
    private SwIconButton closeButton;
    private StructurePreview preview;
    private SwTextField nameField;
    private SwTextField idField;
    @Nullable
    private SwPanel entityHint;
    private Paint hintAsk;
    private Paint hintSpawner;
    private HRow hintAskRow;
    private HRow hintDoneRow;
    /** 点过提示里的「一起保存」：之后提示框留着显示确认，而不是直接消失。 */
    private boolean hintAccepted;
    /** 点了「更多选项」：重建界面后滚到实体那一项。 */
    private boolean revealEntities;
    private boolean revealStatus;
    private SwWidget statusPaint;
    @Nullable
    private SwDropdown<EntityFilter> entitiesDd;
    @Nullable
    private FieldRow entitiesRow;
    @Nullable
    private SwWidget entitiesBookRow;
    private SwDropdown<String> categoryDd;

    private SaveStructureScreen(@Nullable Screen parent, @Nullable String updateId, String updateName) {
        super(Names.t(updateId == null ? "save.title" : "save.update_title", updateName));
        this.parent = parent;
        this.updateId = updateId;
        this.updateName = updateName;
        this.box = SwClientServices.selection().current();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            dims.add(mc.level.dimension().location());
        }
        if (updateId != null) {
            name = updateName;
            id = updateId;
            idManual = true;
        }
        LibraryClientState st = LibraryClientState.get();
        // 结构库没开着时手里的列表可能是旧的（或者根本没有），打开就重新取一份摘要
        if (!st.subscribed() && !st.loading()) {
            st.requestList();
        }
        listGenAtOpen = st.listGen();
        startScan();
    }

    /** 新建：从结构库或选区杖打开。 */
    public static SaveStructureScreen forNew(@Nullable Screen parent) {
        return new SaveStructureScreen(parent, null, "");
    }

    /** 用当前选区更新某个结构的模板。 */
    public static SaveStructureScreen forUpdate(StructureLibraryScreen parent, String id, String name) {
        return new SaveStructureScreen(parent, id, name);
    }

    private boolean updateMode() {
        return updateId != null;
    }

    /** 连接状态变了（权限、断线）：重排按钮状态。 */
    public void onSessionChanged() {
        refresh();
    }

    // ================================================================ 数方块

    private void startScan() {
        scanBox = box != null && box.complete() ? box.box() : null;
        scanIndex = 0;
        blocks = 0;
        blockEntities = containers = spawners = commandBlocks = structureBlocks = 0;
        unloaded = false;
        scanDone = scanBox == null;
    }

    private void scanStep() {
        ClientLevel level = Minecraft.getInstance().level;
        BoundingBox b = scanBox;
        if (scanDone || b == null || level == null || box == null || !level.dimension().equals(box.dim())) {
            scanDone = true;
            return;
        }
        long sx = b.getXSpan();
        long sy = b.getYSpan();
        long sz = b.getZSpan();
        long total = sx * sy * sz;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        long end = Math.min(total, scanIndex + SCAN_PER_TICK);
        for (long i = scanIndex; i < end; i++) {
            int x = b.minX() + (int) (i % sx);
            int z = b.minZ() + (int) ((i / sx) % sz);
            int y = b.minY() + (int) (i / (sx * sz));
            if (!level.hasChunk(x >> 4, z >> 4)) {
                unloaded = true;
                continue;
            }
            pos.set(x, y, z);
            BlockState s = level.getBlockState(pos);
            if (s.isAir()) {
                continue;
            }
            blocks++;
            if (s.hasBlockEntity()) {
                blockEntities++;
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof Container) {
                    containers++;
                }
            }
            if (s.getBlock() instanceof SpawnerBlock) {
                spawners++;
            } else if (s.getBlock() instanceof CommandBlock) {
                commandBlocks++;
            } else if (s.getBlock() instanceof StructureBlock) {
                structureBlocks++;
            }
        }
        scanIndex = end;
        scanDone = end >= total;
    }

    // ================================================================ 校验 / 警告

    private Set<String> takenIds() {
        Set<String> out = new HashSet<>();
        for (EntrySummary s : LibraryClientState.get().summaries()) {
            out.add(s.id());
        }
        return out;
    }

    @Nullable
    private EntrySummary sameName() {
        if (updateMode() || name.isBlank()) {
            return null;
        }
        return SaveIds.sameName(name, LibraryClientState.get().summaries());
    }

    /** 手里的列表能不能拿来推 ID：结构库开着（一直在收推送），或者打开以后收到过一份新的。 */
    private boolean listFresh() {
        LibraryClientState st = LibraryClientState.get();
        return st.loaded() && (st.subscribed() || st.listGen() > listGenAtOpen);
    }

    /**
     * 保存时发的 ID。列表还没到时不自己编号（会和已有的 structure_001 撞上），发空串交给服务端分配；
     * 名称能推出 slug 的照样先给出来，撞了服务端会换。
     */
    private String effectiveId() {
        if (idManual) {
            return id;
        }
        if (!listFresh() && SaveIds.slug(name).isEmpty()) {
            return "";
        }
        return SaveIds.suggest(name, takenIds());
    }

    /** 挡住保存的问题；null = 可以保存。 */
    @Nullable
    private Component blocker() {
        Minecraft mc = Minecraft.getInstance();
        Limits lim = ClientSession.limits();
        if (!ClientSession.can(Perm.EDIT)) {
            return Names.t("library.need_edit");
        }
        if (box == null || !box.complete()) {
            return Names.t("save.warn.incomplete");
        }
        if (mc.level != null && !mc.level.dimension().equals(box.dim())) {
            return Names.t("save.warn.wrong_dim", Names.dim(box.dim().location()));
        }
        Vec3i size = box.size();
        int axis = Math.max(size.getX(), Math.max(size.getY(), size.getZ()));
        if (axis > lim.maxAxis() || box.volume() > lim.maxVolume()) {
            return Names.t("save.warn.too_big", lim.maxAxis(), Names.grouped(lim.maxVolume()));
        }
        if (!updateMode() && name.isBlank()) {
            return Names.t("save.need_name");
        }
        String eid = effectiveId();
        if (!(eid.isEmpty() && !idManual) && !SaveIds.validId(eid)) {
            return Component.translatable("structworkshop.valid.bad_id");
        }
        if (!updateMode() && idManual && takenIds().contains(eid) && !updateExisting) {
            return Names.t("detail.id_taken");
        }
        return null;
    }

    private List<Component> warnings() {
        List<Component> out = new ArrayList<>();
        if (box == null || !box.complete()) {
            return out;
        }
        Vec3i size = box.size();
        int horiz = Math.max(size.getX(), size.getZ());
        int natural = ClientSession.limits().naturalMaxHorizontal();
        if (horiz > natural) {
            out.add(Names.t("save.warn.natural", natural));
        } else if (horiz > 128) {
            out.add(Names.t("save.warn.large"));
        }
        if (containers > 0) {
            out.add(Names.t("save.warn.containers", containers));
        }
        if (spawners > 0) {
            out.add(Names.t("save.warn.spawners", spawners));
        }
        if (commandBlocks > 0) {
            out.add(Names.t("save.warn.command_blocks", commandBlocks));
        }
        if (unloaded) {
            out.add(Names.t("save.warn.unloaded"));
        }
        return out;
    }

    // ================================================================ 界面

    /** 保存框整张是表单：配置热改的主题等关了框再换（规格 6.4 第 7 条）。 */
    @Override
    protected boolean defersThemeSwitch() {
        return true;
    }

    @Override
    protected void buildLayout(float w, float h) {
        clearSw();
        sameRows.clear();
        classicWide = false;
        classicWarn = null;
        classicStatus = null;
        advSave = false;
        advWarn = null;
        advStatus = null;
        statusPaint = null;
        root = addSw(new Box() {
            @Override
            protected void layout() {
                layoutCard();
            }

            @Override
            protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
                drawCard(g);
            }
        });
        SwPanel form = new SwPanel().gap(UiTheme.S3).padding(0f);
        // 加入顺序就是 Tab 顺序：正文 → 取消 → 保存 → 关闭钮，和弹窗一样
        scroll = root.add(new SwScrollView(form));
        cancelButton = root.add(new SwButton(Names.t("confirm.cancel"), SwButton.Style.SECONDARY, this::onClose));
        saveButton = root.add(new SwButton(Names.t(updateMode() ? "save.update" : "save.save"), SwButton.Style.PRIMARY,
                this::submit));
        closeButton = root.add(new SwIconButton(UiIcon.CLOSE, Names.t("confirm.cancel"), this::onClose));

        float cardW = Math.min(MAX_W, w - 16f);
        boolean stacked = cardW < 400f;
        preview = new StructurePreview();
        preview.setToolbar(false);
        if (box != null && box.complete()) {
            preview.setSource(PreviewSource.ofClientLevel(box));
        }
        previewH = stacked ? 120f : 150f;
        if (book()) {
            previewH = BK_PLATE;
            preview.setPlain(true);
            previewBox = new Fixed(preview, previewH) {
                @Override
                protected void layout() {
                    preview.bounds(fx() + 1f, fy() + 1f, fw() - 2f, fh() - 2f);
                }

                @Override
                protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
                    try (UiBatch b = UiBatch.begin(g)) {
                        Ui.paint(b, Part.PREVIEW_FRAME, PartState.NORMAL, fx(), fy(), fw(), fh());
                    }
                }
            };
            form.gap(0f);
            buildBook(form);
        } else if (classicNarrow(w)) {
            buildClassicNarrow(form);
        } else if (Ui.skin().plainControls()) {
            buildClassicWide(form);
        } else if (Ui.skin() instanceof AdvancementSkin) {
            buildAdvancement(form);
        } else if (stacked) {
            previewBox = new Fixed(preview, previewH);
            form.add(previewBox);
            buildForm(form);
        } else {
            previewBox = new Fixed(preview, previewH);
            HRow top = form.add(new HRow().gap(UiTheme.S4));
            top.add(previewBox, 150f);
            SwPanel right = top.add(new SwPanel().gap(UiTheme.S3), -1f);
            buildHead(right);
            SwPanel rest = form.add(new SwPanel().gap(UiTheme.S3));
            buildRest(rest);
        }
        root.bounds(0, 0, w, h);
        refresh();
    }

    private void buildForm(SwPanel p) {
        buildHead(p);
        buildRest(p);
    }

    // ================================================================ 经典菜单窄窗口

    /** 经典菜单窄窗口照原型排成一栏：宽同按钮排（两个 150 隔 8），居中；预览 72 高，下面一行灰字尺寸，再往下是表单。 */
    private static final float CL_COL_W = 308f, CL_PREVIEW_H = 72f, CL_TOP = 6f;

    private static boolean classicNarrow(float w) {
        return Ui.skin().plainControls() && w < 560f;
    }

    private Fixed classicPreviewBox() {
        preview.setPlain(true);
        return new Fixed(preview, previewH) {
            @Override
            protected void layout() {
                preview.bounds(fx() + 1f, fy() + 1f, fw() - 2f, fh() - 2f);
            }

            @Override
            protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Ui.paint(b, Part.PREVIEW_FRAME, PartState.NORMAL, fx(), fy(), fw(), fh());
                }
            }
        };
    }

    @Nullable
    private Component classicSizeText() {
        if (box == null || !box.complete()) {
            return null;
        }
        Vec3i sz = box.size();
        return Component.literal(sz.getX() + " × " + sz.getY() + " × " + sz.getZ());
    }

    private void buildClassicNarrow(SwPanel form) {
        previewH = CL_PREVIEW_H;
        previewBox = classicPreviewBox();
        SwPanel col = new SwPanel().gap(UiTheme.S3).padding(0f);
        form.add(new Box() {
            {
                add(col);
            }

            @Override
            protected void layout() {
                float cw = Math.min(CL_COL_W, fw());
                // 按滚动条左边居中：正文宽比滚动条左边多出 2
                col.bounds((float) Math.floor(fx() + Math.max(0f, fw() - 2f - cw) / 2f), fy(), cw, fh());
            }

            @Override
            public float preferredHeight(float width) {
                return col.preferredHeight(Math.min(CL_COL_W, width));
            }
        });
        col.add(Paint.fixed(CL_TOP - UiTheme.S3, (g, x, y, w, h, mx, my, hov) -> {
        }));
        SwPanel top = col.add(new SwPanel().gap(3f).padding(0f));
        top.add(previewBox);
        top.add(Paint.fixed(UiText.lineHeight(TextRole.BODY), (g, x, y, w, h, mx, my, hov) -> {
            // 字形高 8，行高 9：往下 1 让字和预览框隔 4（原型）
            paintCentered(g, classicSizeText(), x, (float) Math.floor(y) + 1f, w);
        }));
        buildHead(col);
        buildClassicRest(col);
    }

    private static void paintCentered(GuiGraphics g, @Nullable Component t, float x, float y, float w) {
        if (t == null) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            float tw = UiText.width(t, TextRole.BODY);
            b.text(t, (float) Math.floor(x + (w - tw) / 2f), y, TextRole.BODY, Ui.text(Tone.SECONDARY));
        }
    }

    // ================================================================ 经典菜单宽窗口

    /**
     * 原型：预览见方（最大 200，比正文区矮 12 时跟着收）在左，隔 16 是 308 宽的表单和 6 宽滚动条，整组在屏上居中；
     * 只有表单滚动，预览不动。预览不进滚动区，由 layoutClassicWide 直接摆。
     */
    private static final float CL_PREVIEW_MAX = 200f, CL_PREVIEW_GAP = 16f, CL_BAR = 6f;

    private boolean classicWide;

    private void buildClassicWide(SwPanel form) {
        classicWide = true;
        previewH = CL_PREVIEW_MAX;
        previewBox = root.add(classicPreviewBox());
        form.add(Paint.fixed(CL_TOP - UiTheme.S3, (g, x, y, w, h, mx, my, hov) -> {
        }));
        buildHead(form);
        buildClassicRest(form);
    }

    private void layoutClassicWide(int s) {
        DialogStrategy.Box bx = computeShell(s);
        shell = bx;
        Rect body = bx.body();
        int p = (int) Math.max(0f, Math.min(CL_PREVIEW_MAX, (float) Math.floor(body.h()) - 12f));
        int grp = p + (int) (CL_PREVIEW_GAP + CL_COL_W + CL_BAR);
        int gx = (int) root.fx() + Math.floorDiv((int) Math.floor(root.fw()) - grp, 2);
        previewH = p;
        previewBox.height(p);
        previewBox.bounds(gx, body.y() + CL_TOP, p, p);
        // 经典的滚动条让出 8（6 宽黑槽 + 2），表单正好 308
        scroll.bounds(gx + p + CL_PREVIEW_GAP, body.y(), CL_COL_W + CL_BAR + 2f, body.h());
        SwModal.set(closeButton, bx.close());
        SwModal.set(cancelButton, bx.buttons().get(0));
        SwModal.set(saveButton, bx.buttons().get(1));
    }

    // ================================================================ 经典菜单的下半张表单（两种宽度共用）

    @Nullable
    private Paint classicWarn;
    @Nullable
    private Paint classicStatus;

    /** 原型：立即生成复选框、带字稀有度滑条 + 图例、「放在」下拉、维度 / 群系各半行、警告行、「更多选项…」整行开关按钮。 */
    private void buildClassicRest(SwPanel p) {
        buildEntityHint(p);
        if (!updateMode()) {
            SwToggle gen = new SwToggle(Names.t("save.generate"), generate, v -> generate = v);
            HRow genRow = p.add(new HRow());
            genRow.add(gen, gen.preferredWidth());

            List<Component> labels = new ArrayList<>();
            int[] colors = new int[Rarity.values().length];
            for (Rarity r : Rarity.values()) {
                labels.add(Component.translatable(r.langKey()));
                colors[r.ordinal()] = Ui.palette().rarity(r.ordinal());
            }
            // 原型图例行高 10，滑条按字的行高 9 排，补 1 让下面几行对上
            SwPanel rarityBox = p.add(new SwPanel().gap(0f).padding(0f));
            rarityBox.add(new SwStepSlider(labels, colors, rarity.ordinal(),
                    i -> rarity = Rarity.values()[Math.max(0, i)]).captioned(Names.t("simple.rarity")));
            rarityBox.add(Paint.fixed(1f, (g, x, y, w, h, mx, my, hov) -> {
            }));

            List<SwDropdown.Option<SimplePlace>> places = new ArrayList<>();
            for (SimplePlace sp : SimplePlace.values()) {
                places.add(SwDropdown.Option.of(sp, Names.place(sp)));
            }
            SwPanel placeBox = p.add(new SwPanel().gap(0f).padding(0f));
            placeBox.add(SimpleGenTab.classicLabel(Names.t("simple.place"), null));
            placeBox.add(new SwDropdown<>(places, place, v -> place = v == null ? SimplePlace.SURFACE : v));

            HRow where = p.add(new HRow().gap(UiTheme.S4));
            classicWhereHalf(where, this::dimsText, Names.t("save.change_dims"), () -> DimensionPicker.open(this,
                    dims, List.of(), (in, ex) -> {
                        dims.clear();
                        dims.addAll(in);
                    }, false));
            classicWhereHalf(where, this::biomesText, Names.t("save.change_biomes"), () -> BiomePickerModal.open(
                    this, biomes, excludeBiomes, (in, ex) -> {
                        biomes.clear();
                        biomes.addAll(in);
                        excludeBiomes.clear();
                        excludeBiomes.addAll(ex);
                    }));
        }

        classicWarn = p.add(new Paint(this::classicWarningsHeight, this::paintClassicWarnings));

        SwPanel more = new SwPanel().gap(UiTheme.S3).padding(0f);
        if (!updateMode()) {
            SwButton[] moreBtn = new SwButton[1];
            moreBtn[0] = p.add(new SwButton(classicMoreLabel(), SwButton.Style.SECONDARY, () -> {
                moreOpen = !moreOpen;
                more.visible = moreOpen;
                moreBtn[0].label(classicMoreLabel()).selected(moreOpen);
            }).selected(moreOpen));
            more.visible = moreOpen;
        }
        p.add(more);
        buildMore(more);
        classicStatus = p.add(new Paint(this::statusHeight, this::paintClassicStatus));
        statusPaint = classicStatus;
        p.add(Paint.fixed(2f, (g, x, y, w, h, mx, my, hov) -> {
        }));
    }

    /** 原型：标签「ID」在上，下面输入框（比整行窄 54）+ 靠右的「自动」复选框；勾着时输入框灰掉、跟着名称变。 */
    private void buildClassicId(SwPanel p) {
        idField = new SwTextField(Names.t("save.id_server"), 64, v -> {
            id = v.trim();
            idManual = true;
            refresh();
        });
        idField.filter(s -> s.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_'
                || c == '.' || c == '-'));
        idField.setValue(effectiveId());
        idField.enabled(idManual);
        SwToggle auto = new SwToggle(Names.t("save.id_auto"), !idManual, v -> {
            idManual = !v;
            id = idManual ? effectiveIdAuto() : "";
            idField.setValue(idManual ? id : effectiveId());
            idField.enabled(idManual);
            if (idManual) {
                idField.focus();
            }
            refresh();
        });
        SwPanel idBox = p.add(new SwPanel().gap(0f).padding(0f));
        idBox.add(SimpleGenTab.classicLabel(Component.literal("ID"), null));
        HRow row = idBox.add(new HRow());
        row.add(idField, CL_COL_W - 54f);
        row.add(Paint.fixed(20f, (g, x, y, w, h, mx, my, hov) -> {
        }), -1f);
        row.add(auto, auto.preferredWidth());
    }

    /** 关掉「自动」那一刻输入框里留着当时自动给的 ID，接着改。 */
    private String effectiveIdAuto() {
        boolean was = idManual;
        idManual = false;
        String s = effectiveId();
        idManual = was;
        return s;
    }

    private Component classicMoreLabel() {
        return moreOpen ? Names.t("save.more") : Names.t("save.more").copy().append("…");
    }

    /** 半行：白字说明靠左（放不下省略），按钮靠右，最窄 56（原型），英文长了按字宽放。 */
    private void classicWhereHalf(HRow row, java.util.function.Supplier<Component> text, Component button,
            Runnable onClick) {
        HRow half = row.add(new HRow().gap(UiTheme.S1), -1f);
        half.add(new Paint(w -> 20f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(text.get(), x, UiText.centerY(y, h, TextRole.BODY), w, TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
            }
        }), -1f);
        SwButton btn = new SwButton(button, SwButton.Style.SECONDARY, onClick);
        half.add(btn, Math.max(56f, (float) Math.ceil(UiText.width(button, TextRole.BODY)) + 8f));
    }

    /** 每条一行：6×22 的原版感叹号（黄 = 留意、红 = 挡住保存），隔 6 写字，字按 10 的行高竖直居中。 */
    private static final float CL_WARN_W = 6f, CL_WARN_H = 22f, CL_WARN_GAP = 6f, CL_LINE = 10f;

    private float classicWarnRowH(List<?> lines) {
        return Math.max(CL_WARN_H, lines.size() * CL_LINE);
    }

    private float classicWarningsHeight(float w) {
        float h = 0f;
        for (Component c : warningLines()) {
            if (h > 0f) {
                h += UiTheme.S1;
            }
            h += classicWarnRowH(UiText.wrap(c, w - CL_WARN_W - CL_WARN_GAP, TextRole.BODY));
        }
        return h;
    }

    private void paintClassicWarnings(GuiGraphics g, float x, float y, float w, float h, float mx, float my,
            boolean hov) {
        Component block = blocker();
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y;
            for (Component c : warningLines()) {
                boolean err = c == block;
                var lines = UiText.wrap(c, w - CL_WARN_W - CL_WARN_GAP, TextRole.BODY);
                float rh = classicWarnRowH(lines);
                ClassicPaint.issue(b, err, (int) x, (int) (cy + (float) Math.floor((rh - CL_WARN_H) / 2f)));
                float ty = cy + (float) Math.floor((rh - lines.size() * CL_LINE) / 2f) + 1f;
                for (var line : lines) {
                    b.text(line, x + CL_WARN_W + CL_WARN_GAP, ty, TextRole.BODY,
                            Ui.text(err ? Tone.DANGER : Tone.WARNING));
                    ty += CL_LINE;
                }
                cy += rh + UiTheme.S1;
            }
        }
    }

    /** 保存进度和失败原因；失败原因来自 handleResult（服务端给了 errors 就用它，没给才用状态文字）。 */
    private void paintClassicStatus(GuiGraphics g, float x, float y, float w, float h, float mx, float my,
            boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y;
            for (Component c : statusLines()) {
                var lines = UiText.wrap(c, w, TextRole.CAPTION);
                b.lines(lines, x, cy, TextRole.CAPTION, Ui.text(c == progress ? Tone.SECONDARY : Tone.DANGER));
                cy += lines.size() * UiText.lineHeight(TextRole.CAPTION);
            }
        }
    }

    /** 经典菜单把尺寸和方块数写在标题下一行（原型 y = 21），表单里不再重复。 */
    private void paintClassicSubtitle(GuiGraphics g, DialogStrategy.Box bx) {
        if (bx.header().h() <= 0f) {
            return;
        }
        Component t = sizeLine();
        try (UiBatch b = UiBatch.begin(g)) {
            net.minecraft.util.FormattedCharSequence seq = UiText.ellipsize(t, bx.title().w(), TextRole.BODY);
            float tw = UiText.width(seq, TextRole.BODY);
            b.text(seq, (float) Math.floor(bx.title().x() + (bx.title().w() - tw) / 2f), 21f, TextRole.BODY,
                    Ui.style(Tone.SECONDARY, pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME));
        }
    }

    /** 名称、重名提示、分类、ID、尺寸一行。 */
    private void buildHead(SwPanel p) {
        newNameField();
        FieldRow nameRow = p.add(new FieldRow(Names.t("save.name"), nameField).layout(FieldRow.Layout.STACKED));
        if (updateMode()) {
            nameField.readOnly(true);
        }
        nameRow.compact(true);

        if (!updateMode()) {
            SwSegmented<Boolean> same = newSameSegmented();
            Paint sameLabel = new Paint(w -> UiText.lineHeight(TextRole.CAPTION), (g, x, y, w, h, mx, my, hov) -> {
                EntrySummary s = sameName();
                if (s == null) {
                    return;
                }
                try (UiBatch b = UiBatch.begin(g)) {
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    b.icon(UiIcon.WARNING, x, y + 1f, UiTheme.ICON_SMALL, UiTheme.AMBER);
                    b.textEllipsized(Names.t("save.same_name", s.name()), x + 12f, y, w - 12f, TextRole.CAPTION,
                            UiTheme.AMBER);
                }
            });
            SwPanel sameBox = p.add(new SwPanel().gap(UiTheme.S1));
            sameBox.add(sameLabel);
            sameBox.add(same);
            sameRows.add(sameBox);

            newCategoryDropdown();
            p.add(new FieldRow(Names.param("meta.category"), categoryDd).compact(true).stackWhenPlain(true));

            if (Ui.skin().plainControls()) {
                buildClassicId(p);
                return;
            }
            newIdField();
            HRow idRow = p.add(new HRow().gap(UiTheme.S2));
            Paint idText = idRow.add(Paint.fixed(UiTheme.H_SM, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    b.text(Component.literal("ID"), x, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                            UiTheme.TEXT_TERTIARY);
                    String eid = effectiveId();
                    b.textEllipsized(eid.isEmpty() ? Names.t("save.id_server") : Component.literal(eid), x + 18f,
                            UiText.centerY(y, h, TextRole.CAPTION), w - 18f, TextRole.CAPTION,
                            eid.isEmpty() ? UiTheme.TEXT_TERTIARY : UiTheme.TEXT_SECONDARY);
                }
            }), -1f);
            idText.visible = !idEditing;
            idRow.add(idField, -1f);
            idField.visible = idEditing;
            idRow.add(new SwButton(Names.t(idManual ? "save.id_manual" : "save.id_auto"), SwButton.Style.GHOST,
                    this::toggleIdEdit).icon(UiIcon.EDIT).size(SwButton.Size.SM));
        }

        if (Ui.skin().plainControls()) {
            return;
        }
        p.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION) + 2f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(sizeLine(), x, y, w, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
            }
        }));
    }

    private void newNameField() {
        nameField = new SwTextField(Names.t("save.name.hint"), 48, v -> {
            name = v;
            refresh();
        });
        nameField.setValue(name);
        nameField.onSubmit(v -> submit());
    }

    private SwSegmented<Boolean> newSameSegmented() {
        SwSegmented<Boolean> same = new SwSegmented<>(List.of(
                SwDropdown.Option.of(false, Names.t("save.save_new")),
                SwDropdown.Option.of(true, Names.t("save.update_template"))), updateExisting, v -> {
            updateExisting = v != null && v;
            refresh();
        });
        same.fitContent(true);
        return same;
    }

    private void newCategoryDropdown() {
        categoryDd = new SwDropdown<>(categoryOptions(), category, v -> {
            if (CategoryNames.NEW.equals(v)) {
                categoryDd.setValue(category, false);
                TextPromptModal.open(this, Names.t("overview.new_category"), Names.t("param.meta.category"), "",
                        null, List.of(), s -> CategoryNames.check(s, null), s -> CategoryNames.create(s, key -> {
                            category = key;
                            categoryDd.setOptions(categoryOptions());
                            categoryDd.setValue(category, false);
                        }));
                return;
            }
            category = v == null ? "" : v;
        });
    }

    private void newIdField() {
        idField = new SwTextField(Component.empty(), 64, v -> {
            id = v.trim();
            idManual = true;
            refresh();
        });
        idField.filter(s -> s.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_'
                || c == '.' || c == '-'));
    }

    private void toggleIdEdit() {
        idEditing = !idEditing;
        if (idEditing) {
            id = effectiveId();
            idField.setValue(id);
            idManual = true;
            idField.focus();
        } else if (id.isBlank()) {
            idManual = false;
        }
        rebuildWidgets();
    }

    // ================================================================ 进度

    /**
     * 进度主题照原型 renderSave：框宽 min(界面宽 − 16, 420)、高 min(界面高 − 8, 340)，凹槽里从 7 起是滚动区。
     * 顶上一块高 92：左边预览（内容宽 ≥ 330 时 92 见方，否则 68），隔 8 是「名称 / 分类 / ID」三行（行距 24、
     * 标签白字 24 宽），再下面一行尺寸说明框；隔 4 是「生成」一节和能收起的「更多选项」。
     */
    private static final float ADV_W = 420f, ADV_H = 340f, ADV_TOP_H = 92f, ADV_ROW = 24f, ADV_CTRL_H = 20f,
            ADV_LABEL_W = 24f, ADV_BUTTON_MIN = 72f;

    private boolean advSave;
    @Nullable
    private Paint advWarn;
    @Nullable
    private Paint advStatus;
    @Nullable
    private SwStepSlider advRarity;
    private final List<SwWidget> advGenDependents = new ArrayList<>();

    private void buildAdvancement(SwPanel form) {
        advSave = true;
        advGenDependents.clear();
        form.gap(4f);
        preview.setPlain(true);
        previewBox = new Fixed(preview, ADV_TOP_H) {
            @Override
            protected void layout() {
                preview.bounds(fx() + 2f, fy() + 2f, fw() - 4f, fh() - 4f);
            }

            @Override
            protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Ui.paint(b, Part.SECTION_BODY, PartState.NORMAL, fx(), fy(), fw(), fh());
                }
            }
        };

        List<SwWidget> rows = new ArrayList<>();
        newNameField();
        if (updateMode()) {
            nameField.readOnly(true);
        }
        float lw = advLabelW();
        rows.add(new AdvancementField(Names.t("save.name"), nameField).label(lw, Tone.PRIMARY));
        if (!updateMode()) {
            newCategoryDropdown();
            rows.add(new AdvancementField(Names.param("meta.category"), categoryDd).label(lw, Tone.PRIMARY));
            rows.add(new AdvancementField(Component.literal("ID"), buildAdvId()).label(lw, Tone.PRIMARY));
        }
        Paint info = new Paint(w -> ADV_CTRL_H, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float x0 = (float) Math.floor(x), y0 = (float) Math.floor(y);
                Ui.paint(b, Part.SECTION_BODY, PartState.NORMAL, x0, y0, (float) Math.floor(w), ADV_CTRL_H);
                b.textEllipsized(sizeLine(), x0 + 6f, y0 + 6f, (float) Math.floor(w) - 12f, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
        });
        form.add(new Box() {
            {
                add(previewBox);
                rows.forEach(this::add);
                add(info);
            }

            @Override
            public float preferredHeight(float width) {
                return ADV_TOP_H;
            }

            @Override
            protected void layout() {
                float x = (float) Math.floor(fx());
                float y = (float) Math.floor(fy());
                float w = (float) Math.floor(fw());
                float pv = w >= 330f ? ADV_TOP_H : 68f;
                float fx = pv + 8f;
                previewBox.bounds(x, y, pv, pv);
                float ry = y;
                for (SwWidget r : rows) {
                    r.bounds(x + fx, ry, w - fx, ADV_CTRL_H);
                    ry += ADV_ROW;
                }
                info.bounds(x + fx, y + ADV_TOP_H - ADV_CTRL_H, w - fx, ADV_CTRL_H);
            }
        });

        SwPanel sec = form.add(new SwPanel() {
            @Override
            public float preferredHeight(float width) {
                padding(AdvancementSections.SIDE, AdvancementSections.topPadding(this));
                return super.preferredHeight(width);
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                padding(AdvancementSections.SIDE, AdvancementSections.topPadding(this));
                AdvancementSections.paint(g, this);
                super.draw(g, mx, my, pt);
            }
        }.gap(4f));
        buildEntityHint(sec);
        if (!updateMode()) {
            sec.add(advSameBox());
            sec.add(DetailTab.section(Names.t("tab.generation")));
            sec.add(new SwCheckbox(Names.t("save.generate"), generate, v -> {
                generate = v;
                syncAdvGen();
            }).square(20f, 6f));
            sec.add(advRule());
            sec.add(new AdvancementField(Names.t("simple.rarity"), advRarityBox()).labelTop(9f));

            List<SwDropdown.Option<SimplePlace>> places = new ArrayList<>();
            for (SimplePlace sp : SimplePlace.values()) {
                places.add(SwDropdown.Option.of(sp, Names.place(sp)));
            }
            HRow placeRow = new HRow();
            advGenDependents.add(placeRow.add(new SwDropdown<>(places, place,
                    v -> place = v == null ? SimplePlace.SURFACE : v), 96f));
            sec.add(new AdvancementField(Names.t("simple.place"), placeRow));

            SwPanel where = new SwPanel().gap(4f).padding(0f);
            HRow whereButtons = where.add(new HRow().gap(2f));
            advGenDependents.add(whereButtons.add(new SwButton(Names.t("save.change_dims"), SwButton.Style.SECONDARY,
                    () -> DimensionPicker.open(this, dims, List.of(), (in, ex) -> {
                        dims.clear();
                        dims.addAll(in);
                    }, false))));
            advGenDependents.add(whereButtons.add(new SwButton(Names.t("save.change_biomes"),
                    SwButton.Style.SECONDARY, () -> BiomePickerModal.open(this, biomes, excludeBiomes, (in, ex) -> {
                        biomes.clear();
                        biomes.addAll(in);
                        excludeBiomes.clear();
                        excludeBiomes.addAll(ex);
                    }))));
            whereButtons.add(Paint.fixed(ADV_CTRL_H, (g, x, y, w, h, mx, my, hov) -> {
            }), -1f);
            where.add(Paint.fixed(8f, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    b.textEllipsized(dimsText().copy().append(" · ").append(biomesText()), (float) Math.floor(x),
                            (float) Math.floor(y), w, TextRole.BODY, Ui.text(generate ? Tone.PRIMARY : Tone.DISABLED));
                }
            }));
            sec.add(new AdvancementField(Names.t("simple.where"), where));
        }
        advWarn = sec.add(new Paint(this::advWarningsHeight, this::paintAdvWarnings));
        advStatus = sec.add(new Paint(this::advStatusHeight, this::paintAdvStatus));
        statusPaint = advStatus;

        SwPanel more = new SwPanel().gap(4f).padding(0f);
        if (!updateMode()) {
            sec.add(DetailTab.collapsible(Names.t("save.more"), moreOpen, v -> {
                moreOpen = v;
                more.visible = v;
            }));
            more.visible = moreOpen;
        }
        sec.add(more);
        buildMore(more);
        syncAdvGen();
    }

    /** 英文的「Category」比原型的 24 宽，标签列按三项里最宽的撑开。 */
    private float advLabelW() {
        float w = ADV_LABEL_W;
        for (Component c : List.of(Names.t("save.name"), Names.param("meta.category"), Component.literal("ID"))) {
            w = Math.max(w, AdvancementField.width(c));
        }
        return w;
    }

    /** ID 输入框 + 隔 4 的「自动」复选框；勾着时输入框灰掉、跟着名称走（tick 里同步）。 */
    private HRow buildAdvId() {
        idField = new SwTextField(Names.t("save.id_server"), 64, v -> {
            id = v.trim();
            idManual = true;
            refresh();
        });
        idField.filter(s -> s.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_'
                || c == '.' || c == '-'));
        idField.setValue(effectiveId());
        idField.enabled(idManual);
        SwCheckbox auto = new SwCheckbox(Names.t("save.id_auto"), !idManual, v -> {
            idManual = !v;
            id = idManual ? effectiveIdAuto() : "";
            idField.setValue(idManual ? id : effectiveId());
            idField.enabled(idManual);
            if (idManual) {
                idField.focus();
            }
            refresh();
        }).square(20f, 6f);
        HRow row = new HRow().gap(4f);
        row.add(idField, -1f);
        row.add(auto, auto.preferredWidth());
        return row;
    }

    private SwPanel advSameBox() {
        SwPanel box = new SwPanel().gap(4f).padding(0f);
        box.add(Paint.fixed(8f, (g, x, y, w, h, mx, my, hov) -> {
            EntrySummary s = sameName();
            if (s == null) {
                return;
            }
            try (UiBatch b = UiBatch.begin(g)) {
                float x0 = (float) Math.floor(x), y0 = (float) Math.floor(y);
                float iw = AdvancementPaint.issue(b, false, x0 + 2f, y0);
                b.textEllipsized(Names.t("save.same_name", s.name()), x0 + 2f + iw + 6f, y0, w - iw - 8f,
                        TextRole.BODY, Ui.text(Tone.WARNING));
            }
        }));
        box.add(newSameSegmented());
        sameRows.add(box);
        return box;
    }

    /** 原型 .hr：上下各空 5、2 高凹线；块距 4 已占掉 4。 */
    private static Paint advRule() {
        return Paint.fixed(4f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float lx = (float) Math.floor(x), rx = (float) Math.floor(x + w), ly = (float) Math.floor(y) + 1f;
                b.quad(lx, ly, rx, ly + 1f, 0xFF000000);
                b.quad(lx, ly + 1f, rx, ly + 2f, 0xFF3A3A3A);
            }
        });
    }

    /** 六个稀有度进度框，下面隔 4 一行「档名 · 约每 N 格最多一个」（档的颜色）。 */
    private SwPanel advRarityBox() {
        List<Component> labels = new ArrayList<>();
        int[] colors = new int[Rarity.values().length];
        for (Rarity r : Rarity.values()) {
            labels.add(Component.translatable(r.langKey()));
            colors[r.ordinal()] = Ui.palette().rarity(r.ordinal());
        }
        SwPanel rar = new SwPanel().gap(4f).padding(0f);
        advRarity = rar.add(new SwStepSlider(labels, colors, rarity.ordinal(),
                i -> rarity = Rarity.values()[Math.max(0, i)]).cellName(false));
        rar.add(Paint.fixed(8f, (g, x, y, w, h, mx, my, hov) -> {
            Component line = Component.translatable(rarity.langKey()).append(" · ")
                    .append(Names.t("simple.density", SummaryText.effectiveBlocks(rarity.spacing(), 1f)));
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(line, (float) Math.floor(x), (float) Math.floor(y), w, TextRole.BODY,
                        generate ? Ui.palette().rarity(rarity.ordinal()) : Ui.text(Tone.DISABLED));
            }
        }));
        return rar;
    }

    /** 「立即生成」关着时稀有度、放在、出现在几行一起禁用。 */
    private void syncAdvGen() {
        if (advRarity != null) {
            advRarity.enabled(generate);
        }
        for (SwWidget w : advGenDependents) {
            w.enabled(generate);
        }
    }

    /** 凹线一条（同 .hr），下面每条问题一行：黄叹号 3 × 8 左让 2、隔 6 写字（挡住保存的红字），行高 10。 */
    private float advWarningsHeight(float w) {
        float h = 8f;
        for (Component c : warningLines()) {
            h += UiText.wrap(c, w - 11f, TextRole.BODY).size() * 10f;
        }
        return h;
    }

    private void paintAdvWarnings(GuiGraphics g, float x, float y, float w, float h, float mx, float my,
            boolean hov) {
        Component block = blocker();
        try (UiBatch b = UiBatch.begin(g)) {
            float lx = (float) Math.floor(x), rx = (float) Math.floor(x + w), ly = (float) Math.floor(y) + 1f;
            b.quad(lx, ly, rx, ly + 1f, 0xFF000000);
            b.quad(lx, ly + 1f, rx, ly + 2f, 0xFF3A3A3A);
            float cy = (float) Math.floor(y) + 8f;
            for (Component c : warningLines()) {
                var lines = UiText.wrap(c, w - 11f, TextRole.BODY);
                AdvancementPaint.issue(b, false, lx + 2f, cy + 1f);
                float ty = cy + 1f;
                for (var line : lines) {
                    b.text(line, lx + 11f, ty, TextRole.BODY, Ui.text(c == block ? Tone.DANGER : Tone.WARNING));
                    ty += 10f;
                }
                cy += lines.size() * 10f;
            }
        }
    }

    /** 保存进度和失败原因（失败原因由 handleResult 定：服务端给了 errors 用它，否则用状态文字）。 */
    private float advStatusHeight(float w) {
        float h = 0f;
        for (Component c : statusLines()) {
            h += UiText.wrap(c, w, TextRole.BODY).size() * 10f;
        }
        return h;
    }

    private void paintAdvStatus(GuiGraphics g, float x, float y, float w, float h, float mx, float my,
            boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = (float) Math.floor(y) + 1f;
            for (Component c : statusLines()) {
                for (var line : UiText.wrap(c, w, TextRole.BODY)) {
                    b.text(line, (float) Math.floor(x), cy, TextRole.BODY,
                            Ui.text(c == progress ? Tone.SECONDARY : Tone.DANGER));
                    cy += 10f;
                }
            }
        }
    }

    /** 外框照原型自己算（不走弹窗版式：保存框比一般弹窗宽、高度固定），画法仍是弹窗那一套。 */
    private void layoutAdvancement(int s) {
        if (advWarn != null) {
            advWarn.visible = !warningLines().isEmpty();
        }
        if (advStatus != null) {
            advStatus.visible = !statusLines().isEmpty();
        }
        float uiW = root.fw(), uiH = root.fh();
        float w = Math.min(uiW - 16f, ADV_W);
        float h = Math.min(uiH - 8f, ADV_H);
        float x = LayoutMath.snap((float) Math.floor((uiW - w) / 2f), s);
        float y = Math.max(0f, LayoutMath.snap((float) Math.floor((uiH - h) / 2f), s));
        Rect well = new Rect(x + 8f, y + 18f, w - 16f, h - 48f);
        float by = y + h - 26f;
        float saveW = Math.max(ADV_BUTTON_MIN, saveButton.preferredWidth());
        float cancelW = Math.max(ADV_BUTTON_MIN, cancelButton.preferredWidth());
        Rect save = new Rect(x + w - 8f - saveW, by, saveW, ADV_CTRL_H);
        Rect cancel = new Rect(save.x() - 4f - cancelW, by, cancelW, ADV_CTRL_H);
        DialogStrategy.Box bx = new DialogStrategy.Box(
                new Rect(x, y, w, h),
                well,
                new Rect(x + 8f, y + 2f, w - 16f, 16f),
                false,
                new Rect(well.x() + 7f, well.y() + 7f, well.w() - 14f, well.h() - 14f),
                new Rect(x, well.y() + well.h(), w, y + h - (well.y() + well.h())),
                Rect.EMPTY,
                List.of(cancel, save));
        shell = bx;
        SwModal.set(closeButton, bx.close());
        SwModal.set(scroll, bx.body());
        SwModal.set(cancelButton, cancel);
        SwModal.set(saveButton, save);
    }

    // ================================================================ 图册

    /**
     * 图册的保存册子：左边 96 的图版 + 下面一行尺寸，隔 6 右边一列表单（标签列 42，行距 4），
     * 「立即生成」关着时稀有度、放在、维度三行变铅笔灰。「更多选项」照旧展开成原来那几行。
     */
    private static final float BK_PLATE = 96f, BK_COL_GAP = 6f, BK_ROW_GAP = 4f, BK_LINE = 10f, BK_LABEL_W = 42f,
            BK_NAME_H = 12f, BK_W = 384f, BK_SEAL_W = 15f, BK_SEAL_H = 16f, BK_MIN_H = 108f;

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    private void buildBook(SwPanel form) {
        SwPanel left = new SwPanel().gap(0f).padding(0f);
        left.add(previewBox);
        left.add(Paint.fixed(12f, (g, x, y, w, h, mx, my, hov) -> {
            if (box == null || !box.complete()) {
                return;
            }
            Vec3i s = box.size();
            Component t = Component.literal(s.getX() + " × " + s.getY() + " × " + s.getZ());
            try (UiBatch b = UiBatch.begin(g)) {
                float tw = UiText.width(t, TextRole.BODY);
                b.text(t, (float) Math.floor(x + (w - tw) / 2f), (float) Math.floor(y) + 3f, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
        }));
        SwPanel right = new SwPanel().gap(0f).padding(0f);
        form.add(new Box() {
            {
                add(left);
                add(right);
            }

            @Override
            protected void layout() {
                left.bounds(fx(), fy(), BK_PLATE, fh());
                right.bounds(fx() + BK_PLATE + BK_COL_GAP, fy(), Math.max(0f, fw() - BK_PLATE - BK_COL_GAP),
                        right.preferredHeight(Math.max(0f, fw() - BK_PLATE - BK_COL_GAP)));
            }

            @Override
            public float preferredHeight(float width) {
                return Math.max(BK_MIN_H, right.preferredHeight(Math.max(0f, width - BK_PLATE - BK_COL_GAP)));
            }
        });

        newNameField();
        if (updateMode()) {
            nameField.readOnly(true);
        }
        nameField.flush(true);
        HRow nameRow = right.add(TestPlaceCard.line(BK_NAME_H));
        nameRow.add(bkText(() -> Names.t("save.name"), () -> Tone.SECONDARY, 2f, BK_NAME_H), BK_LABEL_W);
        nameRow.add(nameField, 0f);

        if (!updateMode()) {
            SwSegmented<Boolean> same = newSameSegmented();
            SwPanel sameBox = right.add(new SwPanel().gap(2f).padding(0f));
            sameBox.add(bkGap(BK_ROW_GAP - 2f));
            sameBox.add(new Paint(w -> BK_LINE, (g, x, y, w, h, mx, my, hov) -> {
                EntrySummary s = sameName();
                if (s != null) {
                    try (UiBatch b = UiBatch.begin(g)) {
                        BookChrome.flag(b, false, (float) Math.floor(x), (float) Math.floor(y));
                        b.textEllipsized(Names.t("save.same_name", s.name()), (float) Math.floor(x) + 13f,
                                (float) Math.floor(y) + 1f, w - 13f, TextRole.BODY, Ui.text(Tone.PRIMARY));
                    }
                }
            }));
            sameBox.add(same);
            sameRows.add(sameBox);

            newCategoryDropdown();
            right.add(bkGap(BK_ROW_GAP));
            HRow catRow = right.add(TestPlaceCard.line(BK_LINE));
            catRow.add(bkText(() -> Names.param("meta.category"), Tone.SECONDARY, 1f), BK_LABEL_W);
            catRow.add(categoryDd, 0f);

            newIdField();
            idField.flush(true);
            right.add(bkGap(BK_ROW_GAP));
            HRow idRow = right.add(TestPlaceCard.line(BK_LINE));
            idRow.add(bkText(() -> Component.literal("ID"), Tone.SECONDARY, 1f), BK_LABEL_W);
            Paint idText = idRow.add(new Paint(w -> BK_LINE, this::paintBookId) {
                @Override
                protected boolean clickable() {
                    return true;
                }

                @Override
                public void onClick(double mx, double my) {
                    if (idTagHit(fx(), fy(), mx, my)) {
                        toggleIdEdit();
                    }
                }
            }, 0f);
            idText.visible = !idEditing;
            idRow.add(idField, 0f);
            idField.visible = idEditing;
            Component done = Names.t("save.id_manual");
            Paint doneTag = idRow.add(new Paint(w -> BK_LINE, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    paintTag(b, done, (float) Math.floor(x) + 4f, (float) Math.floor(y) + 1f, hov);
                }
            }).onClick(this::toggleIdEdit), (float) Math.ceil(UiText.width(done, TextRole.BODY)) + 10f);
            doneTag.visible = idEditing;
        }

        right.add(bkGap(BK_ROW_GAP));
        // 原型这一行只有字（行高 9），后面那条线离它 4
        HRow sizeRow = right.add(TestPlaceCard.line(BK_LINE - 1f));
        sizeRow.add(bkText(() -> Names.t("overview.stat.size"), () -> Tone.SECONDARY, 1f, BK_LINE - 1f),
                BK_LABEL_W);
        sizeRow.add(bkText(this::sizeLine, () -> Tone.PRIMARY, 1f, BK_LINE - 1f), 0f);

        right.add(Paint.fixed(9f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float ly = (float) Math.floor(y) + 4f;
                b.quad((float) Math.floor(x), ly, (float) Math.floor(x + w), ly + 1f, BookSkin.RULE);
            }
        }));

        buildEntityHint(right);
        if (!updateMode()) {
            HRow genRow = right.add(TestPlaceCard.line(BK_LINE));
            SwCheckbox gen = new SwCheckbox(Names.t("save.generate"), generate, v -> {
                generate = v;
                syncBookGen();
            });
            genRow.add(gen, gen.preferredWidth());

            right.add(bkGap(BK_ROW_GAP));
            HRow rarityRow = right.add(TestPlaceCard.line(BK_SEAL_H));
            rarityRow.add(bkText(() -> Names.t("simple.rarity"), () -> generate ? Tone.SECONDARY : Tone.DISABLED, 2f,
                    BK_SEAL_H), BK_LABEL_W);
            rarityRow.add(new Paint(w -> BK_SEAL_H, this::paintBookSeals) {
                @Override
                protected boolean clickable() {
                    return generate;
                }

                @Override
                public void onClick(double mx, double my) {
                    int i = (int) Math.floor((mx - fx()) / BK_SEAL_W);
                    if (generate && i >= 0 && i < Rarity.values().length) {
                        rarity = Rarity.values()[i];
                    }
                }
            }, 0f);

            List<SwDropdown.Option<SimplePlace>> places = new ArrayList<>();
            for (SimplePlace sp : SimplePlace.values()) {
                places.add(SwDropdown.Option.of(sp, Names.place(sp)));
            }
            placeDd = new SwDropdown<>(places, place, v -> place = v == null ? SimplePlace.SURFACE : v);
            right.add(bkGap(BK_ROW_GAP));
            HRow placeRow = right.add(TestPlaceCard.line(BK_LINE));
            placeRow.add(bkText(() -> Names.t("simple.place"), () -> generate ? Tone.SECONDARY : Tone.DISABLED, 1f),
                    BK_LABEL_W);
            placeRow.add(placeDd, 0f);

            right.add(bkGap(BK_ROW_GAP));
            right.add(new Paint(w -> BK_LINE, this::paintBookWhere) {
                @Override
                protected boolean clickable() {
                    return generate;
                }

                @Override
                public void onClick(double mx, double my) {
                    int hit = whereHit(fx(), fy(), mx, my);
                    if (hit == 1) {
                        DimensionPicker.open(SaveStructureScreen.this, dims, List.of(), (in, ex) -> {
                            dims.clear();
                            dims.addAll(in);
                        }, false);
                    } else if (hit == 2) {
                        BiomePickerModal.open(SaveStructureScreen.this, biomes, excludeBiomes, (in, ex) -> {
                            biomes.clear();
                            biomes.addAll(in);
                            excludeBiomes.clear();
                            excludeBiomes.addAll(ex);
                        });
                    }
                }
            });
            syncBookGen();
        }

        right.add(new Paint(this::bookWarningsHeight, this::paintBookWarnings));

        SwPanel more = new SwPanel().gap(UiTheme.S3).padding(0f);
        if (!updateMode()) {
            right.add(bkGap(BK_ROW_GAP));
            HRow moreRow = right.add(TestPlaceCard.line(BK_LINE));
            Component ml = Names.t("save.more");
            moreRow.add(new SwButton(ml, SwButton.Style.GHOST, () -> {
                moreOpen = !moreOpen;
                more.visible = moreOpen;
            }).caret(true).size(SwButton.Size.SM),
                    (float) Math.ceil(UiText.width(ml, TextRole.BODY)) + SwButton.CARET_GAP + SwButton.CARET_W);
            more.visible = moreOpen;
        }
        right.add(more);
        buildMore(more);
        statusPaint = right.add(new Paint(w -> statusHeight(w), this::paintStatus));
    }

    @Nullable
    private SwDropdown<SimplePlace> placeDd;

    private void syncBookGen() {
        if (placeDd != null) {
            placeDd.enabled(generate);
        }
    }

    private static Paint bkGap(float h) {
        return Paint.fixed(h, (g, x, y, w, hh, mx, my, hov) -> {
        });
    }

    private static Paint bkText(java.util.function.Supplier<Component> text, Tone tone, float dy) {
        return bkText(text, () -> tone, dy, BK_LINE);
    }

    private static Paint bkText(java.util.function.Supplier<Component> text, java.util.function.Supplier<Tone> tone,
            float dy) {
        return bkText(text, tone, dy, BK_LINE);
    }

    /** 纸上一段字，截短补「…」；高和所在行一样，dy 是字顶离行顶的距离（10 高的行 1，12 高的输入行 2）。 */
    private static Paint bkText(java.util.function.Supplier<Component> text, java.util.function.Supplier<Tone> tone,
            float dy, float rowH) {
        return new Paint(w -> rowH, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(text.get(), (float) Math.floor(x), (float) Math.floor(y) + dy, w, TextRole.BODY,
                        Ui.text(tone.get()));
            }
        });
    }

    /** 签条：高 10，1 像素框（平时褪色墨、悬停黑），字左右各留 3、上留 1。 */
    private static float paintTag(UiBatch b, Component label, float x, float y, boolean hovered) {
        float w = (float) Math.ceil(UiText.width(label, TextRole.BODY)) + 6f;
        Ui.paint(b, Part.CHIP, PartState.of(hovered ? 1f : 0f, 0f, false, false, false), x, y, w, 10f);
        b.text(label, x + 3f, y + 1f, TextRole.BODY, Ui.text(Tone.PRIMARY));
        return w;
    }

    private Component bookIdText() {
        String eid = effectiveId();
        return eid.isEmpty() ? Names.t("save.id_server") : Component.literal(eid);
    }

    private Component idTagLabel() {
        return Names.t(idManual ? "save.id_manual" : "save.id_auto");
    }

    /** ID 后隔 4 跟着「自动」签条（框比字行低 1），点签条改 ID。 */
    private boolean idTagHit(float x, float y, double mx, double my) {
        float tx = (float) Math.ceil(Math.floor(x) + UiText.width(bookIdText(), TextRole.BODY)) + 4f;
        float tw = (float) Math.ceil(UiText.width(idTagLabel(), TextRole.BODY)) + 6f;
        return mx >= tx && mx < tx + tw && my >= y && my < y + BK_LINE + 1f;
    }

    private void paintBookId(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float y0 = (float) Math.floor(y);
            Component t = bookIdText();
            b.text(t, x0, y0 + 1f, TextRole.BODY, Ui.text(effectiveId().isEmpty() ? Tone.SECONDARY : Tone.PRIMARY));
            float tx = (float) Math.ceil(x0 + UiText.width(t, TextRole.BODY)) + 4f;
            paintTag(b, idTagLabel(), tx, y0 + 1f, hov && idTagHit(x, y, mx, my));
        }
    }

    /** 六个火漆印格 15×16，印在格里左上各缩 3；选中的红圈，悬停灰圈，后面隔 4 写选中的稀有度名。 */
    private void paintBookSeals(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float y0 = (float) Math.floor(y);
            Rarity[] all = Rarity.values();
            for (int i = 0; i < all.length; i++) {
                float cx = x0 + i * BK_SEAL_W;
                BookChrome.seal(b, i, !generate, cx + 3f, y0 + 3f);
                boolean over = generate && hov && mx >= cx && mx < cx + BK_SEAL_W;
                boolean sel = generate && all[i] == rarity;
                if (sel || over) {
                    Ui.paint(b, Part.SEGMENT, PartState.of(over ? 1f : 0f, 0f, false, false, sel), cx, y0, 15f, 15f);
                }
            }
            b.text(Component.translatable(rarity.langKey()), x0 + all.length * BK_SEAL_W + 4f, y0 + 1f, TextRole.BODY,
                    Ui.text(generate ? Tone.PRIMARY : Tone.DISABLED));
        }
    }

    private Component dimsText() {
        List<Component> dn = new ArrayList<>();
        dims.forEach(d -> dn.add(Names.dim(d)));
        return Names.t("save.dims", dims.isEmpty() ? Names.t("dim.summary_all") : Names.joined(dn, 3));
    }

    private Component biomesText() {
        List<Component> bn = new ArrayList<>();
        biomes.forEach(r -> bn.add(Names.biome(r)));
        Component bt = biomes.isEmpty() ? Names.t("save.biomes_any") : Names.joined(bn, 3);
        if (!excludeBiomes.isEmpty()) {
            bt = bt.copy().append(Names.t("save.biomes_except", excludeBiomes.size()));
        }
        return Names.t("save.biomes", bt);
    }

    /** 「维度：… 改维度…  群系：… 改群系…」一行：说明和可点文字隔 4，两组之间隔 10。返回四段的起点 x。 */
    private float[] whereXs(float x) {
        float a = (float) Math.floor(x);
        float b = (float) Math.ceil(a + UiText.width(dimsText(), TextRole.BODY)) + 4f;
        float c = (float) Math.ceil(b + UiText.width(Names.t("save.change_dims"), TextRole.BODY)) + 10f;
        float d = (float) Math.ceil(c + UiText.width(biomesText(), TextRole.BODY)) + 4f;
        return new float[] {a, b, c, d};
    }

    /** 0 = 没点中，1 = 改维度，2 = 改群系。 */
    private int whereHit(float x, float y, double mx, double my) {
        if (my < y || my >= y + BK_LINE) {
            return 0;
        }
        float[] xs = whereXs(x);
        if (mx >= xs[1] && mx < xs[1] + UiText.width(Names.t("save.change_dims"), TextRole.BODY)) {
            return 1;
        }
        if (mx >= xs[3] && mx < xs[3] + UiText.width(Names.t("save.change_biomes"), TextRole.BODY)) {
            return 2;
        }
        return 0;
    }

    private void paintBookWhere(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float[] xs = whereXs(x);
            float ty = (float) Math.floor(y) + 1f;
            int hit = hov ? whereHit(x, y, mx, my) : 0;
            int text = Ui.text(generate ? Tone.PRIMARY : Tone.DISABLED);
            b.text(dimsText(), xs[0], ty, TextRole.BODY, text);
            bookLink(b, Names.t("save.change_dims"), xs[1], ty, hit == 1);
            b.text(biomesText(), xs[2], ty, TextRole.BODY, text);
            bookLink(b, Names.t("save.change_biomes"), xs[3], ty, hit == 2);
        }
    }

    private void bookLink(UiBatch b, Component label, float x, float ty, boolean hovered) {
        int c = Ui.text(!generate ? Tone.DISABLED : hovered ? Tone.LINK_HOVER : Tone.LINK);
        b.text(label, x, ty, TextRole.BODY, c);
        float uy = ty + UiText.glyphHeight(TextRole.BODY);
        b.quad(x, uy, (float) Math.ceil(x + UiText.width(label, TextRole.BODY)), uy + 1f, c);
    }

    /** 每条提醒：上空 4，前面一个 9×9 记号，隔 4 写字，折行行距 10；挡住保存的那条用红记号红字。 */
    private float bookWarningsHeight(float w) {
        float h = 0f;
        for (Component c : warningLines()) {
            h += BK_ROW_GAP + UiText.wrap(c, w - 13f, TextRole.BODY).size() * BK_LINE;
        }
        return h;
    }

    private void paintBookWarnings(GuiGraphics g, float x, float y, float w, float h, float mx, float my,
            boolean hov) {
        Component block = blocker();
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float cy = (float) Math.floor(y);
            for (Component c : warningLines()) {
                cy += BK_ROW_GAP;
                boolean err = c == block;
                var lines = UiText.wrap(c, w - 13f, TextRole.BODY);
                BookChrome.flag(b, err, x0, cy);
                int color = Ui.text(err ? Tone.DANGER : Tone.PRIMARY);
                for (int i = 0; i < lines.size(); i++) {
                    b.text(lines.get(i), x0 + 13f, cy + 1f + i * BK_LINE, TextRole.BODY, color);
                }
                cy += lines.size() * BK_LINE;
            }
        }
    }

    private final List<SwPanel> sameRows = new ArrayList<>();

    private List<SwDropdown.Option<String>> categoryOptions() {
        return CategoryNames.options(category);
    }

    private Component sizeLine() {
        if (box == null || !box.complete()) {
            return Names.t("save.warn.incomplete");
        }
        Vec3i s = box.size();
        Component count = scanDone ? Names.t("save.size_blocks", Names.grouped(blocks), blockEntities)
                : Names.t("save.counting", scanBox == null ? 0 : Math.round(scanIndex * 100.0
                / Math.max(1, (long) scanBox.getXSpan() * scanBox.getYSpan() * scanBox.getZSpan())));
        return Component.literal(s.getX() + " × " + s.getY() + " × " + s.getZ() + " · ").append(count);
    }

    /** 立即生成、稀有度、放在、维度、群系、警告、更多选项。 */
    private void buildRest(SwPanel p) {
        buildEntityHint(p);
        if (!updateMode()) {
            SwToggle gen = new SwToggle(Component.empty(), generate, v -> generate = v);
            p.add(new FieldRow(Names.t("save.generate"), gen).compact(true));
            List<Component> labels = new ArrayList<>();
            for (Rarity r : Rarity.values()) {
                labels.add(Component.translatable(r.langKey()));
            }
            p.add(new FieldRow(Names.t("simple.rarity"), new SwStepSlider(labels, UiTheme.RARITY, rarity.ordinal(),
                    i -> rarity = Rarity.values()[Math.max(0, i)])).compact(true));
            List<SwDropdown.Option<SimplePlace>> places = new ArrayList<>();
            for (SimplePlace sp : SimplePlace.values()) {
                places.add(SwDropdown.Option.of(sp, Names.place(sp)));
            }
            p.add(new FieldRow(Names.t("simple.place"), new SwDropdown<>(places, place,
                    v -> place = v == null ? SimplePlace.SURFACE : v)).compact(true));
            HRow where = p.add(new HRow().gap(UiTheme.S2));
            where.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION) * 2 + 2f, (g, x, y, w, h, mx, my, hov) -> {
                try (UiBatch b = UiBatch.begin(g)) {
                    List<Component> dn = new ArrayList<>();
                    dims.forEach(d -> dn.add(Names.dim(d)));
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    b.textEllipsized(Names.t("save.dims", dims.isEmpty() ? Names.t("dim.summary_all")
                            : Names.joined(dn, 3)), x, y, w, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                    List<Component> bn = new ArrayList<>();
                    biomes.forEach(r -> bn.add(Names.biome(r)));
                    Component bt = biomes.isEmpty() ? Names.t("save.biomes_any") : Names.joined(bn, 3);
                    if (!excludeBiomes.isEmpty()) {
                        bt = bt.copy().append(Names.t("save.biomes_except", excludeBiomes.size()));
                    }
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    b.textEllipsized(Names.t("save.biomes", bt), x, y + UiText.lineHeight(TextRole.CAPTION) + 2f, w,
                            TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                }
            }), -1f);
            where.add(new SwButton(Names.t("save.change_dims"), SwButton.Style.GHOST, () -> DimensionPicker.open(this,
                    dims, List.of(), (in, ex) -> {
                        dims.clear();
                        dims.addAll(in);
                    }, false)).size(SwButton.Size.SM));
            where.add(new SwButton(Names.t("save.change_biomes"), SwButton.Style.GHOST, () -> BiomePickerModal.open(
                    this, biomes, excludeBiomes, (in, ex) -> {
                        biomes.clear();
                        biomes.addAll(in);
                        excludeBiomes.clear();
                        excludeBiomes.addAll(ex);
                    })).size(SwButton.Size.SM));
        }

        p.add(new Paint(this::warningsHeight, this::paintWarnings));

        SwPanel more = new SwPanel().gap(UiTheme.S3);
        if (!updateMode()) {
            p.add(new SectionHeader(Names.t("save.more"), true, moreOpen, v -> {
                moreOpen = v;
                more.visible = v;
            }));
            more.visible = moreOpen;
        }
        p.add(more);
        buildMore(more);
        statusPaint = p.add(new Paint(w -> statusHeight(w), this::paintStatus));
    }

    /** 「更多选项」里的几行：描述、标签、空气、实体、忽略的方块、嵌入地下、去掉结构方块。 */
    private void buildMore(SwPanel more) {
        boolean book = book();
        if (book) {
            buildMoreBook(more);
        }
        if (!updateMode() && !book) {
            SwTextArea desc = new SwTextArea(Names.t("pro.description_hint"), 256, v -> description = v);
            desc.setValue(description);
            desc.minLines(2).maxLines(4);
            more.add(new FieldRow(Names.param("meta.description"), desc).layout(FieldRow.Layout.STACKED).compact(true));
            SwChipGroup<String> tagChips = new SwChipGroup<>(v -> {
            }, null, v -> {
                tags.remove(v);
                rebuildWidgets();
            });
            List<SwChipGroup.Chip<String>> tc = new ArrayList<>();
            for (String t : tags) {
                tc.add(new SwChipGroup.Chip<>(t, Component.literal(t), SwChipGroup.ChipState.NORMAL, -1, true, false));
            }
            tagChips.setChips(tc);
            tagChips.addButton(tags.size() < SaveForm.MAX_TAGS ? Names.t("pro.add") : null, () -> TextPromptModal.open(
                    this, Names.param("meta.tags"), Names.t("pro.tag"), "", null, List.of(),
                    v -> v.trim().isEmpty() ? Names.t("pro.need_value") : v.trim().length() > 16
                            ? Names.t("pro.too_long", 16) : null, v -> {
                        if (!tags.contains(v.trim())) {
                            tags.add(v.trim());
                        }
                        rebuildWidgets();
                    }));
            more.add(new FieldRow(Names.param("meta.tags"), tagChips).compact(true).stackWhenPlain(true));
        }
        if (book && !updateMode()) {
            SwTextArea desc = new SwTextArea(Names.t("pro.description_hint"), 256, v -> description = v);
            desc.setValue(description);
            desc.minLines(2).maxLines(4);
            more.add(new FieldRow(Names.param("meta.description"), desc).layout(FieldRow.Layout.STACKED).compact(true));
        }
        if (!book) {
            buildAirAndEntities(more);
        }
        buildIgnoreSinkStrip(more);
    }

    /**
     * 图册（原型「更多选项」）：「空气处理」「实体」两行圈字、「标签」一条横线（用空格分开），标签列 42；
     * 描述、忽略的方块、嵌入地下、去掉结构方块照旧接在后面。
     */
    private void buildMoreBook(SwPanel more) {
        more.gap(0f);
        CaptureAir[] airs = CaptureAir.values();
        List<Component> airNames = new ArrayList<>();
        for (CaptureAir a : airs) {
            airNames.add(Names.t("save.air." + a.getSerializedName()));
        }
        more.add(BookPaper.labeled(Names.t("save.air"), () -> true, BK_LABEL_W,
                BookPaper.options(() -> airNames, i -> airs[i] == air, i -> air = airs[i], () -> true)));
        EntityFilter[] fs = EntityFilter.values();
        List<Component> entNames = new ArrayList<>();
        for (EntityFilter f : fs) {
            entNames.add(Names.t("save.entities." + f.getSerializedName()));
        }
        entitiesBookRow = more.add(BookPaper.labeled(Names.t("save.entities"), () -> true, BK_LABEL_W,
                BookPaper.options(() -> entNames, i -> fs[i] == entities, i -> {
                    entities = fs[i];
                    refresh();
                }, () -> true)));
        if (updateMode()) {
            return;
        }
        SwTextField tagField = new SwTextField(Names.t("save.tags_hint"), 8 * 17, v -> {
            tags.clear();
            for (String t : v.trim().split("\\s+")) {
                if (!t.isEmpty() && t.length() <= 16 && !tags.contains(t) && tags.size() < SaveForm.MAX_TAGS) {
                    tags.add(t);
                }
            }
        });
        tagField.setValue(String.join(" ", tags));
        tagField.flush(true);
        more.add(bkGap(2f));
        HRow tagRow = more.add(TestPlaceCard.line(BK_NAME_H));
        tagRow.add(bkText(() -> Names.param("meta.tags"), () -> Tone.SECONDARY, 2f, BK_NAME_H), BK_LABEL_W);
        tagRow.add(tagField, 0f);
    }

    private void buildAirAndEntities(SwPanel more) {
        SwSegmented<CaptureAir> airSeg = new SwSegmented<>(List.of(
                SwDropdown.Option.of(CaptureAir.SMART, Names.t("save.air.smart")),
                SwDropdown.Option.of(CaptureAir.ALL, Names.t("save.air.all")),
                SwDropdown.Option.of(CaptureAir.NONE, Names.t("save.air.none"))), air,
                v -> air = v == null ? CaptureAir.SMART : v);
        FieldRow airRow = more.add(new FieldRow(Names.t("save.air"), airSeg).compact(true).stackWhenPlain(true));
        airRow.help(Names.t("save.air.help"));
        List<SwDropdown.Option<EntityFilter>> ents = new ArrayList<>();
        for (EntityFilter f : EntityFilter.values()) {
            ents.add(new SwDropdown.Option<>(f, Names.t("save.entities." + f.getSerializedName()),
                    Names.t("save.entities." + f.getSerializedName() + ".desc"), null));
        }
        entitiesDd = new SwDropdown<>(ents, entities, v -> {
            entities = v == null ? EntityFilter.NONE : v;
            refresh();
        });
        entitiesRow = more.add(new FieldRow(Names.t("save.entities"), entitiesDd).compact(true).stackWhenPlain(true));
    }

    private void buildIgnoreSinkStrip(SwPanel more) {
        SwChipGroup<String> ignoreChips = new SwChipGroup<>(v -> {
        }, null, v -> {
            ignore.remove(v);
            rebuildWidgets();
        });
        List<SwChipGroup.Chip<String>> ic = new ArrayList<>();
        for (String s : ignore) {
            boolean tag = s.startsWith("#");
            ic.add(new SwChipGroup.Chip<>(s, tag ? Component.literal(s.substring(1)) : PlacingTab.blockName(s),
                    SwChipGroup.ChipState.NORMAL, -1, true, tag));
        }
        ignoreChips.setChips(ic);
        ignoreChips.addButton(ignore.size() < SaveForm.MAX_IGNORE ? Names.t("pro.add") : null,
                () -> TextPromptModal.open(this, Names.t("save.ignore"), Names.t("pro.block_or_tag"), "",
                        Names.t("pro.block_or_tag_note"), List.of(), PlacingTab::validateBlockRef, v -> {
                            String n = PlacingTab.normalizeRef(v);
                            if (!ignore.contains(n)) {
                                ignore.add(n);
                            }
                            rebuildWidgets();
                        }));
        FieldRow ignoreRow = more.add(new FieldRow(Names.t("save.ignore"), ignoreChips).compact(true).stackWhenPlain(true));
        ignoreRow.help(Names.t("save.ignore.help"));
        SwNumberField sinkField = new SwNumberField(-1, 64, 1, true, Names.t("pro.unit.layers"),
                v -> sink = (int) Math.round(v));
        sinkField.setValue(sink, false);
        FieldRow sinkRow = more.add(new FieldRow(Names.t("save.sink"), sinkField).compact(true).stackWhenPlain(true));
        sinkRow.help(Names.t("save.sink.help"));
        SwToggle strip = new SwToggle(Component.empty(), stripStructureBlocks, v -> stripStructureBlocks = v);
        FieldRow stripRow = more.add(new FieldRow(Names.t("save.strip"), strip).compact(true).stackWhenPlain(true));
        stripRow.help(Names.t("save.strip.help"));
    }

    /**
     * 选区里有生物 / 实体而实体过滤还是「不带」：醒目地问一句，一键切到「除玩家外全部」（10.3）。
     * 切过去之后提示框不消失，变成一行确认（会带几个、可以撤销、可以去更多选项里改），免得看不出点了有没有用。
     */
    private void buildEntityHint(SwPanel p) {
        entityHint = p.add(new SwPanel() {
            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                boolean done = hintDone();
                try (UiBatch b = UiBatch.begin(g)) {
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    UiDraw.roundRect(b, fx(), fy(), fw(), fh(), UiTheme.R_MD,
                            done ? UiTheme.SUCCESS_SOFT : UiTheme.WARNING_SOFT);
                    UiDraw.roundRectStroke(b, fx(), fy(), fw(), fh(), UiTheme.R_MD, 1f,
                            done ? UiTheme.SUCCESS : UiTheme.WARNING);
                }
                super.draw(g, mx, my, pt);
            }
        }.gap(UiTheme.S2).padding(UiTheme.S3));

        // 问句一段、刷怪笼的说明另起一段（小一号、次要色），各自均衡折行，不会剩一两个字单独一行
        hintAsk = entityHint.add(new Paint(w -> UiText.wrapBalanced(Names.t("save.entities_hint",
                Math.max(0, entityCount)), w - 16f, TextRole.BODY).size() * UiText.lineHeight(TextRole.BODY),
                (g, x, y, w, h, mx, my, hov) -> {
                    try (UiBatch b = UiBatch.begin(g)) {
                        // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                        b.icon(UiIcon.WARNING, x, y + 1f, UiTheme.ICON_SMALL, UiTheme.WARNING);
                        b.lines(UiText.wrapBalanced(Names.t("save.entities_hint", Math.max(0, entityCount)),
                                w - 16f, TextRole.BODY), x + 16f, y, TextRole.BODY, UiTheme.TEXT_PRIMARY);
                    }
                }));
        // 客户端分不出哪些是刷怪笼刷的（spawn_type 不同步），数里含它们；保存时服务端会剔掉，这里说一声
        hintSpawner = entityHint.add(new Paint(w -> UiText.wrapBalanced(Names.t("save.entities_hint.spawner"),
                w - 16f, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION),
                (g, x, y, w, h, mx, my, hov) -> {
                    try (UiBatch b = UiBatch.begin(g)) {
                        // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                        b.lines(UiText.wrapBalanced(Names.t("save.entities_hint.spawner"), w - 16f,
                                TextRole.CAPTION), x + 16f, y, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                    }
                }));
        hintAskRow = entityHint.add(new HRow().gap(UiTheme.S2));
        hintAskRow.add(new SwButton(Names.t("save.entities_hint.include"), SwButton.Style.PRIMARY, () -> {
            setEntities(EntityFilter.ALL_NON_PLAYER);
            hintAccepted = true;
            refresh();
        }).size(SwButton.Size.SM));

        // 确认：一行字 + 撤销 + 去更多选项
        hintDoneRow = entityHint.add(new HRow().gap(UiTheme.S2));
        hintDoneRow.add(new Paint(w -> UiText.wrapBalanced(doneText(), w - 16f, TextRole.BODY).size()
                * UiText.lineHeight(TextRole.BODY), (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                List<FormattedCharSequence> lines = UiText.wrapBalanced(doneText(), w - 16f, TextRole.BODY);
                float ty = y + (h - lines.size() * UiText.lineHeight(TextRole.BODY)) / 2f;
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.icon(UiIcon.CHECK, x, ty + 1f, UiTheme.ICON_SMALL, UiTheme.SUCCESS);
                b.lines(lines, x + 16f, ty, TextRole.BODY, UiTheme.TEXT_PRIMARY);
            }
        }), -1f);
        hintDoneRow.add(new SwButton(Names.t("save.entities_hint.undo"), SwButton.Style.GHOST, () -> {
            setEntities(EntityFilter.NONE);
            hintAccepted = false;
            refresh();
        }).icon(UiIcon.UNDO).size(SwButton.Size.SM));
        if (!updateMode()) {
            hintDoneRow.add(new SwButton(Names.t("save.entities_hint.more"), SwButton.Style.GHOST, () -> {
                moreOpen = true;
                revealEntities = true;
                rebuildWidgets();
            }).size(SwButton.Size.SM));
        }
        updateEntityHint();
    }

    /** 实体过滤改了：表单状态和「更多选项」里的下拉框一起改。 */
    private void setEntities(EntityFilter f) {
        entities = f;
        if (entitiesDd != null) {
            entitiesDd.setValue(f, false);
        }
    }

    private boolean hintDone() {
        return hintAccepted && entities != EntityFilter.NONE;
    }

    private Component doneText() {
        if (entities == EntityFilter.ALL_NON_PLAYER) {
            return Names.t("save.entities_hint.done", Math.max(0, entityCount));
        }
        return Names.t("save.entities_hint.done_filter", Names.t("save.entities." + entities.getSerializedName()));
    }

    private void updateEntityHint() {
        if (entityHint == null) {
            return;
        }
        boolean ask = entities == EntityFilter.NONE && entityCount > 0;
        boolean done = hintDone() && entityCount > 0;
        entityHint.visible = ask || done;
        hintAsk.visible = ask;
        hintSpawner.visible = ask && spawners > 0;
        hintAskRow.visible = ask;
        hintDoneRow.visible = done;
    }

    private List<Component> warningLines() {
        List<Component> out = new ArrayList<>();
        Component block = blocker();
        if (block != null && !(name.isBlank() && !updateMode())) {
            out.add(block);
        }
        out.addAll(warnings());
        return out;
    }

    private float warningsHeight(float w) {
        float h = 0f;
        for (Component c : warningLines()) {
            h += UiText.wrap(c, w - 14f, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION) + 2f;
        }
        return Math.max(h, 1f);
    }

    private void paintWarnings(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        Component block = blocker();
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y;
            for (Component c : warningLines()) {
                boolean err = c == block;
                var lines = UiText.wrap(c, w - 14f, TextRole.CAPTION);
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.icon(err ? UiIcon.ERROR : UiIcon.WARNING, x, cy + 1f, UiTheme.ICON_SMALL,
                        err ? UiTheme.DANGER : UiTheme.AMBER);
                b.lines(lines, x + 12f, cy, TextRole.CAPTION, err ? UiTheme.DANGER_TEXT : UiTheme.TEXT_SECONDARY);
                cy += lines.size() * UiText.lineHeight(TextRole.CAPTION) + 2f;
            }
        }
    }

    private List<Component> statusLines() {
        List<Component> out = new ArrayList<>();
        if (progress != null) {
            out.add(progress);
        }
        if (error != null) {
            out.add(error);
        }
        out.addAll(serverErrors);
        return out;
    }

    private float statusHeight(float w) {
        float h = 0f;
        for (Component c : statusLines()) {
            h += UiText.wrap(c, w, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION);
        }
        return Math.max(h, 1f);
    }

    private void paintStatus(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            float cy = y;
            for (Component c : statusLines()) {
                var lines = UiText.wrap(c, w, TextRole.CAPTION);
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.lines(lines, x, cy, TextRole.CAPTION, c == progress ? UiTheme.TEXT_SECONDARY : UiTheme.DANGER_TEXT);
                cy += lines.size() * UiText.lineHeight(TextRole.CAPTION);
            }
        }
    }

    // ================================================================ 卡片摆放

    /** 预览外面那层定高的盒子和它本来的高（并排 150、上下叠 120）；正文显示区更矮时 layoutCard 把它收到一屏高。 */
    private Fixed previewBox;
    private float previewH;

    /** 这一帧主题排好的外壳。 */
    @Nullable
    private DialogStrategy.Box shell;

    /**
     * 外壳和弹窗是同一套：位置问主题的弹窗版式（取消、保存两个按钮，正文是整张表单），
     * 画法走 {@link SwModal#paintShell}，换主题时跟弹窗一起变。
     */
    private void layoutCard() {
        int s = UiCanvas.current().s();
        if (classicWarn != null) {
            // 没有警告 / 状态时整行不占位，免得「更多选项」上面空出一截
            classicWarn.visible = !warningLines().isEmpty();
        }
        if (classicStatus != null) {
            classicStatus.visible = !statusLines().isEmpty();
        }
        if (classicWide) {
            layoutClassicWide(s);
            return;
        }
        if (advSave) {
            layoutAdvancement(s);
            return;
        }
        previewBox.height(previewH);
        DialogStrategy.Box bx = computeShell(s);
        // 正文显示区比预览矮时（矮窗口、「更多选项」展开后内容要滚动），预览收到正好一屏高：
        // 滚动到顶时四角都在，上沿到标题栏、下沿到底栏的留白相等
        float room = (float) Math.floor(bx.body().h() * s) / s;
        if (room > 0f && room < previewH) {
            previewBox.height(room);
            bx = computeShell(s);
        }
        shell = bx;
        SwModal.set(closeButton, bx.close());
        SwModal.set(scroll, bx.body());
        SwModal.set(cancelButton, bx.buttons().get(0));
        SwModal.set(saveButton, bx.buttons().get(1));
    }

    private DialogStrategy.Box computeShell(int s) {
        SwScrollView sv = scroll;
        return Ui.skin().dialogLayout().compute(new DialogStrategy.Input(root.fw(), root.fh(),
                book() ? BK_W : MAX_W,
                new float[] {cancelButton.preferredWidth(), saveButton.preferredWidth()},
                innerW -> sv.content().preferredHeight((float) innerW), s));
    }

    private void drawCard(GuiGraphics g) {
        DialogStrategy.Box bx = shell;
        if (bx != null) {
            // 标题前的徽标是保存框独有的（弹窗没有），留着；原版风的经典菜单不画
            boolean plain = Ui.skin().plainControls();
            // 进度的保存框照原型不垫说明框，各节自己画底
            SwModal.paintShell(g, bx, getTitle(), book() || plain || advSave ? null : UiIcon.LOGO, false, advSave);
            if (plain) {
                paintClassicSubtitle(g, bx);
            }
            if (classicWide && previewBox.fh() > 0f) {
                paintCentered(g, classicSizeText(), previewBox.fx(), previewBox.fy() + previewBox.fh() + 4f,
                        previewBox.fw());
            }
        }
    }

    @Override
    protected void drawContent(GuiGraphics g, float mx, float my, float pt) {
        // 卡片本身由 root 画（它是第一个控件，在其它控件下面）
    }

    // ================================================================ 状态

    private void refresh() {
        if (saveButton == null) {
            return;
        }
        boolean ok = blocker() == null && req == 0;
        saveButton.enabled(ok);
        saveButton.loading(req != 0);
        Component b = blocker();
        saveButton.tooltip(b == null ? null : SwTooltip.of(b));
        for (SwPanel r : sameRows) {
            r.visible = sameName() != null;
        }
        updateEntityHint();
        if (idField != null) {
            idField.readOnly(updateMode());
        }
    }

    @Override
    public void tick() {
        super.tick();
        SwWidget entRow = entitiesRow != null ? entitiesRow : entitiesBookRow;
        if (revealEntities && entRow != null && scroll != null && entRow.fh() > 0f) {
            revealEntities = false;
            scroll.ensureVisible(entRow, true);
        }
        // 失败原因排在可滚表单的最底下，不滚过去看不到（只在它确实在滚动区里时滚）
        if (revealStatus && statusPaint != null && statusPaint.visible && scroll != null && statusPaint.fh() > 0f) {
            revealStatus = false;
            for (SwWidget w = statusPaint.parent(); w != null; w = w.parent()) {
                if (w == scroll) {
                    scroll.ensureVisible(statusPaint, true);
                    break;
                }
            }
        }
        if ((Ui.skin().plainControls() || advSave) && idField != null && !idManual && !updateMode()) {
            // 勾着「自动」时输入框跟着名称和库列表走（列表晚到时自动 ID 会变）
            String auto = effectiveId();
            if (!auto.equals(idField.value())) {
                idField.setValue(auto);
            }
        }
        if (!scanDone) {
            scanStep();
            if (scanDone) {
                refresh();
            }
        }
        SelectionBox now = SwClientServices.selection().current();
        if (!updateMode() || box == null) {
            if (now != null && !now.equals(box)) {
                box = now;
                startScan();
                if (preview != null && box.complete()) {
                    preview.setSource(PreviewSource.ofClientLevel(box));
                }
            }
        }
        if (--entityCountAge <= 0) {
            entityCountAge = 10;
            entityCount = countEntities();
        }
        refresh();
    }

    /**
     * 按当前选区数客户端看得到的实体（和抓取的「除玩家外全部」同一套过滤）。不在那个维度、选区没点完就是 -1；
     * 超出实体追踪距离的客户端本来就看不到，少数不影响提示的用处。
     */
    private int countEntities() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || box == null || !box.complete() || !mc.level.dimension().equals(box.dim())) {
            return -1;
        }
        BoundingBox b = box.box();
        AABB aabb = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1);
        return mc.level.getEntities((Entity) null, aabb,
                e -> aabb.contains(e.position()) && RegionCapturer.accept(e, EntityFilter.ALL_NON_PLAYER)).size();
    }

    // ================================================================ 提交

    private SaveForm form(ConflictPolicy conflict, String targetId) {
        return new SaveForm(targetId, updateMode() ? updateName : name.trim(), description.trim(), category,
                List.copyOf(tags), air, entities, List.copyOf(ignore), stripStructureBlocks, sink, conflict, generate,
                rarity, place, List.copyOf(dims), List.copyOf(biomes));
    }

    private void submit() {
        if (blocker() != null || req != 0) {
            return;
        }
        if (updateMode()) {
            send(form(ConflictPolicy.OVERWRITE, updateId));
            return;
        }
        EntrySummary same = sameName();
        if (same != null && updateExisting) {
            send(form(ConflictPolicy.OVERWRITE, same.id()));
        } else if (same != null) {
            // 重名提示那一行已经让人选了「另存为新的」，不再回头问一遍「刚好有人存了同名的结构」
            send(form(ConflictPolicy.RENAME, effectiveId()));
        } else {
            send(form(ConflictPolicy.ASK, effectiveId()));
        }
    }

    private void send(SaveForm f) {
        error = null;
        serverErrors.clear();
        progress = Names.t("save.sending");
        lastCategory = category;
        req = ClientRequests.send(r -> new C2SSaveRequest(r, f), reply -> onReply(reply, f));
        refresh();
    }

    private void onReply(Object reply, SaveForm f) {
        if (reply instanceof S2CProgress p) {
            progress = Names.t("save.progress", Math.round(p.fraction() * 100));
            return;
        }
        req = 0;
        progress = null;
        if (reply instanceof S2CSaveResult r) {
            handleResult(r, f);
        } else if (reply instanceof S2CRequestFailed fail) {
            error = fail.message();
        }
        revealStatus = error != null || !serverErrors.isEmpty();
        refresh();
    }

    private void handleResult(S2CSaveResult r, SaveForm f) {
        switch (r.status()) {
            case OK -> onSaved(r, f);
            case NAME_TAKEN -> {
                // 服务端只在名称相同时回 NAME_TAKEN，id 就是同名的那个结构；「覆盖」只能指向它
                String existing = r.id();
                String suggested = r.suggestedId().isEmpty() ? SaveIds.suggest(f.name(), takenIds()) : r.suggestedId();
                ConfirmModal.openChoice(this, Names.t("save.same_name", f.name()), Names.t("save.name_taken_body"),
                        // 按钮顺序：取消（幽灵）在最前，另存为在最后当主操作，别让「取消」成了橙色主按钮
                        List.of(Names.t("confirm.cancel"), Names.t("save.overwrite"),
                                Names.t("save.save_as", suggested)), -1, i -> {
                            if (i == 1) {
                                send(withConflict(f, ConflictPolicy.OVERWRITE, existing));
                            } else if (i == 2) {
                                send(withConflict(f, ConflictPolicy.RENAME, suggested));
                            }
                        });
            }
            case INVALID -> {
                for (FieldError fe : r.errors()) {
                    serverErrors.add(ParamRows.text(fe));
                }
                if (serverErrors.isEmpty()) {
                    error = Names.t("save.status.invalid");
                }
            }
            default -> {
                // 读写出错时服务端在 errors 里放一条「哪一步、什么原因」，有就用它代替笼统的状态
                for (FieldError fe : r.errors()) {
                    serverErrors.add(ParamRows.text(fe));
                }
                if (serverErrors.isEmpty()) {
                    error = Names.t("save.status." + r.status().getSerializedName());
                }
            }
        }
    }

    private static SaveForm withConflict(SaveForm f, ConflictPolicy c, String id) {
        return new SaveForm(id, f.name(), f.description(), f.category(), f.tags(), f.air(), f.entities(), f.ignore(),
                f.stripStructureBlocks(), f.sink(), c, f.generate(), f.rarity(), f.place(), f.dims(), f.biomes());
    }

    private void onSaved(S2CSaveResult r, SaveForm f) {
        SwClientServices.selection().onSaveSucceeded();
        // 另存为新的时服务端会把名字改成「海边小屋 (2)」：列表里已经有这一条就用它的名字，
        // 还没同步过来就按服务端同样的规则在本地算一遍（这时列表里还没有新这一条）
        EntrySummary saved = LibraryClientState.get().summary(r.id());
        String name;
        if (saved != null && !saved.name().isEmpty()) {
            name = saved.name();
        } else if (f.conflict() == ConflictPolicy.RENAME) {
            name = SaveIds.freeName(f.name(), LibraryClientState.get().summaries());
        } else {
            name = f.name();
        }
        Component msg;
        if (f.conflict() == ConflictPolicy.OVERWRITE) {
            msg = Names.t("save.updated", name);
        } else if (f.generate()) {
            List<Component> dn = new ArrayList<>();
            f.dims().forEach(d -> dn.add(Names.dim(d)));
            msg = Names.t("save.saved", name, Component.translatable(f.rarity().langKey()),
                    f.dims().isEmpty() ? Names.t("dim.summary_all") : Names.joined(dn, 3));
        } else {
            msg = Names.t("save.saved_disabled", name);
        }
        Minecraft mc = Minecraft.getInstance();
        if (parent instanceof StructureLibraryScreen) {
            StructureLibraryScreen next = new StructureLibraryScreen(r.id());
            mc.setScreen(next);
            next.toasts().show(ToastKind.OK, msg);
        } else {
            mc.setScreen(null);
            SwClientServices.toasts().show(ToastKind.OK, msg, true);
        }
    }

    // ================================================================ 关闭

    @Override
    protected boolean beforeClose(Runnable doClose) {
        Minecraft mc = Minecraft.getInstance();
        if (req != 0) {
            ClientRequests.cancel(req);
            req = 0;
        }
        if (parent instanceof StructureLibraryScreen ls) {
            mc.setScreen(new StructureLibraryScreen(ls.selectedId()));
            return true;
        }
        return false;
    }
}
