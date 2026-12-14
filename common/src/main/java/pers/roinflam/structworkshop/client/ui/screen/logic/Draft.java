package pers.roinflam.structworkshop.client.ui.screen.logic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.StructureEntry;

public final class Draft {
    private StructureEntry base;
    private StructureEntry working;
    // 回包到之前用户又改的部分，回包后要接着留在草稿里
    @Nullable
    private StructureEntry inFlight;

    public Draft(StructureEntry base) {
        this.base = base;
        this.working = base;
    }

    public StructureEntry base() {
        return base;
    }

    public StructureEntry working() {
        return working;
    }

    public boolean submitting() {
        return inFlight != null;
    }

    public Map<String, JsonElement> changes() {
        return editableDiff(base, working);
    }

    // 一个字段算一处，容器单设表按改了几个容器算，不然同时改三个箱子也只显示 1 处
    public int count() {
        int n = 0;
        for (String path : changes().keySet()) {
            n += path.equals(OVERRIDES) ? overridesChanged(base.loot(), working.loot()) : 1;
        }
        return n;
    }

    private static final String OVERRIDES = "loot.overrides";

    // 只是顺序变了时算 1 处（表确实变了）
    static int overridesChanged(StructureEntry.LootRules from, StructureEntry.LootRules to) {
        Map<BlockPos, StructureEntry.LootOverride> a = from.byPos();
        Map<BlockPos, StructureEntry.LootOverride> b = to.byPos();
        Set<BlockPos> all = new HashSet<>(a.keySet());
        all.addAll(b.keySet());
        int n = 0;
        for (BlockPos p : all) {
            if (!Objects.equals(a.get(p), b.get(p))) {
                n++;
            }
        }
        return Math.max(1, n);
    }

    public boolean dirty() {
        return !changes().isEmpty();
    }

    public void update(UnaryOperator<StructureEntry> fn) {
        working = fn.apply(working);
    }

    public void set(String path, JsonElement value) throws EntryFormatException {
        working = EntryPaths.apply(working, Map.of(path, value));
    }

    public void discard() {
        working = base;
        inFlight = null;
    }

    public Map<String, JsonElement> beginSubmit() {
        inFlight = working;
        return changes();
    }

    public void submitFailed() {
        inFlight = null;
    }

    public void rebase(StructureEntry newBase) {
        StructureEntry submitted = inFlight;
        inFlight = null;
        Map<String, JsonElement> later = submitted == null ? Map.of() : editableDiff(submitted, working);
        base = newBase;
        if (later.isEmpty()) {
            working = newBase;
            return;
        }
        try {
            working = EntryPaths.apply(newBase, later);
        } catch (EntryFormatException e) {
            working = newBase;
        }
    }

    public void replaceBaseIfClean(StructureEntry newBase) {
        if (!dirty() && inFlight == null) {
            base = newBase;
            working = newBase;
        }
    }

    // 只用于自己发起的改动；别人推来的变更不走这里，会把冲突悄悄吞掉
    public void rebaseLocal(StructureEntry newBase) {
        Map<String, JsonElement> mine = changes();
        base = newBase;
        if (mine.isEmpty()) {
            working = newBase;
            return;
        }
        try {
            working = EntryPaths.apply(newBase, mine);
        } catch (EntryFormatException e) {
            working = newBase;
        }
    }

    public int baseRevision() {
        return base.revision();
    }

    public void reset(StructureEntry newBase) {
        base = newBase;
        working = newBase;
        inFlight = null;
    }

    public void renamed(String newId) {
        base = base.withId(newId);
        working = working.withId(newId);
        if (inFlight != null) {
            inFlight = inFlight.withId(newId);
        }
    }

    public static String toJson(Map<String, JsonElement> changes) {
        JsonObject o = new JsonObject();
        for (Map.Entry<String, JsonElement> e : changes.entrySet()) {
            o.add(e.getKey(), e.getValue());
        }
        return o.toString();
    }

    public static int utf8Bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }

    public static Map<String, JsonElement> editableDiff(StructureEntry from, StructureEntry to) {
        Map<String, JsonElement> all = EntryPaths.diff(from, to);
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : all.entrySet()) {
            if (EntryPaths.editable(e.getKey())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }
}
