package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.EditService;

/** 「放在」多选和补丁 / 合并 / 校验的配合。 */
public final class LibraryPlacesTests {
    private static final String EMPTY = "empty";

    private LibraryPlacesTests() {
    }

    private static StructureEntry.PlaceOption badSky(StructureEntry e) {
        StructureEntry sky = SimpleMappings.withPlace(e.onlyPlace(0), SimplePlace.SKY);
        StructureEntry.PositionRules q = sky.position();
        return sky.withPosition(new StructureEntry.PositionRules(q.heightMode(), q.sample(), 50, 10, q.autoRange(),
                q.relativeToSeaLevel(), q.sink(), q.yOffset(), q.water(), q.minWaterDepth(), q.maxWaterDepth(),
                q.maxSlope(), q.minCover(), q.solidRatio(), q.needHeadroom())).primaryPlace();
    }

    private static String errs(List<FieldError> l) {
        StringBuilder sb = new StringBuilder();
        for (FieldError f : l) {
            if (f.severity() == Severity.ERROR) {
                sb.append(f.path()).append(':').append(f.key()).append(' ');
            }
        }
        return sb.toString();
    }

    /** 第 3 种放法本来就有错，删掉前面好的第 2 种：错误只是换了下标，不该当成新错误把删除挡掉。 */
    @GameTest(template = EMPTY)
    public static void deletingEarlierPlaceKeepsOldError(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            StructureEntry e0 = LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            StructureEntry water = SimpleMappings.withPlace(e0, SimplePlace.WATER_SURFACE);
            StructureEntry e1 = e0.withPlaces(List.of(e0.primaryPlace(), water.primaryPlace(), badSky(e0)));
            Files.writeString(root.resolve("structures").resolve("hut.json"), EntryCodecs.writeJson(e1, null),
                    StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                StructureEntry cur = env.lib().store().entry("hut");
                check(cur.placeCount() == 3, "应读成三种放法：" + cur.placeCount());
                List<FieldError> before = env.lib().store().get("hut").problems();
                check(errs(before).contains("morePlaces.2.position.maxY"), "第 3 种的错应在 morePlaces.2 上：" + errs(before));
                StructureEntry next = cur.withPlaces(List.of(cur.places().get(0), cur.places().get(2)));
                Map<String, JsonElement> ch = EntryPaths.diff(cur, next);
                EditService.Outcome o = env.lib().edits().patch("hut", cur.revision(), ch, false, "Steve");
                check(o.status() == EditStatus.OK, "删掉没毛病的第 2 种应该成功，实际 " + o.status() + "，错误 "
                        + errs(o.errors()));
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 同上，删的是主放法：第 2 种（有错）顶成主放法，错误路径从 morePlaces.k 变成 position.*。 */
    @GameTest(template = EMPTY)
    public static void deletingPrimaryKeepsOldError(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            StructureEntry e0 = LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            StructureEntry e1 = e0.withPlaces(List.of(e0.primaryPlace(), badSky(e0)));
            Files.writeString(root.resolve("structures").resolve("hut.json"), EntryCodecs.writeJson(e1, null),
                    StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                StructureEntry cur = env.lib().store().entry("hut");
                StructureEntry.PlaceOption water = SimpleMappings.withPlace(cur.onlyPlace(0),
                        SimplePlace.WATER_SURFACE).primaryPlace();
                // 去掉主放法（地表），加一种水面：有错的空中这种还在，只是挪到了第 1 位
                StructureEntry next = cur.withPlaces(List.of(cur.places().get(1), water));
                EditService.Outcome o = env.lib().edits().patch("hut", cur.revision(), EntryPaths.diff(cur, next),
                        false, "Steve");
                check(o.status() == EditStatus.OK, "原有的错只是挪了位置，不该挡住；实际 " + o.status() + "，错误 "
                        + errs(o.errors()));
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /**
     * A 改了主放法的 maxSlope，B 在同一个 base 上删掉主放法：B 的补丁里没有 position.maxSlope（新旧主放法这项相同），
     * 合并后 A 给地表设的坡度落到了顶上来的水面那种上。
     */
    @GameTest(template = EMPTY)
    public static void mergeAfterPrimaryRemoved(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            StructureEntry e0 = LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            StructureEntry land = SimpleMappings.withPlace(e0, SimplePlace.SURFACE);
            StructureEntry e1 = SimpleMappings.togglePlace(land, SimplePlace.WATER_SURFACE);
            Files.writeString(root.resolve("structures").resolve("hut.json"), EntryCodecs.writeJson(e1, null),
                    StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                EditService ed = env.lib().edits();
                StructureEntry atBase = env.lib().store().entry("hut");
                int base = atBase.revision();
                int slope0 = atBase.morePlaces().get(0).position().maxSlope();
                EditService.Outcome a = ed.patch("hut", base, Map.of("position.maxSlope", new JsonPrimitive(3)),
                        false, "Alex");
                check(a.status() == EditStatus.OK, "A 应直接成功：" + a.status());
                StructureEntry bNext = SimpleMappings.togglePlace(atBase, SimplePlace.SURFACE);
                Map<String, JsonElement> bCh = EntryPaths.diff(atBase, bNext);
                EditService.Outcome b = ed.patch("hut", base, bCh, false, "Steve");
                StructureEntry fin = env.lib().store().entry("hut");
                check(b.status() == EditStatus.CONFLICT || fin.position().maxSlope() == slope0,
                        "B 删掉主放法后，A 给地表设的坡度不该落到水面那种上：status=" + b.status() + " keys=" + bCh.keySet()
                                + " 现主放法=" + fin.position().heightMode() + " maxSlope=" + fin.position().maxSlope());
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 旧客户端只认主放法的路径：改 position.* 不碰 morePlaces；morePlaces 项里写错键名照样被挡。 */
    @GameTest(template = EMPTY)
    public static void oldClientPatchAndTypo(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            StructureEntry e0 = LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            StructureEntry e1 = SimpleMappings.togglePlace(SimpleMappings.withPlace(e0, SimplePlace.SURFACE),
                    SimplePlace.WATER_SURFACE);
            Files.writeString(root.resolve("structures").resolve("hut.json"), EntryCodecs.writeJson(e1, null),
                    StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                EditService ed = env.lib().edits();
                StructureEntry cur = env.lib().store().entry("hut");
                EditService.Outcome o = ed.patch("hut", cur.revision(),
                        Map.of("position.heightMode", new JsonPrimitive("underground")), false, "Old");
                StructureEntry after = env.lib().store().entry("hut");
                check(o.status() == EditStatus.OK && after.morePlaces().equals(cur.morePlaces())
                        && after.position().heightMode() == HeightMode.UNDERGROUND, "只改主放法时 morePlaces 应原样：" + o.status());
                EditService.Outcome t = ed.patch("hut", after.revision(), Map.of("morePlaces",
                        JsonParser.parseString("[{\"positon\": {\"heightMode\": \"water_surface\"}}]")), false, "S");
                check(t.status() == EditStatus.INVALID, "morePlaces 项里键名写错应被挡：" + t.status());
            } finally {
                LbKit.cleanup(env);
            }
        });
    }
}
