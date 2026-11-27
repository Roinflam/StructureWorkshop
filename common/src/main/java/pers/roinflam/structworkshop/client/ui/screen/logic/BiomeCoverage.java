package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 群系选择器底部「大约覆盖 N 个群系」：∪包含 − ∪排除，包含为空时等于全部群系。
 * 引用是群系 ID 或 #标签，标签按 tagMembers 展开，认不出的标签算空（单个群系 ID 原样计入，哪怕本世界没有）。
 */
public final class BiomeCoverage {
    private BiomeCoverage() {
    }

    public static Set<String> expand(Collection<String> refs, Map<String, Set<String>> tagMembers) {
        Set<String> out = new HashSet<>();
        for (String r : refs) {
            if (r.startsWith("#")) {
                Set<String> m = tagMembers.get(r.substring(1));
                if (m != null) {
                    out.addAll(m);
                }
            } else {
                out.add(r);
            }
        }
        return out;
    }

    public static int count(Collection<String> include, Collection<String> exclude, Set<String> allBiomes,
                            Map<String, Set<String>> tagMembers) {
        Set<String> in = include.isEmpty() ? new HashSet<>(allBiomes) : expand(include, tagMembers);
        in.removeAll(expand(exclude, tagMembers));
        return in.size();
    }
}
