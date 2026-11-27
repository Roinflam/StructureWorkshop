package pers.roinflam.structworkshop.overrides.content;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.Ids;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.library.NbtImporter;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 把游戏里的模板、取样出来的结构直接建成库条目（不经过保存框）。新条目停用、带 origin，
 * 拼图方块、数据模式的结构方块、空气原样留着，模板里没写到的格子是空位。
 */
public final class AdoptService {
    private static final Logger LOGGER = LogUtils.getLogger();
    // 选好 ID、文件还没写完的这段时间里占着，免得两次拿进库撞到同一个 ID；只在主线程上碰
    private static final Set<String> RESERVED = new HashSet<>();

    private AdoptService() {
    }

    /** 库里 origin 指向这个模板 / 结构的条目，按 ID 排第一个；没有返回 null。 */
    public static @Nullable String findAdopted(Library lib, String kind, ResourceLocation id) {
        String best = null;
        String want = id.toString();
        for (LibraryStore.StoredItem it : lib.store().items()) {
            StructureEntry e = it.entry();
            if (e != null && e.origin().kind().equals(kind) && e.origin().id().equals(want)
                    && (best == null || it.id.compareTo(best) < 0)) {
                best = it.id;
            }
        }
        return best;
    }

    /** 同一个模板已经拿进过库就直接给那个条目。 */
    public static CompletableFuture<ContentResult> adopt(Library lib, MinecraftServer server, ResourceLocation tpl,
                                                         @Nullable String wantedId, String by) {
        String existing = findAdopted(lib, StructureEntry.Origin.KIND_TEMPLATE, tpl);
        if (existing != null) {
            return CompletableFuture.completedFuture(ContentResult.ok(existing,
                    List.of(ContentResult.tr("already_adopted", tpl.toString(), existing))));
        }
        return readAsync(server, tpl).thenComposeAsync(read -> {
            if (read.failure() != null) {
                return TemplateSubstitution.done(read.failure());
            }
            CompoundTag tag = read.tag();
            StructureEntry.Origin origin = new StructureEntry.Origin(StructureEntry.Origin.KIND_TEMPLATE,
                    tpl.toString(), TemplateReader.size(tag));
            return create(lib, null, tag, origin, lastSegment(tpl), wantedId, by)
                    .thenApply(r -> r.ok() ? r.withLine(ContentResult.tr("adopted", tpl.toString(), r.entryId())) : r);
        }, lib.main());
    }

    /** tag 和 failure 正好一个不为 null。 */
    record Read(@Nullable CompoundTag tag, @Nullable ContentResult failure) {
    }

    /** 在后台线程上读游戏里的模板；没找到、太大、读坏了都变成给玩家看的结果，原因写进日志。 */
    static CompletableFuture<Read> readAsync(MinecraftServer server, ResourceLocation tpl) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                TemplateReader.Raw raw = TemplateReader.read(server, tpl);
                return raw != null ? new Read(raw.tag(), null) : new Read(null,
                        ContentResult.fail(NativeActionStatus.NOT_FOUND, "template_not_found", tpl.toString()));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: cannot read template {}: {}", tpl, e.toString());
                return new Read(null, readFailure(tpl, e));
            }
        }, Util.backgroundExecutor());
    }

    public static ContentResult readFailure(ResourceLocation tpl, Throwable e) {
        TemplateReader.TooLarge tl = TemplateReader.tooLarge(e);
        return tl != null
                ? ContentResult.fail(NativeActionStatus.ERROR, "template_too_large", tpl.toString(), tl.limit >> 20)
                : ContentResult.fail(NativeActionStatus.ERROR, "io_error");
    }

    static String lastSegment(ResourceLocation id) {
        String p = id.getPath();
        int i = p.lastIndexOf('/');
        return i < 0 ? p : p.substring(i + 1);
    }

    /**
     * 主线程上调。template 和 rawNbt 二选一：给了 rawNbt 就在 IO 线程上照导入 .nbt 的办法解析。
     */
    public static CompletableFuture<ContentResult> create(Library lib, @Nullable SwTemplate template,
                                                          @Nullable CompoundTag rawNbt, StructureEntry.Origin origin,
                                                          String name, @Nullable String wantedId, String by) {
        return create(lib, template, rawNbt, id -> origin, name, wantedId, by);
    }

    /** 来源要用到新条目 ID 时（照池里小块新做的那种）用这个。 */
    public static CompletableFuture<ContentResult> create(Library lib, @Nullable SwTemplate template,
                                                          @Nullable CompoundTag rawNbt,
                                                          Function<String, StructureEntry.Origin> originOf,
                                                          String name, @Nullable String wantedId, String by) {
        LibraryStore store = lib.store();
        Set<String> used = new HashSet<>(store.usedIds());
        used.addAll(RESERVED);
        String id;
        if (wantedId != null && !wantedId.isBlank()) {
            id = wantedId.trim();
            if (!Ids.valid(id)) {
                return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "bad_entry_id", id));
            }
            if (used.contains(id)) {
                return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "entry_taken", id));
            }
        } else {
            id = Ids.valid(name) ? name : Ids.sanitize(name);
            if (used.contains(id)) {
                id = Ids.suggest(id, used);
            }
        }
        String fid = id;
        RESERVED.add(fid);
        boolean strip = SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
        CompletableFuture<ContentResult> out = new CompletableFuture<>();
        lib.io().submit(() -> {
            SwTemplate t = template;
            if (t == null) {
                t = NbtImporter.parse(rawNbt, strip, by).template();
            }
            Instant now = Instant.now();
            lib.ops().writePair(fid, t, false, written -> {
                StructureEntry e = StructureEntry.defaults(fid, LibraryStore.infoOf(written.probe(), CaptureAir.ALL,
                        written.probe().groundLayer()), Level.OVERWORLD, by, now);
                StructureEntry.Meta m = e.meta();
                return e.withMeta(new StructureEntry.Meta(name, m.description(), m.category(), m.tags(), by,
                        m.notes(), now, now, by)).withOrigin(originOf.apply(fid));
            });
            return Boolean.TRUE;
        }).whenCompleteAsync((ok, err) -> {
            if (err != null) {
                RESERVED.remove(fid);
                Throwable cause = err.getCause() != null ? err.getCause() : err;
                if (cause instanceof NbtImporter.ImportException ie) {
                    out.complete(new ContentResult(NativeActionStatus.ERROR, fid,
                            List.of(net.minecraft.network.chat.Component.translatable("structworkshop." + ie.key,
                                    (Object[]) ie.args)), 0, 1));
                } else if (cause instanceof FileAlreadyExistsException) {
                    out.complete(ContentResult.fail(NativeActionStatus.INVALID, "entry_taken", fid));
                } else {
                    LOGGER.warn("structworkshop: cannot create library entry {}: {}", fid, cause.toString());
                    out.complete(ContentResult.fail(NativeActionStatus.ERROR, "io_error"));
                }
                return;
            }
            // 文件写好后按「手动放进 structures/ 的新文件」重读这一个，入库、校验、发布都走现成的那一套
            store.markNewImport(fid);
            store.reloadOne(fid, by, stats -> {
                RESERVED.remove(fid);
                out.complete(store.get(fid) != null ? ContentResult.ok(fid, List.of())
                        : ContentResult.fail(NativeActionStatus.ERROR, "io_error"));
            });
        }, lib.main());
        return out;
    }
}
