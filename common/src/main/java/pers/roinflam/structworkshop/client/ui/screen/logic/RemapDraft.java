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

/**
 * 缺失方块处理界面背后的数据（设计 15.4「整批导入、命令导入的默认规则」、规格 7.3）：每种缺失方块选保留 / 换成 / 清空，
 * 初始值取探测回来的记住的规则。生成的规则表带上列出的每一种（保留的写 null，服务端靠它忘掉旧规则）。
 * 只是数据，不碰客户端类，GameTest 直接测。
 */
public final class RemapDraft {
    public record Row(String name, int blocks, int sources, RemapRule remembered, RemapRule choice) {
        public boolean changed() {
            return !choice.equals(remembered);
        }
    }

    /** 底下的统计：N 种替换、M 种清空、K 种保留；blocks 是列出的各种格数之和，more 是没列出的种数。 */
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

    /** 没有任何缺失方块（列出的和没列出的都没有）：导入框直接导、不带规则。 */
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

    /** 回到探测时记住的规则。 */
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

    /** 列出的每一种和它现在的选择，按列表顺序。 */
    public Map<String, RemapRule> rules() {
        Map<String, RemapRule> out = new LinkedHashMap<>();
        for (int i = 0; i < kinds.size(); i++) {
            out.put(kinds.get(i).name(), choice[i]);
        }
        return out;
    }

    /** 发给服务端的规则表；保留的写成 null。 */
    public String rulesJson() {
        return RemapRule.toJson(rules());
    }

    /** 服务端回 INVALID_RULE 时标出是哪一行（界面画红）；改了那一行自动清掉。 */
    public void markInvalid(@Nullable String name) {
        invalid = name == null || name.isEmpty() ? null : name;
    }

    public @Nullable String invalid() {
        return invalid;
    }
}
