package pers.roinflam.structworkshop.overrides.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.service.OverridesApi;

/**
 * 五个内容动作，网络包和命令都从这里走。
 * <p>
 * C2SNativeAction.arg 是一个 JSON 对象（可以是空串），各动作认的键：
 * ADOPT_TEMPLATE {entry?: 想要的条目 ID}；APPLY_TEMPLATE {entry?: 条目 ID，缺省是 origin 指向这个模板的那个}；
 * SET_REPLACED_BY {entry: 条目 ID，空串或缺省 = 取消顶替}；REVERT_TEMPLATE、GENERATE_SAMPLE 不带参数。
 */
public final class ContentActions {
    /** 顶替者最长水平边：整座顶替不走分块接力。 */
    public static final int MAX_REPLACER_WIDTH = 248;
    /** jar 里每组承载结构 32 个（substitute_normal_00..31 / substitute_late_00..31）。 */
    public static final int CARRIERS_PER_STAGE = 32;

    private ContentActions() {
    }

    public static JsonObject parseArg(String arg) {
        if (arg == null || arg.isBlank()) {
            return new JsonObject();
        }
        try {
            JsonElement e = JsonParser.parseString(arg);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException e) {
            return new JsonObject();
        }
    }

    static @Nullable String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    static int integer(JsonObject o, String key, int def) {
        JsonElement e = o.get(key);
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsInt() : def;
        } catch (RuntimeException ex) {
            return def;
        }
    }

    public static CompletableFuture<ContentResult> run(Library lib, ServerPlayer player, NativeAction action,
                                                       List<ResourceLocation> ids, String arg, boolean confirm) {
        MinecraftServer server = player.getServer();
        JsonObject a = parseArg(arg);
        String by = player.getGameProfile().getName();
        if (ids.isEmpty()) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "no_ids"));
        }
        ResourceLocation first = ids.get(0);
        ResourceLocation pool = a.has("pool") ? ResourceLocation.tryParse(String.valueOf(str(a, "pool"))) : null;
        if (a.has("pool") && pool == null) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "pool_not_found",
                    String.valueOf(str(a, "pool"))));
        }
        if (pool != null && action == NativeAction.ADOPT_TEMPLATE) {
            return PoolEditor.copyForPool(lib, server, pool, first, str(a, "entry"), by);
        }
        if (pool != null && action == NativeAction.APPLY_TEMPLATE) {
            String entry = str(a, "entry");
            if (entry == null || entry.isEmpty()) {
                return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "entry_missing", ""));
            }
            return PoolEditor.addToPool(lib, server, pool, first, entry, integer(a, "weight", 0));
        }
        return switch (action) {
            case ADOPT_TEMPLATE -> AdoptService.adopt(lib, server, first, str(a, "entry"), by);
            case APPLY_TEMPLATE -> applyTemplate(lib, server, first, str(a, "entry"), confirm);
            case REVERT_TEMPLATE -> revertAll(lib, server, ids, a);
            case GENERATE_SAMPLE -> SampleGenerator.generate(lib, player, first);
            case SET_REPLACED_BY -> {
                String entry = str(a, "entry");
                List<ContentResult> out = new ArrayList<>();
                for (ResourceLocation id : ids) {
                    out.add(setReplacedBy(lib, server, id, entry == null || entry.isEmpty() ? null : entry));
                }
                yield TemplateSubstitution.done(ContentResult.merge(out));
            }
            default -> TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "not_content"));
        };
    }

    static CompletableFuture<ContentResult> applyTemplate(Library lib, MinecraftServer server, ResourceLocation tpl,
                                                          @Nullable String entry, boolean confirm) {
        String e = entry == null || entry.isEmpty()
                ? AdoptService.findAdopted(lib, StructureEntry.Origin.KIND_TEMPLATE, tpl) : entry;
        if (e == null) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.NOT_FOUND, "not_adopted",
                    tpl.toString()));
        }
        return TemplateSubstitution.apply(lib, server, tpl, e, confirm);
    }

    private static CompletableFuture<ContentResult> revertAll(Library lib, MinecraftServer server,
                                                              List<ResourceLocation> ids, JsonObject a) {
        CompletableFuture<List<ContentResult>> chain = CompletableFuture.completedFuture(new ArrayList<>());
        for (ResourceLocation id : ids) {
            chain = chain.thenCompose(list -> (PoolEditor.isAddedTemplate(id) ? PoolEditor.revertAdded(lib, server, id)
                    : TemplateSubstitution.revert(lib, server, id)).thenApply(r -> {
                list.add(r);
                return list;
            }));
        }
        return chain.thenApply(ContentResult::merge);
    }

    /** 整座顶替；entry 为 null = 取消。 */
    public static ContentResult setReplacedBy(Library lib, MinecraftServer server, ResourceLocation structure,
                                              @Nullable String entry) {
        OverridesApi api = SwServices.overrides();
        if (api == OverridesApi.NOOP) {
            return ContentResult.fail(NativeActionStatus.UNAVAILABLE, "unavailable");
        }
        if (structure.getNamespace().equals(SwIds.MODID)) {
            return ContentResult.fail(NativeActionStatus.INVALID, "own_structure", structure.toString());
        }
        boolean known = server.registryAccess().registryOrThrow(Registries.STRUCTURE).containsKey(structure);
        OverridesSnapshot snap = api.snapshot();
        if (entry != null) {
            if (!known) {
                return ContentResult.fail(NativeActionStatus.NOT_FOUND, "structure_not_found", structure.toString());
            }
            LibraryStore.StoredItem it = lib.store().get(entry);
            if (it == null || it.entry() == null) {
                return ContentResult.fail(NativeActionStatus.NOT_FOUND, "entry_missing", entry);
            }
            if (it.fileHash().isEmpty()) {
                return ContentResult.fail(NativeActionStatus.ERROR, "template_missing", entry);
            }
            if (EntryValidator.hasErrors(it.problems())) {
                return ContentResult.fail(NativeActionStatus.INVALID, "entry_has_errors", entry);
            }
            Vec3i size = it.entry().template().size();
            if (Math.max(size.getX(), size.getZ()) > MAX_REPLACER_WIDTH) {
                return ContentResult.fail(NativeActionStatus.INVALID, "replacer_too_wide", entry,
                        String.valueOf(MAX_REPLACER_WIDTH));
            }
            WorkshopStage stage = it.entry().terrain().stage();
            int used = 0;
            for (Map.Entry<ResourceLocation, OverridesSnapshot.StructureRecord> r : snap.structures().entrySet()) {
                String other = r.getValue().replacedBy();
                if (other == null || r.getKey().equals(structure)) {
                    continue;
                }
                StructureEntry oe = lib.store().entry(other);
                if (oe != null && oe.terrain().stage() == stage) {
                    used++;
                }
            }
            if (used >= CARRIERS_PER_STAGE) {
                return ContentResult.fail(NativeActionStatus.BLOCKED, "carriers_full",
                        String.valueOf(CARRIERS_PER_STAGE));
            }
        }
        JsonObject changes = new JsonObject();
        if (entry == null) {
            changes.add("replacedBy", JsonNull.INSTANCE);
        } else {
            changes.addProperty("replacedBy", entry);
        }
        EditResult er = api.submitInternal(NativeKind.STRUCTURE, structure, changes);
        ContentResult bad = fromEdit(er);
        if (bad != null) {
            return bad;
        }
        Component line = entry == null ? ContentResult.tr("replace_cleared", structure.toString())
                : ContentResult.tr("replaced_by", structure.toString(), entry);
        return ContentResult.ok(entry == null ? "" : entry, List.of(line));
    }

    /** 改动表没收下时转成动作结果；收下了返回 null。 */
    static @Nullable ContentResult fromEdit(EditResult er) {
        if (er.status() == NativeEditStatus.OK || er.status() == NativeEditStatus.MERGED) {
            return null;
        }
        List<Component> lines = new ArrayList<>();
        for (FieldError f : er.errors()) {
            lines.add(Component.translatable("structworkshop." + f.key(), f.args().toArray()));
        }
        NativeActionStatus st = switch (er.status()) {
            case INVALID -> NativeActionStatus.INVALID;
            case DENIED -> NativeActionStatus.DENIED;
            case NOT_FOUND -> NativeActionStatus.NOT_FOUND;
            case UNAVAILABLE -> NativeActionStatus.UNAVAILABLE;
            case BUSY -> NativeActionStatus.BLOCKED;
            default -> NativeActionStatus.ERROR;
        };
        if (lines.isEmpty()) {
            lines.add(ContentResult.tr("record_failed", er.status().name()));
        }
        return new ContentResult(st, "", lines, 0, 1);
    }
}
