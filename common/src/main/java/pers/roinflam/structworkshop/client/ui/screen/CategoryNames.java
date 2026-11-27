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

/**
 * 分类在界面上的写法：显示名、下拉选项、新名字的提示、操作结果的提示。
 *
 * <p>未分类、自带分类跟客户端语言走（语言键在 library 语言文件里，命令也用），自建分类显示键本身，
 * 本版本不认识的 {@code @} 键归进未分类（{@link CategoryKeys#shown}）。
 */
public final class CategoryNames {
    /** 下拉框里「新建分类…」那一项的值，不是合法的分类键。 */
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

    /** 显示名的纯文字（搜索、和输入的名字比对用）。 */
    public static String text(String key) {
        return display(key).getString();
    }

    /**
     * 保存框、概览页的分类下拉（规格 3.3）：自带分类、自建分类（表的顺序，后面是表外在用的）、未分类、
     * 「新建分类…」。current 不在里面时补在未分类前面，免得下拉显示空白。
     */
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

    /** 新建、改名输入框的校验（{@link CategoryModel#checkName}），没问题时为 null。 */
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

    /** 操作结果要不要提示：OK / EXISTS 不提示，其余返回提示文字。 */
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

    /**
     * 「新建分类…」：本地查过名字再发 {@code CREATE}；回 {@code OK} / {@code EXISTS} 时把结果键交给 pick，
     * 其余弹提示。
     */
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
