package pers.roinflam.structworkshop.client.ui.screen.logic;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.overrides.OverridePaths;

/**
 * 一条游戏内记录（集、结构、全局、模板池）的本地草稿。改动是扁平的「路径 → 值」，
 * 值是 JsonNull 表示这一项恢复默认（服务端删掉记录里的这一项）。
 */
public final class NativeDraft {
    private NativeDetail base;
    private final Map<String, JsonElement> edits = new LinkedHashMap<>();
    @Nullable
    private Map<String, JsonElement> inFlight;

    public NativeDraft(NativeDetail base) {
        this.base = base;
    }

    public NativeDetail base() {
        return base;
    }

    public NativeKind kind() {
        return base.kind();
    }

    public long baseRev() {
        return base.rev();
    }

    public boolean submitting() {
        return inFlight != null;
    }

    /** 界面上这一项该显示的值。 */
    public JsonElement value(String path) {
        JsonElement e = edits.get(path);
        if (e == null) {
            return base.current(path);
        }
        return e.isJsonNull() ? base.defaultValue(path) : e;
    }

    public boolean edited(String path) {
        return edits.containsKey(path);
    }

    /** 和基线默认不一样（行上的「↺」显示与否）。 */
    public boolean differsFromDefault(String path) {
        return !Objects.equals(value(path), base.defaultValue(path));
    }

    public void set(String path, JsonElement v) {
        if (v == null || v.isJsonNull()) {
            reset(path);
            return;
        }
        if (Objects.equals(v, base.current(path))) {
            edits.remove(path);
        } else if (base.overridden(path) && Objects.equals(v, base.defaultValue(path))) {
            edits.put(path, JsonNull.INSTANCE);
        } else {
            edits.put(path, v);
        }
    }

    public void reset(String path) {
        if (base.overridden(path)) {
            edits.put(path, JsonNull.INSTANCE);
        } else {
            edits.remove(path);
        }
    }

    public Map<String, JsonElement> changes() {
        return new LinkedHashMap<>(edits);
    }

    public int count() {
        return edits.size();
    }

    public boolean dirty() {
        return !edits.isEmpty();
    }

    public void discard() {
        edits.clear();
        inFlight = null;
    }

    public Map<String, JsonElement> beginSubmit() {
        inFlight = changes();
        return inFlight;
    }

    public void submitFailed() {
        inFlight = null;
    }

    /** 提交成功：换新基线，提交之后又改的那几项接着留。 */
    public void rebase(NativeDetail newBase) {
        Map<String, JsonElement> sent = inFlight == null ? Map.of() : inFlight;
        Map<String, JsonElement> later = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : edits.entrySet()) {
            if (!Objects.equals(sent.get(e.getKey()), e.getValue())) {
                later.put(e.getKey(), e.getValue());
            }
        }
        inFlight = null;
        base = newBase;
        edits.clear();
        later.forEach(this::set);
    }

    /** 别人改了、我这边没动过：直接换基线。 */
    public boolean replaceBaseIfClean(NativeDetail newBase) {
        if (edits.isEmpty() && inFlight == null) {
            base = newBase;
            return true;
        }
        return false;
    }

    /** 冲突时「载入最新」。 */
    public void reset(NativeDetail newBase) {
        base = newBase;
        edits.clear();
        inFlight = null;
    }

    /** 冲突时「用我的覆盖」之前：基线换成服务端最新的，我的改动照样叠上去。 */
    public void rebaseKeep(NativeDetail newBase) {
        Map<String, JsonElement> mine = changes();
        base = newBase;
        edits.clear();
        mine.forEach((p, v) -> {
            if (v.isJsonNull()) {
                reset(p);
            } else {
                set(p, v);
            }
        });
    }

    public String toJson() {
        JsonObject o = new JsonObject();
        edits.forEach(o::add);
        return o.toString();
    }

    /** 改动里重启后才生效的几项。摆放种类相关的（自己另存间距、其它摆放的 spacing / separation）OverridePaths 不标，在这里补。 */
    public int restartCount() {
        int n = 0;
        for (String p : edits.keySet()) {
            if (restartPath(base.kind(), base.kind() == NativeKind.SET ? base.placement() : null, p)) {
                n++;
            }
        }
        return n;
    }

    public static boolean restartPath(NativeKind kind, @Nullable PlacementKind placement, String path) {
        if (OverridePaths.restart(kind, path)) {
            return true;
        }
        if (kind != NativeKind.SET || placement == null) {
            return false;
        }
        boolean gridField = path.equals("spacing") || path.equals("separation");
        return switch (placement) {
            case RANDOM_SPREAD_OWN -> gridField || path.equals("spread");
            case OTHER -> gridField;
            default -> false;
        };
    }

    /** 本地先查一遍：范围、类型，和间隔不能大于等于间距。 */
    public List<FieldError> validate() {
        JsonObject o = new JsonObject();
        edits.forEach(o::add);
        List<FieldError> out = new ArrayList<>(OverridePaths.validate(base.kind(), o));
        if (base.kind() == NativeKind.SET && (edits.containsKey("spacing") || edits.containsKey("separation"))) {
            int spacing = NativeDetail.intOf(value("spacing"), 0);
            int sep = NativeDetail.intOf(value("separation"), 0);
            if (spacing > 0 && sep >= spacing) {
                out.add(FieldError.error("separation", "valid.spacing_gt_separation"));
            }
        }
        return out;
    }

    @Nullable
    public FieldError errorFor(String path) {
        for (FieldError e : validate()) {
            if (e.path().equals(path)) {
                return e;
            }
        }
        return null;
    }
}
