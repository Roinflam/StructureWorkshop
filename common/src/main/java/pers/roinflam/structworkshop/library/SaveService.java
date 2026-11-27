package pers.roinflam.structworkshop.library;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.ConflictPolicy;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.SaveForm;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 从选区保存结构（设计 6.3）：校验（选区、维度、尺寸、ID、重名）→ 抓取（6.2，报进度）→ IO 线程写一对文件
 * （覆盖时旧模板进 history）→ 主线程更新库、发布快照 → 回结果。
 *
 * <p>重名只看名称（去掉首尾空白、忽略大小写）：ASK 时回 NAME_TAKEN（id 是同名的那个结构）+ 建议的新 ID；
 * OVERWRITE 只换表单点名、且名称相同的那个结构的模板，保留生成设置；RENAME 自动用建议 ID、名字加「 (2)」。
 * ID 被名称不同的结构占着时不算重名，直接换一个没人用的 ID（编号式的取下一个号）。
 */
public final class SaveService {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 出错的是哪一步。 */
    public enum FailStep {
        CAPTURE("capture"), WRITE("write"), READBACK("readback");

        final String key;

        FailStep(String key) {
            this.key = key;
        }
    }

    /**
     * 保存的结果，前四项原样对应 S2CSaveResult。读写出错时 status 仍是 IO_ERROR，
     * step 说明是哪一步、detail 是简短原因（异常类型和消息）；不出错时两者为 null 和空串。
     */
    public record Outcome(SaveStatus status, String id, String suggestedId, List<FieldError> errors,
                          @Nullable FailStep step, String detail) {
        public Outcome(SaveStatus status, String id, String suggestedId, List<FieldError> errors) {
            this(status, id, suggestedId, errors, null, "");
        }

        static Outcome of(SaveStatus s, String id) {
            return new Outcome(s, id, "", List.of());
        }

        static Outcome failed(FailStep step, String id, @Nullable Throwable cause) {
            return new Outcome(SaveStatus.IO_ERROR, id, "", List.of(), step, cause == null ? "" : describe(cause));
        }

        /**
         * 发给客户端的 errors。SaveStatus 在包里按序号写，新加枚举值老客户端会解码失败断线，
         * 所以哪一步、什么原因放成一条 FieldError：老客户端对 IO_ERROR 不看 errors，照旧显示「写文件失败」。
         */
        public List<FieldError> wireErrors() {
            if (step == null) {
                return errors;
            }
            return List.of(FieldError.error("", "msg.save_failed." + step.key, id, why()));
        }

        String why() {
            return detail.isEmpty() ? "?" : detail;
        }
    }

    /** 原因最多留这么长：要塞进聊天栏一行半，长了反而看不清。完整的栈在日志里。 */
    static final int DETAIL_MAX = 160;

    private final Library lib;

    SaveService(Library lib) {
        this.lib = lib;
    }

    /** 命令保存（/sw save &lt;id&gt; [name]）用的表单：全是默认值、停用、不带实体。 */
    public static SaveForm commandForm(String id, String name) {
        return commandForm(id, name, EntityFilter.NONE);
    }

    /** 命令保存（/sw save &lt;id&gt; [entities &lt;档&gt;] [name]）：除实体那一档以外全是默认值、停用。 */
    public static SaveForm commandForm(String id, String name, EntityFilter entities) {
        return new SaveForm(id, name, "", "", List.of(), CaptureAir.SMART, entities, List.of(), true, -1,
                ConflictPolicy.ASK, false, Rarity.NORMAL, SimplePlace.SURFACE, List.of(), List.of());
    }

    /**
     * 提交保存。reply 一定会在主线程回调一次（同步能判断的失败当场回）；progress 在抓取期间按百分比回调。
     */
    public void save(ServerPlayer player, SaveForm rawForm, DoubleConsumer progress, Consumer<Outcome> reply) {
        // 分类键要合规：只有空白算未分类，自建名去掉首尾空白（设计 15.2）。覆盖保存只换模板、
        // 保留原结构的分类，表单里的分类用不上，不合规（旧数据里的 @Home 之类）也按未分类放过
        var category = CategoryKeys.valueOf(rawForm.category());
        if (category.isEmpty() && rawForm.conflict() != ConflictPolicy.OVERWRITE) {
            reply.accept(new Outcome(SaveStatus.INVALID, rawForm.id(), "",
                    List.of(FieldError.error("meta.category", "valid.bad_category", "meta.category"))));
            return;
        }
        SaveForm form = rawForm.withCategory(category.orElse(""));
        LibraryStore store = lib.store;
        UUID uuid = player.getUUID();
        SelectionBox sel = lib.selections.get(uuid);
        if (sel == null || !sel.complete()) {
            reply.accept(Outcome.of(SaveStatus.INCOMPLETE, form.id()));
            return;
        }
        if (!player.level().dimension().equals(sel.dim())) {
            reply.accept(Outcome.of(SaveStatus.WRONG_DIMENSION, form.id()));
            return;
        }
        Vec3i size = sel.size();
        int maxAxis = SwConfig.SELECTION_MAX_AXIS.get();
        if (size.getX() > maxAxis || size.getY() > maxAxis || size.getZ() > maxAxis
                || sel.volume() > SwConfig.SELECTION_MAX_VOLUME.get()) {
            reply.accept(Outcome.of(SaveStatus.TOO_BIG, form.id()));
            return;
        }
        // 选区里每个区块都要挂票加载（没生成的当场生成），扁平的大选区体积不超也能一下拖进几十万个区块
        int chunks = RegionCapturer.chunkCount(sel.box());
        int maxChunks = SwConfig.SELECTION_MAX_CHUNKS.get();
        if (chunks > maxChunks) {
            reply.accept(new Outcome(SaveStatus.TOO_BIG, form.id(), "", List.of(FieldError.error("",
                    "msg.sel_too_many_chunks", String.valueOf(chunks), String.valueOf(maxChunks)))));
            return;
        }
        String name = form.name().trim();
        Set<String> used = store.usedIds();
        String id = form.id().trim();
        if (id.isEmpty()) {
            id = Ids.slug(name);
            if (id.isEmpty()) {
                id = Ids.nextNumbered(used);
            }
        }
        if (!Ids.valid(id)) {
            reply.accept(new Outcome(SaveStatus.INVALID, form.id(), "",
                    List.of(FieldError.error("id", "valid.bad_id", id))));
            return;
        }
        if (name.isEmpty()) {
            name = id;
        }
        String byName = store.findByName(name, null);
        boolean idTaken = store.contains(id) || store.isBusy(id);
        String overwrite = null;
        // 「ID 撞了」和「名称撞了」分开处理：ID 是编号、名字不同的已有结构跟这次保存毫无关系，
        // 自动换一个没人用的 ID 就行，绝不能问「要不要覆盖它」（客户端没拿到列表时编出来的号常常撞）。
        // 只有名称相同才算重名，NAME_TAKEN 回的 id 一定是那个同名结构。
        switch (form.conflict()) {
            case ASK -> {
                if (byName != null) {
                    reply.accept(new Outcome(SaveStatus.NAME_TAKEN, byName, idTaken ? Ids.suggest(id, used) : id,
                            List.of()));
                    return;
                }
                if (idTaken) {
                    id = Ids.suggest(id, used);
                }
            }
            case OVERWRITE -> {
                // 只覆盖表单点名的那一个，而且它的名称必须和这次保存的名称一致
                StructureEntry target = store.entry(id);
                if (target != null && Ids.nameKey(target.meta().name()).equals(Ids.nameKey(name))) {
                    overwrite = id;
                } else if (byName != null) {
                    // 点名的不是同名的那个（被改名了、或者 ID 指错了）：回去重新问一遍，问的是真正同名的那个
                    reply.accept(new Outcome(SaveStatus.NAME_TAKEN, byName, idTaken ? Ids.suggest(id, used) : id,
                            List.of()));
                    return;
                } else {
                    reply.accept(new Outcome(SaveStatus.INVALID, id, "",
                            List.of(FieldError.error("id", "msg.overwrite_mismatch", name))));
                    return;
                }
            }
            case RENAME -> {
                if (idTaken) {
                    id = Ids.suggest(id, used);
                }
                if (byName != null) {
                    name = lib.ops.freeName(name);
                }
            }
        }
        if (lib.capturer.busyFor(uuid)) {
            reply.accept(Outcome.of(SaveStatus.BUSY, id));
            return;
        }
        String by = player.getGameProfile().getName();
        ServerLevel level = player.serverLevel();
        BoundingBox box = sel.box();
        if (overwrite != null) {
            LibraryStore.StoredItem it = store.get(overwrite);
            if (it == null || it.readOnly()) {
                reply.accept(new Outcome(SaveStatus.INVALID, overwrite, "",
                        List.of(FieldError.error("id", "msg.read_only", overwrite))));
                return;
            }
            if (store.isBusy(overwrite)) {
                reply.accept(Outcome.of(SaveStatus.BUSY, overwrite));
                return;
            }
            startOverwrite(player, level, box, form, overwrite, by, progress, reply);
            return;
        }
        // 新建：先拿占位模板信息过一遍校验器（模板段的问题等抓完再说），免得读完几百万方块才发现参数不对
        Instant now = Instant.now();
        StructureEntry draft = entryFor(id, name, form, placeholderInfo(size, form.air()), level, by, now);
        List<FieldError> errors = new ArrayList<>();
        List<StructureEntry> others = new ArrayList<>(store.snapshot().all().values());
        for (FieldError fe : EntryValidator.validate(draft, store.validation().create(others))) {
            if (fe.severity() == Severity.ERROR && !fe.path().startsWith("template")) {
                errors.add(fe);
            }
        }
        if (!errors.isEmpty()) {
            reply.accept(new Outcome(SaveStatus.INVALID, id, "", errors));
            return;
        }
        if (!store.reserve(id)) {
            // 只剩 ID 撞车（名称上面已经查过）：同样换一个新 ID，不当成重名
            id = Ids.suggest(id, store.usedIds());
            if (!store.reserve(id)) {
                reply.accept(Outcome.of(SaveStatus.BUSY, id));
                return;
            }
        }
        String fid = id;
        String fname = name;
        RegionCapturer.Job job = lib.capturer.start(uuid, level, box,
                RegionCapturer.Options.of(form.air(), form.entities(), form.ignore(), form.stripStructureBlocks(), by),
                progress, (r, f, cause) -> {
                    if (r == null) {
                        store.release(fid);
                        reply.accept(captureFailed(f, fid, cause));
                        return;
                    }
                    finishNew(player, fid, fname, form, r, by, reply);
                });
        if (job == null) {
            store.release(id);
            reply.accept(Outcome.of(SaveStatus.BUSY, id));
        }
    }

    private static Outcome captureFailed(@Nullable RegionCapturer.Failure f, String id, @Nullable Throwable cause) {
        if (f == RegionCapturer.Failure.UNLOADED) {
            return Outcome.of(SaveStatus.UNLOADED, id);
        }
        if (f == RegionCapturer.Failure.CANCELLED) {
            return Outcome.of(SaveStatus.BUSY, id);
        }
        return Outcome.failed(FailStep.CAPTURE, id, cause);
    }

    /** 写文件这一步的异常：读回校验没过单独算，其余都是写出错。 */
    static Outcome writeFailed(String id, Throwable e) {
        return Outcome.failed(e instanceof EntryOps.ReadbackException ? FailStep.READBACK : FailStep.WRITE, id, e);
    }

    /** 「类型: 消息」，有更深的根因时接在后面，截到 {@link #DETAIL_MAX}。 */
    public static String describe(Throwable e) {
        String s = e instanceof EntryOps.ReadbackException rb ? rb.getMessage() : brief(e);
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root != e && !(e instanceof EntryOps.ReadbackException)) {
            String r = brief(root);
            if (!s.contains(r)) {
                s += " <- " + r;
            }
        }
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() <= DETAIL_MAX ? s : s.substring(0, DETAIL_MAX - 1) + "…";
    }

    /**
     * 读选区、写文件、读回校验三步出错时给玩家看的一行：哪一步、简短原因、看日志。别的结果返回 null。
     * 保存框关掉以后只剩一条「写文件失败」的通知，所以界面保存也往聊天栏发这一行；命令保存直接回这一行。
     */
    public static @Nullable Component failureLine(Outcome o) {
        if (o.step() == null) {
            return null;
        }
        // 老版本客户端没有这几个语言键，给英文原文兜底
        String fallback = switch (o.step()) {
            case CAPTURE -> "Could not save %s: an error occurred while reading the selection (%s). "
                    + "See the server log for details.";
            case WRITE -> "Could not save %s: an error occurred while writing the structure file (%s). "
                    + "See the server log for details.";
            case READBACK -> "Could not save %s: the structure file was written but failed verification "
                    + "when read back (%s). See the server log for details.";
        };
        return Component.translatableWithFallback("structworkshop.msg.save_failed." + o.step().key, fallback,
                o.id(), o.why()).withStyle(ChatFormatting.RED);
    }

    private static String brief(Throwable e) {
        String n = e.getClass().getSimpleName();
        // 文件系统异常的消息是完整路径，放进聊天栏要折三行；只留文件名，全路径在日志里
        if (e instanceof java.nio.file.FileSystemException f && f.getFile() != null) {
            StringBuilder b = new StringBuilder(n).append(": ").append(fileName(f.getFile()));
            if (f.getOtherFile() != null) {
                b.append(" -> ").append(fileName(f.getOtherFile()));
            }
            if (f.getReason() != null && !f.getReason().isBlank()) {
                b.append(" (").append(f.getReason()).append(')');
            }
            return b.toString();
        }
        String m = e.getMessage();
        return m == null || m.isBlank() ? n : n + ": " + m;
    }

    private static String fileName(String path) {
        int i = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return i < 0 ? path : path.substring(i + 1);
    }

    static StructureEntry.TemplateInfo placeholderInfo(Vec3i size, CaptureAir air) {
        return new StructureEntry.TemplateInfo("0000000000000000", size, 0, 0, 0, air, 0, List.of(), List.of());
    }

    /** 新结构的参数：默认值 → 套表单（稀有度、放在哪、维度、群系、嵌入层数、开关） → 名称、作者。 */
    static StructureEntry entryFor(String id, String name, SaveForm form, StructureEntry.TemplateInfo info,
                                   ServerLevel level, String by, Instant now) {
        StructureEntry base = StructureEntry.defaults(id, info, level.dimension(), by, now);
        StructureEntry e = SimpleMappings.applySaveForm(base, form);
        StructureEntry.Meta m = e.meta();
        return e.withMeta(new StructureEntry.Meta(name, m.description(), m.category(), m.tags(), by, m.notes(), now,
                now, by));
    }

    private void finishNew(ServerPlayer player, String id, String name, SaveForm form, RegionCapturer.Result r,
                           String by, Consumer<Outcome> reply) {
        ServerLevel level = player.serverLevel();
        Instant now = Instant.now();
        lib.io.execute(() -> {
            EntryOps.Written w;
            StructureEntry[] holder = new StructureEntry[1];
            try {
                w = lib.ops.writePair(id, r.template(), false, written -> {
                    StructureEntry.TemplateInfo info = LibraryStore.infoOf(written.probe(), form.air(),
                            r.groundLayer());
                    holder[0] = entryFor(id, name, form, info, level, by, now);
                    return holder[0];
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                LOGGER.error("structworkshop: cannot write structure {}", id, e);
                lib.main.execute(() -> {
                    lib.store.release(id);
                    reply.accept(writeFailed(id, e));
                });
                return;
            }
            lib.main.execute(() -> {
                StructureEntry e = holder[0];
                lib.store.install(id, e, new JsonObject(), w.probe());
                lib.edits.recordAll(id, e.revision(), by);
                lib.store.publish();
                // 先发「已保存」，回调里命令保存可能还要补一行提示，顺序才对
                announce(player, e, r);
                reply.accept(Outcome.of(SaveStatus.OK, id));
            });
        });
    }

    private void startOverwrite(ServerPlayer player, ServerLevel level, BoundingBox box, SaveForm form, String id,
                                String by, DoubleConsumer progress, Consumer<Outcome> reply) {
        LibraryStore store = lib.store;
        store.markBusy(id);
        RegionCapturer.Job job = lib.capturer.start(player.getUUID(), level, box,
                RegionCapturer.Options.of(form.air(), form.entities(), form.ignore(), form.stripStructureBlocks(), by),
                progress, (r, f, cause) -> {
                    if (r == null) {
                        store.clearBusy(id);
                        reply.accept(captureFailed(f, id, cause));
                        return;
                    }
                    lib.io.execute(() -> {
                        EntryOps.Written w;
                        try {
                            w = lib.ops.writePair(id, r.template(), true, written -> null);
                        } catch (IOException | RuntimeException | OutOfMemoryError e) {
                            LOGGER.error("structworkshop: cannot replace template of {}", id, e);
                            lib.main.execute(() -> {
                                store.clearBusy(id);
                                reply.accept(writeFailed(id, e));
                            });
                            return;
                        }
                        lib.main.execute(() -> {
                            store.clearBusy(id);
                            store.templateReplaced(id, w.probe());
                            StructureEntry.TemplateInfo info = LibraryStore.infoOf(w.probe(), form.air(),
                                    r.groundLayer());
                            int[] dropped = new int[1];
                            StructureEntry e = lib.edits.commit(id, cur -> {
                                // 换了模板：坐标已经不是容器的单设去掉（设计 15.3）
                                StructureEntry next = LibraryStore.withTemplatePruned(cur, info);
                                dropped[0] = cur.loot().overrides().size() - next.loot().overrides().size();
                                if (form.sink() != cur.position().sink()) {
                                    // 嵌入深度跟模板走：「放在」多选时每种放法一起改（设计 3.3a）
                                    List<StructureEntry.PlaceOption> all = new ArrayList<>();
                                    for (StructureEntry.PlaceOption o : next.places()) {
                                        StructureEntry.PositionRules p = o.position();
                                        all.add(new StructureEntry.PlaceOption(new StructureEntry.PositionRules(
                                                p.heightMode(), p.sample(), p.minY(), p.maxY(), p.autoRange(),
                                                p.relativeToSeaLevel(), form.sink(), p.yOffset(), p.water(),
                                                p.minWaterDepth(), p.maxWaterDepth(), p.maxSlope(), p.minCover(),
                                                p.solidRatio(), p.needHeadroom()), o.air(), o.adapt(),
                                                o.foundation(), o.clear()));
                                    }
                                    next = next.withPlaces(all);
                                }
                                return next;
                            }, by);
                            store.publish();
                            if (e != null) {
                                announce(player, e, r);
                                if (dropped[0] > 0) {
                                    player.sendSystemMessage(Component.translatable(
                                            "structworkshop.msg.loot_overrides_dropped", dropped[0]));
                                }
                            }
                            reply.accept(Outcome.of(SaveStatus.OK, id));
                        });
                    });
                });
        if (job == null) {
            store.clearBusy(id);
            reply.accept(Outcome.of(SaveStatus.BUSY, id));
        }
    }

    /** 保存后的聊天提示：会怎么出现、去掉了几个命令方块、太大不会自然生成。 */
    private static void announce(ServerPlayer player, StructureEntry e, RegionCapturer.Result r) {
        String name = e.meta().name();
        if (e.enabled()) {
            Component rarity = SimpleMappings.rarityOf(e).map(x -> (Component) Component.translatable(x.langKey()))
                    .orElse(Component.translatable("structworkshop.rarity.custom"));
            player.sendSystemMessage(Component.translatable("structworkshop.msg.saved", name, rarity,
                    e.template().blocks(), e.placement().spacing() * 16));
        } else {
            player.sendSystemMessage(Component.translatable("structworkshop.msg.saved_disabled", name, e.id()));
        }
        if (r.strippedCommandBlocks() > 0) {
            player.sendSystemMessage(Component.translatable("structworkshop.msg.stripped_cmd",
                    r.strippedCommandBlocks()));
        }
        if (!e.naturalAllowed()) {
            player.sendSystemMessage(Component.translatable("structworkshop.msg.too_big_natural",
                    SwIds.NATURAL_MAX_HORIZONTAL));
        }
    }

    /** 测试用：不经过选区，直接抓一个框（给抓取测试拿结果）。 */
    public @Nullable RegionCapturer.Job captureBox(ServerLevel level, BlockPos a, BlockPos b,
                                                    RegionCapturer.Options opts,
                                                    java.util.function.BiConsumer<RegionCapturer.Result,
                                                            RegionCapturer.Failure> done) {
        return lib.capturer.start(null, level, BoundingBox.fromCorners(a, b), opts, f -> {
        }, (r, f, cause) -> done.accept(r, f));
    }
}
