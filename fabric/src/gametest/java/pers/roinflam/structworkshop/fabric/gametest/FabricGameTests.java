package pers.roinflam.structworkshop.fabric.gametest;

import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import pers.roinflam.structworkshop.gametest.GameTestCatalog;
import pers.roinflam.structworkshop.gametest.baseline.Baselines;

import java.util.Collection;

// fabric-gametest 入口点：Fabric API 对这个类调原版的 GameTestRegistry.register(Class)，原版会先 new 一个实例再调生成器
public class FabricGameTests {
    @GameTestGenerator
    public Collection<TestFunction> all() {
        if (Baselines.enabled()) {
            return Baselines.common();
        }
        return GameTestCatalog.all();
    }
}
