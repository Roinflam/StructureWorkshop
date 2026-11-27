package pers.roinflam.structworkshop.library;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.slf4j.Logger;

/**
 * 开服时在 config/structworkshop/ 下写一份 README.txt，说明每个文件是干什么的（程序不读它）。
 * 内容和上一次一样就不重写，免得每次开服都改文件时间。
 */
public final class ReadmeWriter {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final String TEXT = """
            结构工坊 / Structure Workshop
            ============================

            这个文件夹是结构库，对所有世界生效。整合包作者把 structures/、categories.json 和 import-rules.json（需要的话连 history/）整个打进整合包的 config 就行。
            This folder is the structure library and applies to every world. Pack authors ship structures/, categories.json and import-rules.json (and history/ if needed) in the pack's config.

            structures/<id>.json   生成参数 / generation settings（UTF-8，可手改，改完 /sw reload）
            structures/<id>.swt    模板 / template（文件名就是结构 ID，规则 [a-z0-9_.-]{1,64}，不以 . 结尾）
            categories.json        分类表 / category list（自建分类的名字和显示顺序，可手改，改完 /sw reload）
            import-rules.json      记住的缺失方块处理规则 / remembered rules for missing blocks
                                   （缺失方块 ID → 替换为的方块，空串表示清空；可手改，改完 /sw reload）
            history/<id>/          被覆盖掉的旧模板 / replaced templates（保留 storage.historyKeep 份）
            import/                放 .nbt / .schem，在结构库「导入」里或 /sw import <文件> 转换，转完原文件移进 import/imported/
                                   Drop .nbt / .schem here, then use Import in the library or /sw import <file>
            export/                /sw export 写到这里 / exports go here
            trash/                 回收站 / trash（storage.trashKeepDays 天后自动清掉）
            overrides.json         对原版和其它模组结构的修改 / changes to vanilla and other mods' structures
                                   （只记和默认不同的项，可手改，改完 /sw reload；文件损坏时改名为 overrides.json.broken）
            natives/templates/     顶替模板时保存的模板文件 / template files used to replace game templates（随整合包分发）

            手放文件 / Files added by hand:
            - 只有 .swt：自动生成默认参数，停用。丢文件进来不会突然开始刷结构。
              Only a .swt: default settings are created, disabled.
            - 只有 .json：标「模板缺失」，不参与生成。 / Only a .json: marked "template missing".
            - 文件名不合规会被改成合规的 ID，原名记进名称。 / Bad file names are renamed; the old name becomes the display name.

            启动配置 / Startup config:
            - config/structworkshop-startup.toml 的 registerWandItem 设为 false 时不注册选区杖物品，未安装本模组的客户端也能进入服务器，
              /sw wand 改为发放带标记的烈焰棒。修改后需要重启。
              Set registerWandItem = false in config/structworkshop-startup.toml so players without the mod can join; needs a restart.

            注意 / Notes:
            - 改动只对还没生成过的区块生效。 / Changes only affect chunks that have not generated yet.
            - 原版超平坦预设、写了结构列表的世界预设不会生成这些结构；虚空 / 空岛世界里地表类高度模式找不到地面。
              Vanilla superflat presets list their own structures, so these structures do not appear there.
            - 世界里用过的模板会复制到 <存档>/structworkshop/templates/，远处还没放完的结构照旧用旧版，/sw cache prune 可以清。
              Templates used by a world are copied into <world>/structworkshop/templates/; /sw cache prune clears old ones.
            """;

    private ReadmeWriter() {
    }

    static void write(FileLayout layout, IoExecutor io) {
        io.execute(() -> {
            try {
                byte[] bytes = TEXT.getBytes(StandardCharsets.UTF_8);
                if (Files.isRegularFile(layout.readme())
                        && java.util.Arrays.equals(Files.readAllBytes(layout.readme()), bytes)) {
                    return;
                }
                IoExecutor.writeAtomic(layout.readme(), bytes);
            } catch (IOException e) {
                LOGGER.warn("cannot write {}: {}", layout.readme(), e.toString());
            }
        });
    }
}
