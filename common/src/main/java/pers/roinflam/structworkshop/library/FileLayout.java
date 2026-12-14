package pers.roinflam.structworkshop.library;

import java.nio.file.Path;
import javax.annotation.Nullable;

// root 是 config/structworkshop；worldRoot 是 <存档>/structworkshop，没有世界时（纯存储测试）为 null。
// 所有路径只在这里拼，别处不写字面量。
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

    public Path categories() {
        return root.resolve("categories.json");
    }

    public Path importRules() {
        return root.resolve("import-rules.json");
    }

    public Path overrides() {
        return root.resolve("overrides.json");
    }

    // 读坏了改成这个名字留着，好让人手动救回来
    public Path overridesBroken() {
        return root.resolve("overrides.json.broken");
    }

    public Path overridesBackup() {
        return root.resolve("overrides.json.bak");
    }

    public Path nativeTemplates() {
        return root.resolve("natives").resolve("templates");
    }

    public Path nativeTemplate(String hash) {
        return nativeTemplates().resolve(hash + ".nbt");
    }

    public @Nullable Path generatedOwned() {
        return worldRoot == null ? null : worldRoot.resolve("generated-owned.json");
    }

    public Path readme() {
        return root.resolve("README.txt");
    }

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
