package pers.roinflam.structworkshop.client.ui.screen;

import pers.roinflam.structworkshop.client.ui.theme.Tone;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EntityMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;

/**
 * 专业页「放置」（设计 10.2）：可折叠的四组——地形、方块、朝向、实体。战利品的三个字段只在容器页（设计 15.3）。
 * 模板没有实体时实体整组灰掉。
 */
final class PlacingTab extends DetailTab {
    PlacingTab(EditHost host) {
        super(host);
    }

    @Override
    boolean owns(String path) {
        return path.startsWith("terrain.") || path.startsWith("blocks.") || path.startsWith("transform.")
                || path.startsWith("entities.")
                || (path.startsWith("morePlaces.") && (path.contains(".terrain.") || path.contains(".blocks.")));
    }

    @Override
    String structureKey(StructureEntry e) {
        StructureEntry w = host.working();
        boolean places = ParamRows.adv() && (w != null ? w : e).placeCount() > 1;
        return (e.template().entities() > 0 ? "e" : "-") + (places ? "p" : "");
    }

    /** 放置页的组都能折叠，折叠状态按「placing.组」记。 */
    private static SettingGroup group(String key, Consumer<SwPanel> rows) {
        return SettingGroup.of("placing." + key, Names.t("pro.group." + key), rows).foldable();
    }

    @Override
    void build(SwPanel panel, StructureEntry e) {
        // 「放在」多选时：融入地形、地基、清理上方、空气这几项跟着正在看的那种放法走（设计 3.3a）
        StructureEntry w0 = host.working();
        if (ParamRows.adv() && host instanceof PlaceView pv) {
            // 进度主题：两种以上放法时页顶单独一节「放法」（种数变了 structureKey 跟着变，整页重建）
            if ((w0 != null ? w0 : e).placeCount() > 1) {
                PlaceView.section(panel, rows, pv);
            }
        } else if (host instanceof PlaceView pv) {
            pers.roinflam.structworkshop.client.ui.kit.FieldRow sw = panel.add(PlaceView.switcher(rows, pv));
            rows.onSync(() -> {
                StructureEntry w = host.working();
                sw.visible = w != null && w.placeCount() > 1;
            });
        }
        addGroups(panel, e, List.of(
                group("terrain", this::terrainRows),
                group("blocks", this::blockRows),
                group("transform", this::transformRows),
                group("entities", body -> entityRows(body, e))));
    }

    private void terrainRows(SwPanel terrain) {
        terrain.add(rows.enumDropdown("terrain.adapt", TerrainAdjustment.values(), true));
        terrain.add(rows.enumSegmented("terrain.stage", WorkshopStage.values()));
        FieldRow fit = terrain.add(rows.enumSegmented("terrain.fit", TerrainFit.values()));
        terrain.add(rows.enumDropdown("terrain.foundation.mode", FoundationMode.values(), true));
        FieldRow block = terrain.add(rows.text("terrain.foundation.block", 128, v -> {
            ResourceLocation rl = ResourceLocation.tryParse(v.trim());
            if (rl != null) {
                host.set("terrain.foundation.block", new JsonPrimitive(rl.toString()));
            }
        }));
        FieldRow depth = terrain.add(rows.intNumber("terrain.foundation.maxDepth", 1, 64, Names.t("pro.unit.blocks")));
        terrain.add(rows.enumSegmented("terrain.clear.mode", ClearMode.values()));
        FieldRow clearH = terrain.add(rows.intNumber("terrain.clear.height", 0, 64, Names.t("pro.unit.blocks")));
        rows.onSync(() -> {
            StructureEntry w = host.working();
            if (w == null) {
                return;
            }
            FoundationMode fm = w.terrain().foundation().mode();
            block.visible = fm == FoundationMode.BLOCK;
            depth.visible = fm != FoundationMode.NONE;
            clearH.visible = w.terrain().clear().mode() != ClearMode.NONE;
            // 和 TerrainFitFeature.ownReason 同一套判定：这几种放法怎么设都不补，行就不显示
            TerrainAdjustment adapt = w.terrain().adapt();
            fit.visible = w.blocks().air() != PlaceAir.KEEP_FLUIDS && adapt != TerrainAdjustment.BURY
                    && !(adapt == TerrainAdjustment.NONE && fm == FoundationMode.NONE);
        });

    }

    private void blockRows(SwPanel blocks) {
        blocks.add(rows.enumDropdown("blocks.air", PlaceAir.values(), true));
        blocks.add(rows.enumSegmented("blocks.overwrite", OverwriteMode.values()));
        blocks.add(rows.percentSlider("blocks.integrity", 1, new double[] {65, 88, 97, 100}));
        blocks.add(rows.stringChips("blocks.integrityOnly", () -> promptBlockRef("blocks.integrityOnly", 32),
                PlacingTab::blockName));
        blocks.add(rows.toggle("blocks.protectBlockEntities"));
        blocks.add(rows.percentSlider("blocks.aging", 1, new double[] {0, 15, 35, 60}));
        blocks.add(rows.enumSegmented("blocks.waterlog", WaterlogMode.values()));
        blocks.add(rows.stringChips("blocks.ignore", () -> promptBlockRef("blocks.ignore", 64),
                PlacingTab::blockName));
        ListEditor replace = new ListEditor(host, "blocks.replace", 32, () -> {
            JsonObject o = new JsonObject();
            o.addProperty("from", "minecraft:cobblestone");
            o.addProperty("to", "minecraft:mossy_cobblestone");
            o.addProperty("chance", 1.0);
            return o;
        }, this::replaceRow, Names.t("pro.replace.empty"));
        blocks.add(rows.row("blocks.replace", replace));
        rows.onSync(replace::sync);

    }

    private void transformRows(SwPanel transform) {
        transform.add(rows.enumSet("transform.rotations", Rotation.values()));
        transform.add(rows.enumSet("transform.mirrors", Mirror.values()));

    }

    private void entityRows(SwPanel entities, StructureEntry e) {
        boolean hasEntities = e.template().entities() > 0;
        if (!hasEntities) {
            entities.add(new SwLabel(Names.t("pro.entities.none")).role(TextRole.CAPTION).color(Tone.HINT));
        }
        FieldRow em = entities.add(rows.enumSegmented("entities.mode", EntityMode.values()));
        FieldRow ep = entities.add(rows.toggle("entities.persistent"));
        if (!hasEntities) {
            rows.onSync(() -> {
                em.enabled(false);
                ep.enabled(false);
            });
        }

    }

    static Component blockName(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null && BuiltInRegistries.BLOCK.containsKey(rl)) {
            return BuiltInRegistries.BLOCK.get(rl).getName();
        }
        return Component.literal(id);
    }

    /** 方块 ID 或 #标签：格式不对算错误；游戏里没有这个方块只在校验那里出警告，这里照样收下。 */
    static Component validateBlockRef(String s) {
        String v = s.trim();
        if (v.isEmpty()) {
            return Names.t("pro.need_value");
        }
        String body = v.startsWith("#") ? v.substring(1) : v;
        if (ResourceLocation.tryParse(body) == null || body.isEmpty()) {
            return Names.t("pro.bad_resource");
        }
        return null;
    }

    private void promptBlockRef(String path, int max) {
        TextPromptModal.open(host.screen(), Names.param(path), Names.t("pro.block_or_tag"), "",
                Names.t("pro.block_or_tag_note"), List.of(), PlacingTab::validateBlockRef, v -> {
                    List<String> cur = rows.stringList(path);
                    String norm = normalizeRef(v);
                    if (!cur.contains(norm) && cur.size() < max) {
                        cur.add(norm);
                        rows.setStrings(path, cur);
                    }
                });
    }

    /** 补上省略的 minecraft: 命名空间。 */
    static String normalizeRef(String v) {
        String s = v.trim();
        boolean tag = s.startsWith("#");
        String body = tag ? s.substring(1) : s;
        ResourceLocation rl = ResourceLocation.tryParse(body);
        String out = rl == null ? body : rl.toString();
        return tag ? "#" + out : out;
    }

    private Runnable replaceRow(HRow row, int index, Supplier<JsonObject> item, ListEditor.ItemSetter set) {
        SwTextField from = row.add(new SwTextField(Names.t("pro.replace.from"), 128, v -> {
            if (validateBlockRef(v) == null) {
                set.set("from", new JsonPrimitive(normalizeRef(v)));
            }
        }), -1f);
        SwTextField to = row.add(new SwTextField(Names.t("pro.replace.to"), 128, v -> {
            String n = normalizeRef(v);
            if (!n.startsWith("#") && validateBlockRef(v) == null) {
                set.set("to", new JsonPrimitive(n));
            }
        }), -1f);
        SwNumberField chance = row.add(new SwNumberField(0, 100, 1, false, Component.literal("%"),
                v -> set.set("chance", new JsonPrimitive(ParamRows.roundTo(v / 100.0, 4)))), 56f);
        return () -> {
            JsonObject o = item.get();
            if (!from.isFocused() && o.has("from") && !o.get("from").getAsString().equals(from.value())) {
                from.setValue(o.get("from").getAsString());
            }
            if (!to.isFocused() && o.has("to") && !o.get("to").getAsString().equals(to.value())) {
                to.setValue(o.get("to").getAsString());
            }
            if (!chance.isFocused()) {
                chance.setValue(o.has("chance") ? o.get("chance").getAsDouble() * 100.0 : 100.0, false);
            }
        };
    }
}
