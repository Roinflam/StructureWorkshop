package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;

public final class CategoryNames {
    public static final String NEW = "@@new";

    private CategoryNames() {
    }

    public static MutableComponent display(String key) {
        if (CategoryModel.ALL.equals(key)) {
            return Names.t("library.filter.all");
        }
        String k = CategoryKeys.shown(key);
        if (k.isEmpty()) {
            return Names.t("library.uncategorized");
        }
        if (CategoryKeys.knownPreset(k)) {
            return Names.t(CategoryKeys.presetLangKey(k));
        }
        return Component.literal(k);
    }

    public static String text(String key) {
        return display(key).getString();
    }

    // current 不在列表里时补在未分类前面，免得下拉显示空白。
    public static List<SwDropdown.Option<String>> options(String current) {
        LibraryClientState st = LibraryClientState.get();
        List<SwDropdown.Option<String>> out = new ArrayList<>();
        boolean has = false;
        for (String k : st.categoryOrder()) {
            if (k.isEmpty()) {
                continue;
            }
            out.add(SwDropdown.Option.of(k, display(k)));
            has |= k.equals(current);
        }
        if (!has && !current.isEmpty() && !CategoryKeys.shown(current).isEmpty()) {
            out.add(SwDropdown.Option.of(current, display(current)));
        }
        out.add(SwDropdown.Option.of("", display("")));
        out.add(SwDropdown.Option.of(NEW, Names.t("overview.new_category")));
        return out;
    }

    public static @Nullable Component check(String raw, @Nullable String except) {
        LibraryClientState st = LibraryClientState.get();
        return problem(CategoryModel.checkName(raw, st.categoryCustom(), st.summaries(), CategoryNames::text, except));
    }

    public static @Nullable Component problem(CategoryModel.NameCheck c) {
        if (c.problem() == null) {
            return null;
        }
        return switch (c.problem()) {
            case EMPTY -> Names.t("pro.need_value");
            case TOO_LONG -> Component.translatable("structworkshop.valid.too_long", Names.param("meta.category"),
                    CategoryKeys.MAX_LEN);
            case INVALID -> Names.t("category.name_invalid");
            case EXISTS_CUSTOM -> Names.t("category.exists", c.key());
            case EXISTS_PRESET -> Names.t("category.exists_preset", display(c.key()));
            case FULL -> Names.t("category.full", CategoryKeys.MAX_CUSTOM);
        };
    }

    public static @Nullable Component result(S2CCategoryResult r) {
        return switch (r.status()) {
            case OK, EXISTS -> null;
            case PARTIAL -> Names.t("category.partial", r.failed());
            case INVALID -> Names.t("category.name_invalid");
            case FULL -> Names.t("category.full", CategoryKeys.MAX_CUSTOM);
            case NOT_FOUND -> Names.t("category.not_found");
            case DENIED -> Names.t("category.denied");
        };
    }

    public static void create(String name, Consumer<String> pick) {
        LibraryClientState.get().createCategory(name, r -> {
            if (r.status() == CategoryStatus.OK || r.status() == CategoryStatus.EXISTS) {
                pick.accept(r.key());
            } else {
                Component msg = result(r);
                if (msg != null) {
                    SwClientServices.toasts().show(ToastKind.WARN, msg, false);
                }
            }
        });
    }
}
