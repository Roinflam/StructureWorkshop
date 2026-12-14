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

// 标签页照旧按 position.* / terrain.* 这些路径读写；写回时第 k 种放法的字段进 morePlaces[k−1]，主放法原样留着
// k = 0 时就是 DetailPanel 本身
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

    static StructureEntry viewOf(StructureEntry real, int k) {
        if (k <= 0 || k > real.morePlaces().size()) {
            return real;
        }
        return real.withPrimaryPlace(real.morePlaces().get(k - 1));
    }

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

    static Component placeName(StructureEntry real, int k) {
        StructureEntry one = real.onlyPlace(k);
        Optional<SimplePlace> sp = SimpleMappings.placeOf(one);
        return sp.isPresent() ? Names.place(sp.get()) : Names.enumName(one.position().heightMode());
    }

    // 两个标签页各放一条，切换是同一个状态
    static FieldRow switcher(ParamRows rows, PlaceView host) {
        // 放法条不带「恢复默认」：点一下会把其它放法全删光，删放法只走 chip 上的 ×
        return rows.row("morePlaces", chips(rows, host)).showResetSlot(false);
    }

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
            Component addLabel = pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                    instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin ? Component.literal("+")
                    : Names.t("pro.add");
            chips.addButton(canAdd ? addLabel : null, canAdd ? add : null);
        });
        return chips.bars(ParamRows.adv());
    }
}
