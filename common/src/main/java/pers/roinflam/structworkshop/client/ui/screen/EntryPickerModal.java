package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.LookupEntry;

/**
 * 从结构库里挑一个条目（整座替换、加进模板池）。来源对得上的条目排最前；整座替换时最长水平边超过上限的
 * 不列出来，弹窗顶上那行小字写了上限。
 */
final class EntryPickerModal extends LookupPickerModal {
    /** 和服务端整座替换的校验一致：替换者最长水平边不能超过 248 格。 */
    static final int MAX_WIDTH = 248;

    private final String prefer;
    private final boolean limitWidth;
    private final Consumer<String> onEntry;

    private EntryPickerModal(Component title, String prefer, boolean limitWidth, Consumer<String> onEntry) {
        super(title, null, null, Component.empty(), rl -> {
        });
        this.prefer = prefer;
        this.limitWidth = limitWidth;
        this.onEntry = onEntry;
        if (limitWidth) {
            purpose(Names.t("native.content.pick_limit", MAX_WIDTH));
        }
    }

    /** 整座替换：带宽度上限，从这个结构拿来的排最前。 */
    static void open(StructureLibraryScreen screen, ResourceLocation structure, Consumer<String> onEntry) {
        LookupPickerModal.open(screen, new EntryPickerModal(Names.t("native.content.pick_title"),
                "structure:" + structure, true, onEntry));
    }

    /** 加进模板池：不限宽度，照 like 那块新加的排最前。 */
    static void openForPool(StructureLibraryScreen screen, ResourceLocation like, Consumer<String> onEntry) {
        LookupPickerModal.open(screen, new EntryPickerModal(Names.t("native.content.pool_add_title"),
                "template:" + like, false, onEntry));
    }

    static boolean fits(EntrySummary e) {
        return Math.max(e.size().getX(), e.size().getZ()) <= MAX_WIDTH;
    }

    @Override
    protected void buildBody(SwPanel body) {
        super.buildBody(body);
        // 只有经典菜单的弹窗画上下文行，别的主题把上限写在列表下面
        if (limitWidth && !Ui.skin().plainControls()) {
            body.add(new SwLabel(Names.t("native.content.pick_limit", MAX_WIDTH)).role(TextRole.CAPTION)
                    .color(Tone.HINT));
        }
    }

    @Override
    protected float belowList(float width) {
        if (!limitWidth || Ui.skin().plainControls()) {
            return 0f;
        }
        Component t = Names.t("native.content.pick_limit", MAX_WIDTH);
        return UiText.wrap(t, width, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION) + UiTheme.S4;
    }

    @Override
    protected void load(Consumer<List<LookupEntry>> done) {
        List<EntrySummary> all = new ArrayList<>();
        for (EntrySummary e : LibraryClientState.get().summaries()) {
            if (!limitWidth || fits(e)) {
                all.add(e);
            }
        }
        all.sort(Comparator.<EntrySummary>comparingInt(e -> prefer.equals(e.origin()) ? 0 : 1)
                .thenComparing(e -> (e.name().isEmpty() ? e.id() : e.name()).toLowerCase(Locale.ROOT)));
        List<LookupEntry> out = new ArrayList<>();
        for (EntrySummary e : all) {
            out.add(new LookupEntry(e.id(), 0, e.name().equals(e.id()) ? "" : e.name()));
        }
        done.accept(out);
    }

    @Override
    protected boolean allowCustom() {
        return false;
    }

    @Override
    protected boolean picked(String id) {
        close();
        onEntry.accept(id);
        return true;
    }
}
