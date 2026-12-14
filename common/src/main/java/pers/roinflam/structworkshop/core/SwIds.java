package pers.roinflam.structworkshop.core;

import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

public final class SwIds {
    public static final String MODID = "structworkshop";
    // 客户端行为变了就升，两端必须一起换 jar
    public static final String PROTOCOL = "4";
    public static final int ENTRY_FORMAT = 1, TEMPLATE_FORMAT = 1, PIECE_VERSION = 1;
    // 承载结构的包围盒要往外各扩 12
    public static final int NATURAL_MAX_HORIZONTAL = 1_000_000;
    // 更宽的结构分成多块，每块一个接力起点
    public static final int SINGLE_START_MAX = 248;
    public static final int START_MIN_OFFSET = -116, START_MAX_EDGE = 131;
    /** 不许以 . 结尾：Windows 建文件 / 目录时会悄悄去掉结尾的点（回收站目录、history 目录会对不上），也挡掉「.」「..」。 */
    /** 实体 Forge 持久数据：刷怪笼刷出来的（抓取不收）；SPAWNER_POS 是刷出它的刷怪笼方块坐标（撤销试放时一并收走）。 */
    public static final String FROM_SPAWNER = "structworkshop:from_spawner", SPAWNER_POS = "structworkshop:spawner_pos";
    public static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_.-]{0,63}[a-z0-9_-]");
    /**
     * Windows 的设备名：ID 会直接当文件名（con.swt、nul.json），老版本 Windows 上打开的是设备而不是文件，
     * 第一个点前面是设备名就算（con.a.json 也不行）。
     */
    private static final Pattern WINDOWS_DEVICE = Pattern.compile("(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?",
            Pattern.CASE_INSENSITIVE);

    public static boolean validId(@Nullable String id) {
        return id != null && ID_PATTERN.matcher(id).matches() && !windowsDevice(id);
    }

    public static boolean windowsDevice(String name) {
        return WINDOWS_DEVICE.matcher(name).matches();
    }

    private SwIds() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
