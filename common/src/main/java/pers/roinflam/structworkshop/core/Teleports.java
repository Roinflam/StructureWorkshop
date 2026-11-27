package pers.roinflam.structworkshop.core;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * 定位结果里「点此传送」用的命令。不直接写 /tp：混合端上插件常把顶层的 tp 换成自己的（不认 @s），
 * 而 execute 的 run 重定向到的是原版命令树的根，落到的还是原版 tp；纯 Forge 上两种写法效果一样。
 * 顺带用 execute in 把维度带上，在别的维度点也能传过去。
 */
public final class Teleports {
    private Teleports() {
    }

    /** y 可以是 "~"。带开头的斜杠。 */
    public static String command(ResourceKey<Level> dim, int x, String y, int z) {
        return "/execute in " + dim.location() + " run tp @s " + x + " " + y + " " + z;
    }
}
