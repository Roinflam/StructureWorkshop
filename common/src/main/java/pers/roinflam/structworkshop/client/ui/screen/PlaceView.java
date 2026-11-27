package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 专业页「位置」「放置」用的编辑入口（设计 3.3a）：把正在看的第 k 种放法套成主放法给标签页看，
 * 标签页照旧按 position.* / terrain.* / blocks.air 这些路径读写；写回时第 k 种放法的字段进 morePlaces[k−1]，
 * 主放法原样留着，别的共用字段照常改。k = 0 时就是 DetailPanel 本身。
 */
final class PlaceView implements EditHost {
    private final DetailPanel panel;
    @Nullable
    private StructureEntry viewFor;
    private int viewK = -1;
    @Nullable
    private StructureEntry view;
    @Nullable
    private StructureEntry treeFor;
    private JsonObject tree = new JsonObject();
    @Nullable
    private StructureEntry defaultFor;
    private JsonObject defaultTree = new JsonObject();

    PlaceView(DetailPanel panel) {
        this.panel = panel;
    }

    int k() {
        return panel.placeView();
    }

    /** 第 k 种放法套成主放法（morePlaces 不动，切换条要用）。 */
    static StructureEntry viewOf(StructureEntry real, int k) {
        if (k <= 0 || k > real.morePlaces().size()) {
            return real;
        }
        return real.withPrimaryPlace(real.morePlaces().get(k - 1));
    }

    /** 在视图上改完的结果写回真条目：第 k 种放法进 morePlaces[k−1]，主放法还用 real 的，其余字段取 edited 的。 */
    static StructureEntry writeBack(StructureEntry real, int k, StructureEntry edited) {
        if (k <= 0 || k > real.morePlaces().size()) {
            return edited;
        }
        List<StructureEntry.PlaceOption> more = new ArrayList<>(real.morePlaces());
        more.set(k - 1, edited.primaryPlace());
        return edited.withPrimaryPlace(real.primaryPlace()).withMorePlaces(more);
    }

    @Override
    @Nullable
    public StructureEntry working() {
        StructureEntry w = panel.working();
        if (w == null) {
            return null;
        }
        int k = k();
        if (k == 0) {
            return w;
        }
        if (w != viewFor || k != viewK) {
            view = viewOf(w, k);
            viewFor = w;
            viewK = k;
        }
        return view;
    }

    @Override
    public JsonObject tree() {
        StructureEntry w = working();
        if (w == null) {
            return new JsonObject();
        }
        if (w != treeFor) {
            tree = EntryCodecs.toTree(w);
            treeFor = w;
        }
        return tree;
    }

    @Override
    public JsonObject defaultTree() {
        if (k() == 0) {
            return panel.defaultTree();
        }
        StructureEntry w = working();
        if (w == null) {
            return new JsonObject();
        }
        if (w != defaultFor) {
            defaultTree = DetailPanel.defaultTreeOf(w);
            defaultFor = w;
        }
        return defaultTree;
    }

    @Override
    @Nullable
    public EntrySummary summary() {
        return panel.summary();
    }

    @Override
    public boolean canEdit() {
        return panel.canEdit();
    }

    @Override
    public boolean pro() {
        return panel.pro();
    }

    @Override
    public void edit(UnaryOperator<StructureEntry> fn) {
        int k = k();
        if (k == 0) {
            panel.edit(fn);
            return;
        }
        panel.edit(real -> writeBack(real, k, fn.apply(viewOf(real, k))));
    }

    @Override
    public void set(String path, JsonElement value) {
        int k = k();
        if (k == 0 || !EntryValidator.perPlacePath(path)) {
            // 共用字段在哪一种放法下改都一样
            panel.set(path, value);
            return;
        }
        panel.setInPlace(k, path, value);
    }

    @Override
    public List<FieldError> errorsFor(String path) {
        int k = k();
        if (k == 0 || !EntryValidator.perPlacePath(path)) {
            return panel.errorsFor(path);
        }
        return panel.errorsFor(EntryValidator.placePath(k, path));
    }

    @Override
    public StructureLibraryScreen screen() {
        return panel.screen();
    }

    @Override
    public void switchToPro(int proTab) {
        panel.switchToPro(proTab);
    }

    @Override
    public void highlightGround(boolean on) {
        panel.highlightGround(on);
    }

    // ================================================================ 切换条

    /** 一种放法的短名：简易页认得出来的用简易页的叫法，否则用高度模式名。 */
    static Component placeName(StructureEntry real, int k) {
        StructureEntry one = real.onlyPlace(k);
        Optional<SimplePlace> sp = SimpleMappings.placeOf(one);
        return sp.isPresent() ? Names.place(sp.get()) : Names.enumName(one.position().heightMode());
    }

    /**
     * 「放法」一行：每种一个 chip（点一下切过去编辑，× 删掉），末尾「添加」按简易页还没用到的第一档默认加一种。
     * 两个标签页各放一条，切换是同一个状态。
     */
    static FieldRow switcher(ParamRows rows, PlaceView host) {
        // 放法条不带「恢复默认」：点一下会把其它放法全删光，删放法只走 chip 上的 ×
        return rows.row("morePlaces", chips(rows, host)).showResetSlot(false);
    }

    /** 进度主题：页顶单独一节「放法」，标题条右边写「N 种」，下面一排词条，末尾 18 宽的「+」。 */
    static void section(pers.roinflam.structworkshop.client.ui.kit.SwPanel panel, ParamRows rows, PlaceView host) {
        pers.roinflam.structworkshop.client.ui.kit.SectionHeader head = panel.add(DetailTab.section(
                Names.param("morePlaces")));
        panel.add(chips(rows, host).bars(true).addPlusOnly(true));
        rows.onSync(() -> {
            StructureEntry real = host.panel.working();
            head.trailing(real == null ? null : Names.t("pro.places.count", real.placeCount()));
        });
    }

    private static SwChipGroup<Integer> chips(ParamRows rows, PlaceView host) {
        SwChipGroup<Integer> chips = new SwChipGroup<Integer>(k -> host.panel.setPlaceView(k), null, k -> {
            int cur = host.k();
            host.panel.edit(real -> {
                List<StructureEntry.PlaceOption> all = new ArrayList<>(real.places());
                if (all.size() <= 1 || k >= all.size()) {
                    return real;
                }
                all.remove((int) k);
                return real.withPlaces(all);
            });
            // 删掉的在正看的这种前面，下标跟着往前挪一格，还看同一种
            host.panel.setPlaceView(cur > k ? cur - 1 : cur);
        });
        Runnable add = () -> {
            StructureEntry real = host.panel.working();
            if (real == null || real.placeCount() >= StructureEntry.MAX_PLACES) {
                return;
            }
            int newK = real.placeCount();
            host.panel.edit(x -> {
                List<SimplePlace> used = new ArrayList<>();
                for (int i = 0; i < x.placeCount(); i++) {
                    SimpleMappings.placeOf(x.onlyPlace(i)).ifPresent(used::add);
                }
                SimplePlace next = SimplePlace.SURFACE;
                for (SimplePlace p : SimplePlace.values()) {
                    if (!used.contains(p)) {
                        next = p;
                        break;
                    }
                }
                List<StructureEntry.PlaceOption> all = new ArrayList<>(x.places());
                all.add(SimpleMappings.withPlace(viewOf(x, host.k()).withMorePlaces(List.of()), next).primaryPlace());
                return x.withPlaces(all);
            });
            host.panel.setPlaceView(newK);
        };
        rows.onSync(() -> {
            StructureEntry real = host.panel.working();
            if (real == null) {
                return;
            }
            boolean can = host.canEdit();
            int cur = host.k();
            int n = real.placeCount();
            List<SwChipGroup.Chip<Integer>> list = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Component label = Component.literal((i + 1) + " ").append(placeName(real, i));
                list.add(new SwChipGroup.Chip<>(i, label, i == cur ? SwChipGroup.ChipState.SELECTED
                        : SwChipGroup.ChipState.NORMAL, -1, can && n > 1, false));
            }
            chips.setChips(list);
            boolean canAdd = can && n < StructureEntry.MAX_PLACES;
            // 图册的放法条末尾是一个「+」（原型），别的主题写「添加」
            Component addLabel = pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                    instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin ? Component.literal("+")
                    : Names.t("pro.add");
            chips.addButton(canAdd ? addLabel : null, canAdd ? add : null);
        });
        return chips.bars(ParamRows.adv());
    }
}
