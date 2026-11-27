package pers.roinflam.structworkshop.forge.gametest;

import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraftforge.gametest.GameTestHolder;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.gametest.GameTestCatalog;
import pers.roinflam.structworkshop.gametest.baseline.Baselines;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

// 原版拿生成器方法时会先 new 一个所在类的实例，所以要留着公开的无参构造。
@GameTestHolder(SwIds.MODID)
public class ForgeGameTests {
    @GameTestGenerator
    public static Collection<TestFunction> all() {
        if (Baselines.enabled()) {
            List<TestFunction> out = new ArrayList<>(Baselines.common());
            out.addAll(ForgeBaselines.all());
            return out;
        }
        List<TestFunction> out = new ArrayList<>(GameTestCatalog.all());
        out.addAll(ForgeWorldgenTests.all());
        return out;
    }
}
