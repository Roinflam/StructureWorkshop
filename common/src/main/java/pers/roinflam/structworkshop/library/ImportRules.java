package pers.roinflam.structworkshop.library;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapRule;

// 只记「换成」和「清空」，下次遇到同一种缺失方块时自动填好；几个管理员共用一套。
// 内存里的表只在服务端主线程上改，每改一次排到 IO 线程上先写临时文件再原子改名；读不出来时改名成 .broken、按空表继续，读盘出错时不改名、这次运行也不写，免得盖掉好文件。
// 目标方块现在不存在（模组卸了）或是剥离开着时的命令方块，这一条当没有（effective），留在文件里不删。
public final class ImportRules {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int FORMAT = 1;
    public static final int MAX = RemapRule.MAX_RULES;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** 读文件的结果。broken：读不出来，按空表；unreadable：这次运行不写文件（读盘出错、坏文件没能改名、更新版本的格式）。 */
    public record Loaded(Map<String, RemapRule> rules, JsonObject extra, boolean broken, boolean unreadable) {
        static Loaded empty() {
            return new Loaded(Map.of(), new JsonObject(), false, false);
        }
    }

    public record Bad(String name, String key, String target) {
    }

    private final Path file;
    private final IoExecutor io;
    private final Executor main;
    /** 按记下的先后排，最早的在前；超过上限从前面删。 */
    private final LinkedHashMap<String, RemapRule> rules = new LinkedHashMap<>();
    private JsonObject extra = new JsonObject();
    private int mods;
    private boolean writeBlocked;
    private @Nullable byte[] lastWritten;

    ImportRules(Path file, IoExecutor io, Executor main) {
        this.file = file;
        this.io = io;
        this.main = main;
    }

    // 顶层不是对象、rules 不是对象时改名成 .broken（已有就覆盖），按空表。
    // 单条的键为空或太长、值不是字符串、目标不是合法的方块 ID 时丢掉这一条并记日志；超过 MAX 条时留最后的。
    public static Loaded read(Path file) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            return Loaded.empty();
        } catch (IOException e) {
            LOGGER.error("structworkshop: cannot read {}: {}; it will not be written this session", file,
                    e.toString());
            return new Loaded(Map.of(), new JsonObject(), true, true);
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        boolean newer = false;
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!root.isJsonObject()) {
                throw new JsonParseException("top level is not an object");
            }
            JsonObject obj = root.getAsJsonObject();
            JsonElement fmt = obj.get("format");
            if (fmt != null && fmt.isJsonPrimitive() && fmt.getAsJsonPrimitive().isNumber()
                    && fmt.getAsDouble() > FORMAT) {
                newer = true;
                LOGGER.warn("structworkshop: {} was written by a newer version (format {}); it is read but not "
                        + "written this session", file, fmt);
            }
            JsonObject extra = new JsonObject();
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                if (!e.getKey().equals("format") && !e.getKey().equals("rules")) {
                    extra.add(e.getKey(), e.getValue());
                }
            }
            LinkedHashMap<String, RemapRule> out = new LinkedHashMap<>();
            JsonElement r = obj.get("rules");
            int dropped = 0;
            if (r != null && !r.isJsonNull()) {
                if (!r.isJsonObject()) {
                    throw new JsonParseException("rules is not an object");
                }
                for (Map.Entry<String, JsonElement> e : r.getAsJsonObject().entrySet()) {
                    String name = e.getKey();
                    RemapRule rule;
                    try {
                        rule = name.isEmpty() || name.length() > RemapRule.MAX_NAME ? null
                                : RemapRule.fromJsonValue(name, e.getValue());
                    } catch (RemapRule.BadRules bad) {
                        rule = null;
                    }
                    if (rule == null || rule.action() == RemapAction.KEEP) {
                        dropped++;
                        continue;
                    }
                    out.remove(name);
                    out.put(name, rule);
                }
            }
            while (out.size() > MAX) {
                Iterator<String> it = out.keySet().iterator();
                it.next();
                it.remove();
                dropped++;
            }
            if (dropped > 0) {
                LOGGER.warn("structworkshop: dropped {} invalid or extra rules from {}", dropped, file);
            }
            return new Loaded(Collections.unmodifiableMap(out), extra, false, newer);
        } catch (JsonParseException | IllegalStateException e) {
            if (newer) {
                LOGGER.warn("structworkshop: cannot understand {} written by a newer version ({}); the file is left "
                        + "as it is", file, e.getMessage());
                return new Loaded(Map.of(), new JsonObject(), true, true);
            }
            LOGGER.warn("structworkshop: {} is broken ({}), renamed to {}.broken; starting with no remembered rules",
                    file, e.getMessage(), file.getFileName());
            return new Loaded(Map.of(), new JsonObject(), true, !moveBroken(file));
        }
    }

    private static boolean moveBroken(Path file) {
        try {
            if (!Files.exists(file)) {
                return true;
            }
            IoExecutor.moveAtomic(file, file.resolveSibling(file.getFileName() + ".broken"));
            return true;
        } catch (IOException e) {
            LOGGER.error("structworkshop: cannot rename broken {}: {}", file, e.toString());
            return false;
        }
    }

    void load(Loaded l) {
        rules.clear();
        rules.putAll(l.rules());
        extra = l.extra().deepCopy();
        writeBlocked = l.unreadable();
        if (writeBlocked) {
            LOGGER.error("structworkshop: import-rules.json will not be written this session; fix or remove the "
                    + "file and run /sw reload");
        }
        lastWritten = null;
        mods++;
    }

    // 读文件期间表被改过就不换（那次改动排在读之后写进了文件）。文件坏了（同 categories.json）保留内存里的表，
    // 坏文件已改名留底的按内存重写一份好文件；读盘出错的这次运行不写。内容和顺序都没变就不重写文件。
    boolean reloaded(Loaded l, int modsAtRead) {
        if (mods != modsAtRead) {
            LOGGER.info("structworkshop: remembered rules changed while reloading import-rules.json; kept the "
                    + "in-memory table");
            return false;
        }
        writeBlocked = l.unreadable();
        if (l.broken()) {
            lastWritten = null;
            save();
            return true;
        }
        extra = l.extra().deepCopy();
        if (!new ArrayList<>(rules.entrySet()).equals(new ArrayList<>(l.rules().entrySet()))) {
            rules.clear();
            rules.putAll(l.rules());
            mods++;
            lastWritten = null;
        }
        return true;
    }

    public Map<String, RemapRule> all() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(rules));
    }

    public @Nullable RemapRule get(String name) {
        return rules.get(name);
    }

    public int size() {
        return rules.size();
    }

    public int mods() {
        return mods;
    }

    public Map<String, RemapRule> effective(boolean stripCommandBlocks) {
        Map<String, RemapRule> out = new LinkedHashMap<>();
        rules.forEach((k, r) -> {
            if (check(k, r, stripCommandBlocks) == null) {
                out.put(k, r);
            }
        });
        return out;
    }

    // 必须是服务端注册表里有的方块；剥离开着时不能是命令方块三种，不然能借导入绕过剥离
    public static @Nullable Bad check(String name, RemapRule r, boolean stripCommandBlocks) {
        if (r.action() != RemapAction.REPLACE) {
            return null;
        }
        String target = String.valueOf(r.to());
        Optional<Block> b = BuiltInRegistries.BLOCK.getOptional(r.to());
        if (b.isEmpty()) {
            return new Bad(name, "msg.remap_reason.no_block", target);
        }
        if (stripCommandBlocks && RegionCapturer.isCommandBlock(b.get().defaultBlockState())) {
            return new Bad(name, "msg.remap_reason.command_block", target);
        }
        return null;
    }

    public static @Nullable Bad checkAll(Map<String, RemapRule> rules, boolean stripCommandBlocks) {
        for (Map.Entry<String, RemapRule> e : rules.entrySet()) {
            Bad b = check(e.getKey(), e.getValue(), stripCommandBlocks);
            if (b != null) {
                return b;
            }
        }
        return null;
    }

    // shown 是界面上列出的每一种：选了换成 / 清空的写进去，已有的更新并挪到最后；选了保留的删掉，超过上限删最早的。
    // 由处理请求在全部做完之后调一次；命令导入、/sw missing <id> apply 用的就是这张表，不调。
    public void remember(Map<String, RemapRule> shown) {
        boolean changed = false;
        for (Map.Entry<String, RemapRule> e : shown.entrySet()) {
            String k = e.getKey();
            RemapRule r = e.getValue();
            if (r.action() == RemapAction.KEEP) {
                changed |= rules.remove(k) != null;
            } else {
                // 已有的先删再加，挪到最后；内容和位置都没变时 save 比对字节后不会重写文件
                rules.remove(k);
                rules.put(k, r);
                changed = true;
            }
        }
        changed |= trim();
        if (changed) {
            changed();
        }
    }

    public void set(String name, RemapRule r) {
        if (r.action() == RemapAction.KEEP) {
            remove(name);
            return;
        }
        rules.remove(name);
        rules.put(name, r);
        trim();
        changed();
    }

    public boolean remove(String name) {
        if (rules.remove(name) == null) {
            return false;
        }
        changed();
        return true;
    }

    private boolean trim() {
        boolean any = false;
        while (rules.size() > MAX) {
            Iterator<String> it = rules.keySet().iterator();
            it.next();
            it.remove();
            any = true;
        }
        return any;
    }

    private void changed() {
        mods++;
        save();
    }

    // 写失败时清掉「上次写的内容」，下一次改动照样重写
    private void save() {
        if (writeBlocked) {
            return;
        }
        byte[] bytes = encode();
        if (lastWritten != null && Arrays.equals(lastWritten, bytes)) {
            return;
        }
        lastWritten = bytes;
        io.execute(() -> {
            try {
                IoExecutor.writeAtomic(file, bytes);
            } catch (IOException e) {
                LOGGER.error("structworkshop: cannot write {}: {}; retrying on the next change", file, e.toString());
                main.execute(() -> {
                    if (lastWritten == bytes) {
                        lastWritten = null;
                    }
                });
            }
        });
    }

    byte[] encode() {
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        JsonObject r = new JsonObject();
        rules.forEach((k, v) -> r.add(k, v.toJsonValue()));
        o.add("rules", r);
        for (Map.Entry<String, JsonElement> e : extra.entrySet()) {
            o.add(e.getKey(), e.getValue().deepCopy());
        }
        return (GSON.toJson(o) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    void clear() {
        rules.clear();
        extra = new JsonObject();
        lastWritten = null;
        writeBlocked = false;
    }
}
