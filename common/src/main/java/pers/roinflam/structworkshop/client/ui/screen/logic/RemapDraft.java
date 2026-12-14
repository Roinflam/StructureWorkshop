package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;

// 生成的规则表带上列出的每一种，保留的写 null，服务端靠它忘掉旧规则
public final class RemapDraft {
    public record Row(String name, int blocks, int sources, RemapRule remembered, RemapRule choice) {
        public boolean changed() {
            return !choice.equals(remembered);
        }
    }

    public record Stats(int replaced, int voided, int kept, long blocks, int more) {
    }

    private final List<MissingKind> kinds;
    private final RemapRule[] choice;
    private final int moreKinds;
    @Nullable
    private String invalid;

    public RemapDraft(List<MissingKind> kinds, int moreKinds) {
        this.kinds = List.copyOf(kinds);
        this.moreKinds = Math.max(0, moreKinds);
        this.choice = new RemapRule[this.kinds.size()];
        reset();
    }

    public static RemapDraft of(S2CRemapProbe probe) {
        return new RemapDraft(probe.kinds(), probe.moreKinds());
    }

    public int size() {
        return kinds.size();
    }

    public boolean empty() {
        return kinds.isEmpty() && moreKinds == 0;
    }

    public int moreKinds() {
        return moreKinds;
    }

    public Row row(int i) {
        MissingKind k = kinds.get(i);
        return new Row(k.name(), k.blocks(), k.sources(), k.remembered(), choice[i]);
    }

    public List<Row> rows() {
        List<Row> out = new ArrayList<>(kinds.size());
        for (int i = 0; i < kinds.size(); i++) {
            out.add(row(i));
        }
        return out;
    }

    public int indexOf(String name) {
        for (int i = 0; i < kinds.size(); i++) {
            if (kinds.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    public void set(int i, RemapRule rule) {
        choice[i] = rule;
        if (kinds.get(i).name().equals(invalid)) {
            invalid = null;
        }
    }

    public void keep(int i) {
        set(i, RemapRule.KEEP);
    }

    public void clear(int i) {
        set(i, RemapRule.VOID);
    }

    public void replace(int i, ResourceLocation to) {
        set(i, RemapRule.replace(to));
    }

    public void allKeep() {
        for (int i = 0; i < choice.length; i++) {
            keep(i);
        }
    }

    public void allClear() {
        for (int i = 0; i < choice.length; i++) {
            clear(i);
        }
    }

    public void allReplace(ResourceLocation to) {
        for (int i = 0; i < choice.length; i++) {
            replace(i, to);
        }
    }

    public void reset() {
        for (int i = 0; i < kinds.size(); i++) {
            choice[i] = kinds.get(i).remembered();
        }
        invalid = null;
    }

    public boolean dirty() {
        for (int i = 0; i < kinds.size(); i++) {
            if (!choice[i].equals(kinds.get(i).remembered())) {
                return true;
            }
        }
        return false;
    }

    public Stats stats() {
        int r = 0, v = 0, k = 0;
        long blocks = 0;
        for (int i = 0; i < kinds.size(); i++) {
            blocks += kinds.get(i).blocks();
            RemapAction a = choice[i].action();
            if (a == RemapAction.REPLACE) {
                r++;
            } else if (a == RemapAction.VOID) {
                v++;
            } else {
                k++;
            }
        }
        return new Stats(r, v, k, blocks, moreKinds);
    }

    public Map<String, RemapRule> rules() {
        Map<String, RemapRule> out = new LinkedHashMap<>();
        for (int i = 0; i < kinds.size(); i++) {
            out.put(kinds.get(i).name(), choice[i]);
        }
        return out;
    }

    public String rulesJson() {
        return RemapRule.toJson(rules());
    }

    public void markInvalid(@Nullable String name) {
        invalid = name == null || name.isEmpty() ? null : name;
    }

    public @Nullable String invalid() {
        return invalid;
    }
}
