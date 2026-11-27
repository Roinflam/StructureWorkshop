package pers.roinflam.structworkshop.library;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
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
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 服务端的分类表（设计 15.2）：自建分类的名字和顺序，存在 {@code config/structworkshop/categories.json}。
 * 自带分类写死在 {@link CategoryKeys#PRESETS}，不进表；每个分类有几个结构不存，现数。
 *
 * <p>内存里的表只在服务端主线程上改；读文件在开服时（当场等它读完）和 {@code /sw reload} 时（排在 IO 线程上，
 * 在之前排队的写入之后读），写文件一律排在 IO 线程上、先写临时文件再原子改名。
 *
 * <p>改表的地方只置「表脏了」的标记，不自己发包、不自己写文件：由 {@link LibraryStore#publish} 统一走到
 * {@code Library.onPublish}，那里先发表、再发结构变动，发完清标记、排队写文件。
 */
public final class CategoryTable {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int FORMAT = 1;
    /** 一次推送里最多带几条改名（同一次发布里一般只有一条）。 */
    public static final int MAX_RENAMES = 16;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * 读文件的结果。broken：读不出来，custom 为空；语法错时文件已经（尽量）改名成 .broken，读盘出错时不动文件。
     * unreadable：这次运行不写文件（坏文件没能改名留底、读盘出错、或者是更新版本写的格式）。
     */
    public record Loaded(List<String> custom, JsonObject extra, boolean missing, boolean broken,
                         boolean unreadable) {
        static Loaded empty() {
            return new Loaded(List.of(), new JsonObject(), true, false, false);
        }
    }

    /** 改名 / 合并：旧键换成了哪个键，推给客户端让它把筛选里的旧键换掉。 */
    public record Renamed(String from, String to) {
    }

    private final List<String> custom = new ArrayList<>();
    /** 文件里本版本不认识的顶层字段，写回时原样带上。 */
    private JsonObject extra = new JsonObject();
    private boolean dirty;
    /** 每改一次表加一，{@code /sw reload} 用它判断读文件期间表有没有被别人改过。 */
    private int mods;
    private final List<Renamed> renamed = new ArrayList<>();
    /** 表满时只在第一次记日志；表不满了再满时再记。 */
    private boolean fullLogged;
    /** 开服时文件存在却读不出、也没能改名留底：这次运行不写文件，免得把它盖掉。 */
    private boolean writeBlocked;
    @Nullable
    private byte[] lastWritten;
    /** 上次推给客户端时「自带分类」开关的值；配置热改后不一样了才重发。 */
    private @Nullable Boolean sentPresets;

    // ---- 读文件（IO 线程或开服时的当前线程） ----

    /**
     * 读 categories.json。没有文件 = 空表；读不出来（语法错、custom 不是字符串数组）时记一行日志，
     * 把坏文件改名成 categories.json.broken（已有就覆盖），按空表继续。数组里不合规的项、重复的项丢掉，
     * 超过 {@link CategoryKeys#MAX_CUSTOM} 个的截掉后面的。
     *
     * <p>读盘出错（文件被别的程序占着、没有权限）不算坏文件：不改名，这次运行不写，免得把一份好文件挪走。
     * format 比 {@link #FORMAT} 大是更新版本写的：custom 还是字符串数组就照读，读不懂也不改名；两种情况都不写回，
     * 免得把新格式降回旧格式。
     */
    public static Loaded read(Path file) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            return Loaded.empty();
        } catch (IOException e) {
            LOGGER.error("structworkshop: cannot read {}: {}; it will not be written this session", file,
                    e.toString());
            return new Loaded(List.of(), new JsonObject(), false, true, true);
        }
        boolean newer = false;
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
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
                if (!e.getKey().equals("format") && !e.getKey().equals("custom")) {
                    extra.add(e.getKey(), e.getValue());
                }
            }
            List<String> out = new ArrayList<>();
            JsonElement arr = obj.get("custom");
            if (arr != null && !arr.isJsonNull()) {
                if (!arr.isJsonArray()) {
                    throw new JsonParseException("custom is not an array");
                }
                Set<String> seen = new LinkedHashSet<>();
                int dropped = 0;
                for (JsonElement el : arr.getAsJsonArray()) {
                    if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
                        throw new JsonParseException("custom contains a non-string item");
                    }
                    String s = el.getAsString();
                    if (!CategoryKeys.isCustom(s) || !seen.add(s)) {
                        dropped++;
                    }
                }
                out.addAll(seen);
                if (out.size() > CategoryKeys.MAX_CUSTOM) {
                    dropped += out.size() - CategoryKeys.MAX_CUSTOM;
                    out = new ArrayList<>(out.subList(0, CategoryKeys.MAX_CUSTOM));
                }
                if (dropped > 0) {
                    LOGGER.warn("structworkshop: dropped {} invalid, duplicate or extra names from {}", dropped,
                            file);
                }
            }
            return new Loaded(List.copyOf(out), extra, false, false, newer);
        } catch (JsonParseException | IllegalStateException e) {
            if (newer) {
                LOGGER.warn("structworkshop: cannot understand {} written by a newer version ({}); categories are "
                        + "rebuilt from the structures and the file is left as it is", file, e.getMessage());
                return new Loaded(List.of(), new JsonObject(), false, true, true);
            }
            LOGGER.warn("structworkshop: {} is broken ({}), renamed to {}.broken; categories are rebuilt from "
                    + "the structures", file, e.getMessage(), file.getFileName());
            return new Loaded(List.of(), new JsonObject(), false, true, !moveBroken(file));
        }
    }

    /** 坏文件改名留底；返回是否改成了（或者文件已经不在了）。 */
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

    // ---- 换上读到的内容（主线程） ----

    /** 开服：换上读到的表。坏文件没能改名留底时，这次运行不写文件。 */
    public void load(Loaded l) {
        custom.clear();
        custom.addAll(l.custom());
        extra = l.extra().deepCopy();
        writeBlocked = l.unreadable();
        if (writeBlocked) {
            LOGGER.error("structworkshop: categories.json will not be written this session; fix or remove the "
                    + "file and run /sw reload");
        }
        dirty = false;
        renamed.clear();
        lastWritten = null;
        sentPresets = null;
        mods++;
    }

    /**
     * {@code /sw reload}：换上重读的内容。读文件期间表被改过（{@code modsAtRead} 对不上）就不换——那次改动
     * 已经排在读之后写进文件，内存里的才是最新的。文件坏了保留内存里的表、标脏，好让文件按内存重写；
     * 文件被删了按空表算，对账会把结构在用的补回来。表的内容没变就什么都不做：不重写文件（手写的注释、排版留着），
     * 也不给订阅者重发。
     *
     * @return 读到的内容换上了（或者本来就一样）；false 表示读文件期间表被改过、手改的内容没有生效
     */
    public boolean reloaded(Loaded l, int modsAtRead) {
        if (mods != modsAtRead) {
            LOGGER.info("structworkshop: category list changed while reloading categories.json; kept the "
                    + "in-memory list");
            return false;
        }
        if (l.broken()) {
            writeBlocked = l.unreadable();
            dirty = true;
            lastWritten = null;
            return true;
        }
        writeBlocked = l.unreadable();
        extra = l.extra().deepCopy();
        if (!custom.equals(l.custom())) {
            custom.clear();
            custom.addAll(l.custom());
            lastWritten = null;
            changed();
        }
        return true;
    }

    // ---- 查询 ----

    public List<String> custom() {
        return Collections.unmodifiableList(custom);
    }

    public int size() {
        return custom.size();
    }

    public boolean full() {
        return custom.size() >= CategoryKeys.MAX_CUSTOM;
    }

    public boolean contains(String key) {
        return custom.contains(key);
    }

    /** 表里和 name 同名（不分大小写）、但不是 except 的那一个；没有返回 null。 */
    public @Nullable String findSame(String name, @Nullable String except) {
        for (String k : custom) {
            if (CategoryKeys.same(k, name) && !k.equals(except)) {
                return k;
            }
        }
        return null;
    }

    public int mods() {
        return mods;
    }

    public boolean dirty() {
        return dirty;
    }

    public List<Renamed> renamed() {
        return List.copyOf(renamed);
    }

    // ---- 改表（主线程） ----

    private void changed() {
        dirty = true;
        mods++;
        if (custom.size() < CategoryKeys.MAX_CUSTOM) {
            fullLogged = false;
        }
    }

    /** 标脏但内容没变（配置热改后要重发）。 */
    public void markDirty() {
        dirty = true;
    }

    /**
     * 自带分类开关变了才标脏（配置热改用）。开服以来一份表都没发过时不知道客户端手里是什么，按变了算，
     * 多发一次没有坏处。
     */
    public void presetsMaybeChanged(boolean presets) {
        if (sentPresets == null || sentPresets != presets) {
            dirty = true;
        }
    }

    /** 记下这次发给某个客户端的表里「自带分类」开关的值（订阅时单发的那份也算）。 */
    void presetsSent(boolean presets) {
        sentPresets = presets;
    }

    public void add(String name) {
        custom.add(name);
        changed();
    }

    public void remove(String key) {
        if (custom.remove(key)) {
            changed();
        }
    }

    /** 原位换名。 */
    public void replace(String from, String to) {
        int i = custom.indexOf(from);
        if (i >= 0) {
            custom.set(i, to);
            changed();
        }
    }

    /** 把 key 挪到 before 前面；before 为空或找不到就挪到最后。 */
    public void move(String key, String before) {
        int from = custom.indexOf(key);
        if (from < 0 || key.equals(before)) {
            return;
        }
        List<String> next = new ArrayList<>(custom);
        next.remove(from);
        int at = before.isEmpty() ? -1 : next.indexOf(before);
        next.add(at < 0 ? next.size() : at, key);
        if (!next.equals(custom)) {
            custom.clear();
            custom.addAll(next);
            changed();
        }
    }

    /**
     * 记一条改名，并标脏：改名记录只能跟着表推出去，表本身没变（把表外的旧名字并进已有分类）也要推一次。
     */
    public void noteRenamed(String from, String to) {
        dirty = true;
        if (renamed.size() < MAX_RENAMES) {
            renamed.add(new Renamed(from, to));
        } else {
            LOGGER.debug("structworkshop: too many category renames in one push, {} -> {} not sent", from, to);
        }
    }

    /**
     * 对账（设计 15.2）：结构用到、表里没有的合规自建名，按中文排序补到表尾。不合规的名字不进表；
     * 表满了不补，只在第一次满时记日志。
     */
    public void reconcile(Collection<StructureEntry> entries) {
        Set<String> want = new LinkedHashSet<>();
        for (StructureEntry e : entries) {
            String k = e.meta().category();
            if (CategoryKeys.isCustom(k) && !custom.contains(k)) {
                want.add(k);
            }
        }
        if (want.isEmpty()) {
            return;
        }
        List<String> add = new ArrayList<>(want);
        Collator c = Collator.getInstance(Locale.CHINA);
        add.sort((a, b) -> {
            int r = c.compare(a, b);
            return r != 0 ? r : a.compareTo(b);
        });
        int room = CategoryKeys.MAX_CUSTOM - custom.size();
        if (room < add.size()) {
            if (!fullLogged) {
                LOGGER.warn("structworkshop: category list is full ({}), {} names in use are not added",
                        CategoryKeys.MAX_CUSTOM, add.size() - Math.max(0, room));
                fullLogged = true;
            }
            add = add.subList(0, Math.max(0, room));
        }
        if (!add.isEmpty()) {
            custom.addAll(add);
            changed();
        }
    }

    // ---- 发出去之后（主线程） ----

    /**
     * 表已经推出去了：清标记和改名记录，排队写文件（内容和上次写的一样就不写）。写失败时回主线程清掉
     * 「上次写的内容」并标脏，下一次发布照样重写，不会因为内容没变就一直不写、重启后丢掉新建的分类和顺序。
     */
    void sent(boolean presets, IoExecutor io, java.util.concurrent.Executor main, Path file) {
        dirty = false;
        renamed.clear();
        sentPresets = presets;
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
                LOGGER.error("structworkshop: cannot write {}: {}; retrying on the next change", file,
                        e.toString());
                main.execute(() -> {
                    // 之后又排了别的写入时由那一次写，这里不用再管
                    if (lastWritten == bytes) {
                        lastWritten = null;
                        dirty = true;
                    }
                });
            }
        });
    }

    byte[] encode() {
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        JsonArray a = new JsonArray();
        custom.forEach(a::add);
        o.add("custom", a);
        for (Map.Entry<String, JsonElement> e : extra.entrySet()) {
            o.add(e.getKey(), e.getValue().deepCopy());
        }
        return (GSON.toJson(o) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    /** 关服：清空内存。 */
    void clear() {
        custom.clear();
        extra = new JsonObject();
        dirty = false;
        renamed.clear();
        lastWritten = null;
        sentPresets = null;
        writeBlocked = false;
        fullLogged = false;
    }
}
