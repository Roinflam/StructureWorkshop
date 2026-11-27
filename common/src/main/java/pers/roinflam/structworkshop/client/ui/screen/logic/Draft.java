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

/**
 * 一个结构的本地草稿：服务端给的基线 + 界面里改出来的工作副本。
 * 提交的补丁就是两者之间不同的可编辑叶子路径（设计 6.8 的 changes）。不碰客户端类，GameTest 里能直接测。
 */
public final class Draft {
    private StructureEntry base;
    private StructureEntry working;
    /** 正在提交的那一份工作副本：回包到之前用户又改了的部分，回包后要接着留在草稿里。 */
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

    /** 改动的可编辑路径 → 新值（按 EntryPaths 的顺序）。 */
    public Map<String, JsonElement> changes() {
        return editableDiff(base, working);
    }

    /**
     * 底栏「N 处修改未应用」的 N：一个字段算一处，只有容器单设表按改了几个容器算（新增、删除、改动各算一个），
     * 不然同时改三个箱子也只显示 1 处。
     */
    public int count() {
        int n = 0;
        for (String path : changes().keySet()) {
            n += path.equals(OVERRIDES) ? overridesChanged(base.loot(), working.loot()) : 1;
        }
        return n;
    }

    private static final String OVERRIDES = "loot.overrides";

    /** 两份单设表之间按坐标比，不同的容器个数；只是顺序变了时算 1 处（表确实变了）。 */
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

    /** 按路径改一个值；值的类型不对会抛异常，草稿不变。 */
    public void set(String path, JsonElement value) throws EntryFormatException {
        working = EntryPaths.apply(working, Map.of(path, value));
    }

    public void discard() {
        working = base;
        inFlight = null;
    }

    /** 开始提交：记下这一刻的工作副本，返回补丁。 */
    public Map<String, JsonElement> beginSubmit() {
        inFlight = working;
        return changes();
    }

    /** 提交失败（被拒、出错）：草稿原样保留。 */
    public void submitFailed() {
        inFlight = null;
    }

    /**
     * 服务端接受了（OK / MERGED）：基线换成服务端回来的整份参数；
     * 提交之后用户又改的那部分（工作副本相对提交时那份的差异）接着叠在新基线上。
     */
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

    /** 别人改了、我这边还没动过：直接换基线。 */
    public void replaceBaseIfClean(StructureEntry newBase) {
        if (!dirty() && inFlight == null) {
            base = newBase;
            working = newBase;
        }
    }

    /**
     * 自己的即时操作（启停、换一批位置、改分类）成功后：基线换成服务端的新版本，本地还没应用的改动照样叠上去。
     * 只用于自己发起的改动；别人推来的变更不走这里（那样会把冲突悄悄吞掉，见 6.8）。
     */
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

    /** 提交时带的 baseRevision：草稿基线的版本号。 */
    public int baseRevision() {
        return base.revision();
    }

    /** 冲突时「载入最新（丢掉我的修改）」。 */
    public void reset(StructureEntry newBase) {
        base = newBase;
        working = newBase;
        inFlight = null;
    }

    /** 改了 ID（RENAME_ID）：基线和工作副本一起换。 */
    public void renamed(String newId) {
        base = base.withId(newId);
        working = working.withId(newId);
        if (inFlight != null) {
            inFlight = inFlight.withId(newId);
        }
    }

    /** 补丁的 JSON 文本，键是字段路径。 */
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

    /** 两个条目之间不同、而且允许用户改的叶子路径。 */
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
