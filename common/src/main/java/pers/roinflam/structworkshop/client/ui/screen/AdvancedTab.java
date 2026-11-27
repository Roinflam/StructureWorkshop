package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonPrimitive;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwTextArea;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Card;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ToastKind;

/**
 * 专业页「高级」（设计 10.2）：描述、标签、作者；文件路径（可复制）和「重新读取文件」；
 * 红框危险区：「恢复默认参数」「删除结构」。原始 JSON 编辑框不在这一版里。
 */
final class AdvancedTab extends DetailTab {
    AdvancedTab(EditHost host) {
        super(host);
    }

    @Override
    boolean owns(String path) {
        return path.startsWith("meta.description") || path.startsWith("meta.tags") || path.startsWith("meta.author");
    }

    private String id() {
        StructureEntry e = host.working();
        return e == null ? "" : e.id();
    }

    @Override
    void build(SwPanel panel, StructureEntry e) {
        addGroups(panel, e, List.of(
                group("meta", this::metaRows),
                group("file", body -> fileRows(body, e)),
                group("danger", this::dangerRows).dangerous()));
    }

    /** 高级页的组都不能折叠，键是「advanced.组」，标题是 pro.section.组；「危险」组固定排最后。 */
    private static SettingGroup group(String key, java.util.function.Consumer<SwPanel> rows) {
        return SettingGroup.of("advanced." + key, Names.t("pro.section." + key), rows);
    }

    private void metaRows(SwPanel panel) {
        SwTextArea desc = new SwTextArea(Names.t("pro.description_hint"), 256,
                v -> host.set("meta.description", new JsonPrimitive(v)));
        desc.minLines(2).maxLines(5);
        rows.onSync(() -> {
            if (!desc.isFocused()) {
                String v = rows.stringValue("meta.description");
                if (!v.equals(desc.value())) {
                    desc.setValue(v);
                }
            }
        });
        panel.add(rows.row("meta.description", desc));
        panel.add(rows.stringChips("meta.tags", () -> TextPromptModal.open(host.screen(), Names.param("meta.tags"),
                Names.t("pro.tag"), "", null, List.of(), v -> {
                    String t = v.trim();
                    if (t.isEmpty()) {
                        return Names.t("pro.need_value");
                    }
                    return t.length() > 16 ? Names.t("pro.too_long", 16) : null;
                }, v -> {
                    List<String> cur = rows.stringList("meta.tags");
                    String t = v.trim();
                    if (!cur.contains(t) && cur.size() < 8) {
                        cur.add(t);
                        rows.setStrings("meta.tags", cur);
                    }
                }), Component::literal));
        panel.add(rows.text("meta.author", 32));
    }

    private static boolean book() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    private void fileRows(SwPanel panel, StructureEntry e) {
        String jsonPath = "config/structworkshop/structures/" + e.id() + ".json";
        String swtPath = "config/structworkshop/structures/" + e.id() + ".swt";
        if (book()) {
            // 图册：两条路径褪色墨折行，下面一排可点文字
            panel.add(BookPaper.pathPara(jsonPath, pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY));
            panel.add(BookPaper.pathPara(swtPath, pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY));
            panel.add(BookPaper.links(List.of(
                    new BookPaper.Link(Names.t("pro.copy_path"), BookSkin.BLUE, () -> true, () -> {
                        Minecraft.getInstance().keyboardHandler.setClipboard(jsonPath);
                        host.screen().toasts().show(ToastKind.OK, Names.t("toast.copied", jsonPath));
                    }),
                    new BookPaper.Link(Names.t("detail.menu.reload_file"), BookSkin.BLUE, host::canEdit,
                            () -> host.screen().entryAction(EntryAction.RELOAD_FILE, List.of(id()), "", null)),
                    new BookPaper.Link(Names.t("detail.menu.open_folder"), BookSkin.BLUE,
                            () -> Minecraft.getInstance().hasSingleplayerServer(),
                            () -> host.screen().openConfigFolder("structures")))));
            return;
        }
        if (ParamRows.adv()) {
            // 进度主题照原型：两条路径灰字逐字折行，下面一排按字宽的 20 高按钮（隔 4，放不下折行）
            panel.add(advPara(jsonPath, pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY, true));
            panel.add(advPara(swtPath, pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY, true));
            HRow row = panel.add(new HRow().gap(4f).wrap(true));
            advButton(row, new SwButton(Names.t("pro.copy_path"), SwButton.Style.SECONDARY, () -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(jsonPath);
                host.screen().toasts().show(ToastKind.OK, Names.t("toast.copied", jsonPath));
            }));
            SwButton reload = advButton(row, new SwButton(Names.t("detail.menu.reload_file"),
                    SwButton.Style.SECONDARY, () -> host.screen().entryAction(EntryAction.RELOAD_FILE, List.of(id()),
                    "", null)));
            SwButton folder = advButton(row, new SwButton(Names.t("detail.menu.open_folder"), SwButton.Style.SECONDARY,
                    () -> host.screen().openConfigFolder("structures")));
            rows.onSync(() -> {
                reload.enabled(host.canEdit());
                boolean local = Minecraft.getInstance().hasSingleplayerServer();
                folder.enabled(local);
                folder.tooltip(local ? null : DetailPanel.tip(Names.t("detail.dedicated_files")));
            });
            return;
        }
        panel.add(Paint.fixed(UiText.lineHeight(TextRole.CAPTION) * 2 + 2f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(Component.literal(jsonPath), x, y, w, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                b.textEllipsized(Component.literal(swtPath), x, y + UiText.lineHeight(TextRole.CAPTION) + 2f, w,
                        TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
            }
        }));
        // 进度主题 960 下详情栏只有两百来宽，三颗按钮一行放不下
        HRow fileButtons = panel.add(new HRow().gap(UiTheme.S2).wrap(true));
        fileButtons.add(new SwButton(Names.t("pro.copy_path"), SwButton.Style.SECONDARY, () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(jsonPath);
            host.screen().toasts().show(ToastKind.OK, Names.t("toast.copied", jsonPath));
        }).icon(UiIcon.COPY).size(SwButton.Size.SM));
        SwButton reload = fileButtons.add(new SwButton(Names.t("detail.menu.reload_file"), SwButton.Style.SECONDARY,
                () -> host.screen().entryAction(EntryAction.RELOAD_FILE, List.of(id()), "", null))
                .icon(UiIcon.REFRESH).size(SwButton.Size.SM));
        SwButton folder = fileButtons.add(new SwButton(Names.t("detail.menu.open_folder"), SwButton.Style.GHOST,
                () -> host.screen().openConfigFolder("structures")).icon(UiIcon.FOLDER).size(SwButton.Size.SM));
        rows.onSync(() -> {
            reload.enabled(host.canEdit());
            boolean local = Minecraft.getInstance().hasSingleplayerServer();
            folder.enabled(local);
            folder.tooltip(local ? null : DetailPanel.tip(Names.t("detail.dedicated_files")));
        });
    }

    private void dangerRows(SwPanel panel) {
        if (book()) {
            SwPanel body = new SwPanel().gap(0f).padding(0f);
            body.add(BookPaper.para(() -> Names.t("pro.danger_note"), pers.roinflam.structworkshop.client.ui.theme
                    .Tone.DANGER, 0f));
            body.add(BookPaper.links(List.of(
                    new BookPaper.Link(Names.t("pro.reset_all"), BookSkin.AMBER, host::canEdit, this::confirmReset),
                    new BookPaper.Link(Names.t("detail.menu.delete"), BookSkin.RED, host::canEdit,
                            () -> host.screen().confirmDelete(List.of(id()))))));
            panel.add(BookPaper.dangerZone(body));
            return;
        }
        if (ParamRows.adv()) {
            panel.add(advPara(Names.t("pro.danger_note").getString(),
                    pers.roinflam.structworkshop.client.ui.theme.Tone.DANGER, false));
            HRow row = panel.add(new HRow().gap(4f).wrap(true));
            SwButton reset = advButton(row, new SwButton(Names.t("pro.reset_all"), SwButton.Style.DANGER_GHOST,
                    this::confirmReset));
            SwButton delete = advButton(row, new SwButton(Names.t("detail.menu.delete"), SwButton.Style.DANGER,
                    () -> host.screen().confirmDelete(List.of(id()))));
            rows.onSync(() -> {
                reset.enabled(host.canEdit());
                delete.enabled(host.canEdit());
            });
            return;
        }
        Card danger = panel.add(new Card().danger(true));
        danger.content().add(Paint.fixed(UiText.lineHeight(TextRole.CAPTION) * 2, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.lines(UiText.wrap(Names.t("pro.danger_note"), w, TextRole.CAPTION), x, y, TextRole.CAPTION,
                        UiTheme.DANGER_TEXT);
            }
        }));
        HRow dangerButtons = danger.content().add(new HRow().gap(UiTheme.S2));
        SwButton reset = dangerButtons.add(new SwButton(Names.t("pro.reset_all"), SwButton.Style.DANGER_GHOST,
                this::confirmReset).icon(UiIcon.RESET_VIEW).size(SwButton.Size.SM));
        SwButton delete = dangerButtons.add(new SwButton(Names.t("detail.menu.delete"), SwButton.Style.DANGER,
                () -> host.screen().confirmDelete(List.of(id()))).icon(UiIcon.TRASH).size(SwButton.Size.SM));
        rows.onSync(() -> {
            reset.enabled(host.canEdit());
            delete.enabled(host.canEdit());
        });
    }

    /** 进度主题的一段字：行距 10、字在行里下移 1；路径没有空格可断，逐字折行，别的按词折。 */
    private static Paint advPara(String text, pers.roinflam.structworkshop.client.ui.theme.Tone tone, boolean path) {
        java.util.function.Function<Float, List<net.minecraft.util.FormattedCharSequence>> lines = w -> path
                ? charWrap(text, Math.max(1f, w)).stream().map(l -> Component.literal(l).getVisualOrderText()).toList()
                : UiText.wrap(Component.literal(text), Math.max(1f, w), TextRole.BODY);
        return new Paint(w -> lines.apply(w).size() * 10f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float ly = (float) Math.floor(y) + 1f;
                for (var l : lines.apply(w)) {
                    b.text(l, (float) Math.floor(x), ly, TextRole.BODY,
                            pers.roinflam.structworkshop.client.ui.theme.Ui.text(tone));
                    ly += 10f;
                }
            }
        });
    }

    static List<String> charWrap(String text, float width) {
        List<String> out = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String c = new String(Character.toChars(cp));
            if (cur.length() > 0 && UiText.width(cur + c, TextRole.BODY) > width) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            cur.append(c);
            i += Character.charCount(cp);
        }
        if (cur.length() > 0 || out.isEmpty()) {
            out.add(cur.toString());
        }
        return out;
    }

    private static SwButton advButton(HRow row, SwButton b) {
        return row.add(b, (float) Math.ceil(UiText.width(b.getMessage(), TextRole.BODY)) + 14f);
    }

    private void confirmReset() {
        ConfirmModal.openSoft(host.screen(), Names.t("pro.reset_all"), Names.t("pro.reset_all_body"),
                Names.t("pro.reset_all_confirm"), checked -> resetAll());
    }

    /** 生成参数全部换回默认（按当前「放在」推的那套），名称、分类、备注、模板、开关和位置种子不动；结果进草稿，要点应用。 */
    private void resetAll() {
        try {
            StructureEntry d = EntryCodecs.fromTree(host.defaultTree().deepCopy());
            host.edit(e -> d.withId(e.id()).withRevision(e.revision()).withEnabled(e.enabled()).withMeta(e.meta())
                    .withTemplate(e.template()));
        } catch (EntryFormatException ex) {
            host.screen().toasts().show(ToastKind.ERROR, Component.literal(String.valueOf(ex.getMessage())));
        }
    }
}
