package pers.roinflam.structworkshop.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.gametest.framework.TestFunction;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.gametest.core.ConfigReloadTests;
import pers.roinflam.structworkshop.gametest.core.CoreCodecTests;
import pers.roinflam.structworkshop.gametest.core.PaletteRemapTests;
import pers.roinflam.structworkshop.gametest.library.LibraryCaptureTests;
import pers.roinflam.structworkshop.gametest.library.LibraryCategoryTests;
import pers.roinflam.structworkshop.gametest.library.LibraryContainerTests;
import pers.roinflam.structworkshop.gametest.library.LibraryEntityCoordTests;
import pers.roinflam.structworkshop.gametest.library.LibraryGuardTests;
import pers.roinflam.structworkshop.gametest.library.LibraryImportTests;
import pers.roinflam.structworkshop.gametest.library.LibraryMergeTests;
import pers.roinflam.structworkshop.gametest.library.LibraryNetTests;
import pers.roinflam.structworkshop.gametest.library.SavedNamesTests;
import pers.roinflam.structworkshop.gametest.library.LibraryPlacesTests;
import pers.roinflam.structworkshop.gametest.library.LibraryRemapTests;
import pers.roinflam.structworkshop.gametest.library.LibrarySaveFailTests;
import pers.roinflam.structworkshop.gametest.library.LibraryStorageTests;
import pers.roinflam.structworkshop.gametest.overrides.AccessTests;
import pers.roinflam.structworkshop.gametest.overrides.ApplyTests;
import pers.roinflam.structworkshop.gametest.overrides.CatalogTests;
import pers.roinflam.structworkshop.gametest.overrides.ContentTests;
import pers.roinflam.structworkshop.gametest.overrides.LocateTests;
import pers.roinflam.structworkshop.gametest.overrides.NativePreviewTests;
import pers.roinflam.structworkshop.gametest.overrides.PoolTests;
import pers.roinflam.structworkshop.gametest.overrides.StoreTests;
import pers.roinflam.structworkshop.gametest.preview.PreviewTests;
import pers.roinflam.structworkshop.gametest.screens.CategoryBarTests;
import pers.roinflam.structworkshop.gametest.screens.ContainerPageTests;
import pers.roinflam.structworkshop.gametest.screens.NativeLogicTests;
import pers.roinflam.structworkshop.gametest.screens.RemapScreenTests;
import pers.roinflam.structworkshop.gametest.screens.ScreensLogicTests;
import pers.roinflam.structworkshop.gametest.selection.SelectionLogicTests;
import pers.roinflam.structworkshop.gametest.terrainfit.TerrainCutTests;
import pers.roinflam.structworkshop.gametest.terrainfit.TerrainFitApiTests;
import pers.roinflam.structworkshop.gametest.terrainfit.TerrainFitTests;
import pers.roinflam.structworkshop.gametest.terrainfit.TerrainSlopeTests;
import pers.roinflam.structworkshop.gametest.uikit.AdvancementSkinTests;
import pers.roinflam.structworkshop.gametest.uikit.BookLayoutTests;
import pers.roinflam.structworkshop.gametest.uikit.MoonlitLayoutTests;
import pers.roinflam.structworkshop.gametest.uikit.BookSkinTests;
import pers.roinflam.structworkshop.gametest.uikit.ClassicLayoutTests;
import pers.roinflam.structworkshop.gametest.uikit.NativeLayoutTests;
import pers.roinflam.structworkshop.gametest.uikit.ThemeLogicTests;
import pers.roinflam.structworkshop.gametest.uikit.UiKitLogicTests;
import pers.roinflam.structworkshop.gametest.worldgen.ScaleTests;
import pers.roinflam.structworkshop.gametest.worldgen.SubstituteClashTests;
import pers.roinflam.structworkshop.gametest.worldgen.SubstituteTests;
import pers.roinflam.structworkshop.gametest.worldgen.TestPlacement;
import pers.roinflam.structworkshop.gametest.worldgen.TestRegrowth;
import pers.roinflam.structworkshop.gametest.worldgen.TestUndo;
import pers.roinflam.structworkshop.gametest.worldgen.TestWorldgen;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

// 各加载器对模板名的处理不一样（Forge 靠注解补命名空间，Fabric 把 "empty" 当成 minecraft:empty），
// 所以只用原版 @GameTest，测试名和模板名自己拼：类名.方法名（小写），模板没写命名空间就补本模组的。
public final class GameTestCatalog {
    public static final List<Class<?>> CLASSES = List.of(
            ConfigReloadTests.class,
            CoreCodecTests.class,
            PaletteRemapTests.class,
            LibraryCaptureTests.class,
            LibraryCategoryTests.class,
            LibraryContainerTests.class,
            LibraryEntityCoordTests.class,
            LibraryGuardTests.class,
            LibraryImportTests.class,
            LibraryMergeTests.class,
            LibraryNetTests.class,
            SavedNamesTests.class,
            LibraryPlacesTests.class,
            LibraryRemapTests.class,
            LibrarySaveFailTests.class,
            LibraryStorageTests.class,
            AccessTests.class,
            ApplyTests.class,
            CatalogTests.class,
            ContentTests.class,
            LocateTests.class,
            NativePreviewTests.class,
            PoolTests.class,
            StoreTests.class,
            PreviewTests.class,
            CategoryBarTests.class,
            ContainerPageTests.class,
            NativeLogicTests.class,
            RemapScreenTests.class,
            ScreensLogicTests.class,
            SelectionLogicTests.class,
            TerrainCutTests.class,
            TerrainFitApiTests.class,
            TerrainFitTests.class,
            TerrainSlopeTests.class,
            AdvancementSkinTests.class,
            BookLayoutTests.class,
            BookSkinTests.class,
            ClassicLayoutTests.class,
            NativeLayoutTests.class,
            MoonlitLayoutTests.class,
            ThemeLogicTests.class,
            UiKitLogicTests.class,
            ScaleTests.class,
            SubstituteClashTests.class,
            SubstituteTests.class,
            TestPlacement.class,
            TestRegrowth.class,
            TestUndo.class,
            TestWorldgen.class
    );

    private GameTestCatalog() {
    }

    public static List<TestFunction> all() {
        // 次序照 Forge 扫注解的做法：全部方法进 HashSet 再遍历，Method 的哈希只由类名和方法名定，各加载器上次序一致。
        // 测试场地里的摆位跟着次序走，有的测试对邻居敏感，别改成排序。
        Set<Method> methods = new HashSet<>();
        for (Class<?> c : CLASSES) {
            methods.addAll(Arrays.asList(c.getDeclaredMethods()));
        }
        List<TestFunction> out = new ArrayList<>();
        for (Method m : methods) {
            GameTest t = m.getAnnotation(GameTest.class);
            if (t == null) {
                continue;
            }
            String suite = m.getDeclaringClass().getSimpleName().toLowerCase(Locale.ROOT);
            String name = suite + "." + m.getName().toLowerCase(Locale.ROOT);
            String template = t.template().isEmpty() ? name : t.template();
            String structure = template.indexOf(':') >= 0 ? template : SwIds.MODID + ":" + template;
            // skyAccess 一律给真：给假时测试框架在场地顶上盖一层屏障，读高度图、往上放结构的测试会撞上
            out.add(new TestFunction(t.batch(), name, structure,
                    StructureUtils.getRotationForRotationSteps(t.rotationSteps()),
                    t.timeoutTicks(), t.setupTicks(), t.required(), t.manualOnly(), t.attempts(), t.requiredSuccesses(),
                    true, invoker(m)));
        }
        return out;
    }

    private static Consumer<GameTestHelper> invoker(Method m) {
        return helper -> {
            try {
                Object self = Modifier.isStatic(m.getModifiers()) ? null : m.getDeclaringClass().getDeclaredConstructor().newInstance();
                m.invoke(self, helper);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException r) {
                    throw r;
                }
                throw new RuntimeException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        };
    }
}
