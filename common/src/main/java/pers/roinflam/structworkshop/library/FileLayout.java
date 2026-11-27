package pers.roinflam.structworkshop.library;

import java.nio.file.Path;
import javax.annotation.Nullable;

/**
 * 结构库在磁盘上的目录布局（设计 4.1）。root 是 config/structworkshop；worldRoot 是 &lt;存档&gt;/structworkshop，
 * 没有世界时（纯存储测试）为 null。所有路径只在这里拼，别处不写字面量。
 */
public final class FileLayout {
    private final Path root;
    private final @Nullable Path worldRoot;

    public FileLayout(Path root, @Nullable Path worldRoot) {
        this.root = root.toAbsolutePath().normalize();
        this.worldRoot = worldRoot == null ? null : worldRoot.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public @Nullable Path worldRoot() {
        return worldRoot;
    }

    public Path structures() {
        return root.resolve("structures");
    }

    public Path json(String id) {
        return structures().resolve(id + ".json");
    }

    public Path swt(String id) {
        return structures().resolve(id + ".swt");
    }

    public Path history() {
        return root.resolve("history");
    }

    public Path history(String id) {
        return history().resolve(id);
    }

    public Path historyFile(String id, String hash) {
        return history(id).resolve(hash + ".swt");
    }

    public Path importDir() {
        return root.resolve("import");
    }

    public Path imported() {
        return importDir().resolve("imported");
    }

    public Path exportDir() {
        return root.resolve("export");
    }

    public Path trash() {
        return root.resolve("trash");
    }

    /** 分类表（设计 15.2）：自建分类的名字和顺序。 */
    public Path categories() {
        return root.resolve("categories.json");
    }

    /** 记住的缺失方块处理规则（设计 15.4）：缺失方块 ID → 换成的方块或清空。 */
    public Path importRules() {
        return root.resolve("import-rules.json");
    }

    /** 对游戏内结构的改动表：只记和默认不同的项。 */
    public Path overrides() {
        return root.resolve("overrides.json");
    }

    /** 改动表读坏了改成这个名字留着，好让人手动救回来。 */
    public Path overridesBroken() {
        return root.resolve("overrides.json.broken");
    }

    /** 全部恢复默认之前另存一份。 */
    public Path overridesBackup() {
        return root.resolve("overrides.json.bak");
    }

    /** 顶替游戏内模板用的模板文件，按内容哈希命名，随整合包分发。 */
    public Path nativeTemplates() {
        return root.resolve("natives").resolve("templates");
    }

    public Path nativeTemplate(String hash) {
        return nativeTemplates().resolve(hash + ".nbt");
    }

    /** 存档里 generated/ 下哪些文件是结构工坊写的。 */
    public @Nullable Path generatedOwned() {
        return worldRoot == null ? null : worldRoot.resolve("generated-owned.json");
    }

    public Path readme() {
        return root.resolve("README.txt");
    }

    /** 创世神的原理图文件夹：和 config/structworkshop 同在 config 下，只读列出。 */
    public Path worldEditSchematics() {
        Path parent = root.getParent();
        return (parent != null ? parent : root).resolve("worldedit").resolve("schematics");
    }

    public @Nullable Path worldTemplates() {
        return worldRoot == null ? null : worldRoot.resolve("templates");
    }

    public @Nullable Path worldIndex() {
        return worldRoot == null ? null : worldRoot.resolve("templates").resolve("index.json");
    }
}
