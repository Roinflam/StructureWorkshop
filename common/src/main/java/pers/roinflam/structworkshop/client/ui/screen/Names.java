package pers.roinflam.structworkshop.client.ui.screen;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.data.BiomeCheck;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.EntityMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.GroundReq;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.IntegrityTier;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.SampleMode;
import pers.roinflam.structworkshop.data.SimpleFit;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.WaterRule;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;

/**
 * 界面文字的统一出口：语言键前缀、字段名、枚举名、维度名、群系名。
 * 只用 Component，不碰客户端类（生成摘要在 GameTest 里也要能拼）。
 */
public final class Names {
    public static final String NS = "structworkshop.";

    private static final Map<Class<?>, String> ENUM_KEYS = new HashMap<>();

    static {
        ENUM_KEYS.put(PlacementMode.class, "placement_mode");
        ENUM_KEYS.put(RandomSpreadType.class, "spread");
        ENUM_KEYS.put(BiomeCheck.class, "biome_check");
        ENUM_KEYS.put(HeightMode.class, "height_mode");
        ENUM_KEYS.put(SampleMode.class, "sample");
        ENUM_KEYS.put(WaterRule.class, "water");
        ENUM_KEYS.put(Rotation.class, "rotation");
        ENUM_KEYS.put(Mirror.class, "mirror");
        ENUM_KEYS.put(TerrainAdjustment.class, "adapt");
        ENUM_KEYS.put(WorkshopStage.class, "stage");
        ENUM_KEYS.put(FoundationMode.class, "foundation");
        ENUM_KEYS.put(ClearMode.class, "clear");
        ENUM_KEYS.put(PlaceAir.class, "air");
        ENUM_KEYS.put(OverwriteMode.class, "overwrite");
        ENUM_KEYS.put(WaterlogMode.class, "waterlog");
        ENUM_KEYS.put(EntityMode.class, "entity_mode");
        ENUM_KEYS.put(LootMode.class, "loot_mode");
        ENUM_KEYS.put(CaptureAir.class, "capture_air");
        ENUM_KEYS.put(EntityFilter.class, "entity_filter");
    }

    private Names() {
    }

    public static MutableComponent t(String key, Object... args) {
        return Component.translatable(NS + key, args);
    }

    /** 字段的中文名（param.&lt;路径&gt;）。 */
    public static MutableComponent param(String path) {
        return t("param." + path);
    }

    /** 字段的悬停说明（param.&lt;路径&gt;.help）。 */
    public static MutableComponent help(String path) {
        return t("param." + path + ".help");
    }

    /** 枚举值的名字：enum.&lt;类型&gt;.&lt;序列化名&gt;。 */
    public static MutableComponent enumName(Enum<?> e) {
        String type = ENUM_KEYS.getOrDefault(e.getDeclaringClass(), e.getDeclaringClass().getSimpleName()
                .toLowerCase(Locale.ROOT));
        return t("enum." + type + "." + serialized(e));
    }

    /** 枚举值的说明（下拉项下面那行小字）。 */
    public static MutableComponent enumDesc(Enum<?> e) {
        String type = ENUM_KEYS.getOrDefault(e.getDeclaringClass(), e.getDeclaringClass().getSimpleName()
                .toLowerCase(Locale.ROOT));
        return t("enum." + type + "." + serialized(e) + ".desc");
    }

    public static String serialized(Enum<?> e) {
        if (e instanceof StringRepresentable s) {
            return s.getSerializedName();
        }
        return e.name().toLowerCase(Locale.ROOT);
    }

    public static MutableComponent place(SimplePlace p) {
        return t("simple.place." + p.getSerializedName());
    }

    public static MutableComponent fit(SimpleFit f) {
        return t("simple.fit." + f.getSerializedName());
    }

    public static MutableComponent ground(GroundReq g) {
        return t("simple.ground." + g.getSerializedName());
    }

    public static MutableComponent integrity(IntegrityTier i) {
        return t("simple.integrity." + i.getSerializedName());
    }

    /** 维度名：原版三个用固定译名，其它试 dimension.&lt;ns&gt;.&lt;path&gt;，没有就显示 ID。 */
    public static MutableComponent dim(ResourceLocation id) {
        if ("minecraft".equals(id.getNamespace())) {
            switch (id.getPath()) {
                case "overworld":
                    return t("dim.overworld");
                case "the_nether":
                    return t("dim.the_nether");
                case "the_end":
                    return t("dim.the_end");
                default:
                    break;
            }
        }
        return Component.translatableWithFallback("dimension." + id.getNamespace() + "." + id.getPath(),
                id.toString());
    }

    /** 群系条件（ID 或 #标签）的显示名：常用标签用卡片名，单个群系用游戏翻译（没有就把路径美化）。 */
    public static MutableComponent biome(String ref) {
        if (ref.startsWith("#")) {
            for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
                if (c.ref().equals(ref)) {
                    return t("biome.card." + c.key());
                }
            }
            return Component.literal(ref);
        }
        ResourceLocation id = ResourceLocation.tryParse(ref);
        if (id == null) {
            return Component.literal(ref);
        }
        return Component.translatableWithFallback("biome." + id.getNamespace() + "." + id.getPath(),
                pretty(id.getPath()));
    }

    /** cherry_grove → Cherry Grove。 */
    public static String pretty(String path) {
        String last = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
        StringBuilder sb = new StringBuilder();
        for (String w : last.split("_")) {
            if (w.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    /** 把几个名字用「、」连起来；超过 max 个时后面写「等 N 个」。 */
    public static MutableComponent joined(List<? extends Component> parts, int max) {
        MutableComponent out = Component.empty();
        int n = Math.min(parts.size(), max);
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                out.append(t("overview.summary.list_sep"));
            }
            out.append(parts.get(i));
        }
        if (parts.size() > max) {
            out.append(t("overview.summary.and_more", parts.size()));
        }
        return out;
    }

    /** 1204 → 1.2k，给列表第二行用。 */
    public static String shortCount(long n) {
        if (n < 1000) {
            return Long.toString(n);
        }
        if (n < 1_000_000) {
            double k = n / 1000.0;
            return (k < 10 ? String.format(Locale.ROOT, "%.1f", k) : Long.toString(Math.round(k))) + "k";
        }
        double m = n / 1_000_000.0;
        return (m < 10 ? String.format(Locale.ROOT, "%.1f", m) : Long.toString(Math.round(m))) + "M";
    }

    /** 1204 → 1,204。 */
    public static String grouped(long n) {
        return String.format(Locale.ROOT, "%,d", n);
    }
}
