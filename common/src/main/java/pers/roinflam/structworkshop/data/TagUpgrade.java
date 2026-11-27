package pers.roinflam.structworkshop.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.StructureEntry.BlockRules;
import pers.roinflam.structworkshop.data.StructureEntry.Foundation;
import pers.roinflam.structworkshop.data.StructureEntry.PlaceOption;
import pers.roinflam.structworkshop.data.StructureEntry.Replace;
import pers.roinflam.structworkshop.data.StructureEntry.TerrainRules;
import pers.roinflam.structworkshop.data.StructureEntry.Where;
import pers.roinflam.structworkshop.platform.PlatformBiomeTags;

/**
 * 读进来的旧参数换成当前环境的写法，没有要换的原样返回同一个对象：
 * 别的加载器存下的群系、方块标签（如 #forge:is_hot）换成当前加载器的写法；
 * 游戏版本升级时原版改了名的方块（参数 json 不经 DataFixer）换成新名字。
 */
public final class TagUpgrade {
    // 只在旧名已经不存在、新名存在时才换，所以老版本上照常是原样
    private static final Map<String, String> RENAMED_BLOCKS = Map.of("minecraft:grass", "minecraft:short_grass");

    private TagUpgrade() {
    }

    public static StructureEntry entry(StructureEntry e) {
        Where w = e.where();
        List<String> inc = list(w.biomes());
        List<String> exc = list(w.excludeBiomes());
        if (inc != w.biomes() || exc != w.excludeBiomes()) {
            e = e.withWhere(new Where(w.dimensions(), w.excludeDimensions(), inc, exc, w.biomeCheck()));
        }
        BlockRules b = e.blocks();
        List<String> only = list(b.integrityOnly());
        List<String> ignore = list(b.ignore());
        List<Replace> replace = b.replace();
        List<Replace> rep = null;
        for (int i = 0; i < replace.size(); i++) {
            Replace r = replace.get(i);
            String from = tag(r.from());
            ResourceLocation to = block(r.to());
            if (!from.equals(r.from()) || to != r.to()) {
                if (rep == null) {
                    rep = new ArrayList<>(replace);
                }
                rep.set(i, new Replace(from, to, r.chance()));
            }
        }
        if (only != b.integrityOnly() || ignore != b.ignore() || rep != null) {
            e = e.withBlocks(new BlockRules(b.air(), b.overwrite(), b.integrity(), only, b.protectBlockEntities(),
                    b.aging(), b.waterlog(), ignore, rep != null ? List.copyOf(rep) : replace));
        }
        TerrainRules t = e.terrain();
        Foundation f = foundation(t.foundation());
        if (f != t.foundation()) {
            e = e.withTerrain(new TerrainRules(t.adapt(), t.stage(), f, t.clear(), t.fit()));
        }
        List<PlaceOption> more = e.morePlaces();
        List<PlaceOption> places = null;
        for (int i = 0; i < more.size(); i++) {
            PlaceOption o = more.get(i);
            Foundation of = foundation(o.foundation());
            if (of != o.foundation()) {
                if (places == null) {
                    places = new ArrayList<>(more);
                }
                places.set(i, new PlaceOption(o.position(), o.air(), o.adapt(), of, o.clear()));
            }
        }
        if (places != null) {
            e = e.withMorePlaces(List.copyOf(places));
        }
        return e;
    }

    public static List<String> list(List<String> in) {
        List<String> out = null;
        for (int i = 0; i < in.size(); i++) {
            String s = in.get(i);
            String t = tag(s);
            if (!t.equals(s)) {
                if (out == null) {
                    out = new ArrayList<>(in);
                }
                out.set(i, t);
            }
        }
        return out == null ? in : List.copyOf(out);
    }

    private static String tag(String s) {
        if (s.startsWith("#")) {
            return PlatformBiomeTags.get().upgradeTag(s);
        }
        String renamed = RENAMED_BLOCKS.get(s);
        return renamed != null && renamedNow(s, renamed) ? renamed : s;
    }

    private static Foundation foundation(Foundation f) {
        ResourceLocation b = block(f.block());
        return b == f.block() ? f : new Foundation(f.mode(), b, f.maxDepth());
    }

    private static ResourceLocation block(ResourceLocation id) {
        if (id == null) {
            return null;
        }
        String renamed = RENAMED_BLOCKS.get(id.toString());
        return renamed != null && renamedNow(id.toString(), renamed) ? ResourceLocation.tryParse(renamed) : id;
    }

    private static boolean renamedNow(String old, String now) {
        return !BuiltInRegistries.BLOCK.containsKey(ResourceLocation.tryParse(old))
                && BuiltInRegistries.BLOCK.containsKey(ResourceLocation.tryParse(now));
    }
}
