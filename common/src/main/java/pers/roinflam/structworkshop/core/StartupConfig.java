package pers.roinflam.structworkshop.core;

import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import pers.roinflam.structworkshop.platform.Platform;
import org.slf4j.Logger;

// 物品注册在普通配置加载之前，所以单放一个文件、模组构造时自己读；读不到、写坏了一律按默认值走，不能让开服失败。
// 不带 TOML 库（Fabric Loader 没有），按行读，结果同以前用 night-config 读的：整份读不懂按默认值，键只认顶层，值只认 true / false（含内容是它们的字符串）。
public final class StartupConfig {
    public static final String FILE_NAME = SwIds.MODID + "-startup.toml";
    public static final String KEY = "registerWandItem";
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String DEFAULT_TEXT = """
            # Structure Workshop startup options. Read once when the game starts; changes need a restart.

            # Register the selection wand item (structworkshop:selection_wand).
            # Set to false on a server so that players without Structure Workshop can join: item registries are synced
            # on login and a client missing the item is refused. /sw wand then hands out a marked blaze rod instead,
            # and wand clicks are handled on the server. Existing selection wand items disappear on a side set to false.
            registerWandItem = true
            """;

    private static final Pattern BARE_KEY = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern NUMBER = Pattern.compile(
            "[+-]?(?:\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d[\\d_]*)?|inf|nan)"
                    + "|0x[0-9A-Fa-f_]+|0o[0-7_]+|0b[01_]+");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}(?:[Tt ][0-9:.+\\-Zz]+)?|\\d{2}:\\d{2}:\\d{2}[0-9.]*");

    private static boolean registerWandItem = true;
    private static boolean loaded;

    private StartupConfig() {
    }

    public static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file;
        try {
            file = Platform.get().configDir().resolve(FILE_NAME);
        } catch (RuntimeException e) {
            LOGGER.warn("config directory unavailable, startup options use defaults", e);
            return;
        }
        if (!Files.exists(file)) {
            try {
                Files.writeString(file, DEFAULT_TEXT, StandardCharsets.UTF_8);
            } catch (Exception e) {
                LOGGER.warn("could not write {}, using defaults", file, e);
            }
            return;
        }
        try {
            registerWandItem = readRegisterWandItem(Files.readString(file, StandardCharsets.UTF_8));
        } catch (Exception e) {
            LOGGER.warn("{} is unreadable, using defaults: {}", file, e.toString());
        }
        LOGGER.info("startup options: registerWandItem={}", registerWandItem);
    }

    public static boolean registerWandItem() {
        load();
        return registerWandItem;
    }

    public static boolean fileValue() {
        try {
            Path file = Platform.get().configDir().resolve(FILE_NAME);
            if (Files.exists(file)) {
                return readRegisterWandItem(Files.readString(file, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            LOGGER.warn("{} is unreadable: {}", FILE_NAME, e.toString());
        }
        return registerWandItem();
    }

    public static void write(boolean value) {
        Path file = Platform.get().configDir().resolve(FILE_NAME);
        try {
            String text = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
            Files.writeString(file, withRegisterWandItem(text, value), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("could not write {}", file, e);
        }
    }

    public static String withRegisterWandItem(String text, boolean value) {
        String fresh = DEFAULT_TEXT.replace(KEY + " = true", KEY + " = " + value);
        if (text == null || text.isBlank()) {
            return fresh;
        }
        try {
            parseTopLevel(text, KEY);
            String out = replaceKey(text, value);
            return readRegisterWandItem(out) == value ? out : fresh;
        } catch (IllegalArgumentException e) {
            return fresh;
        }
    }

    private static String replaceKey(String text, boolean value) {
        String eol = text.contains("\r\n") ? "\r\n" : "\n";
        List<String> lines = new ArrayList<>(Arrays.asList(text.split("\r?\n", -1)));
        int insertAt = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = stripComment(lines.get(i)).trim();
            if (line.startsWith("[")) {
                insertAt = i;
                break;
            }
            int eq = indexOutsideQuotes(line, '=');
            if (eq < 0 || !unquoteKey(line.substring(0, eq).trim(), i).equals(KEY)) {
                continue;
            }
            String raw = lines.get(i);
            int hash = indexOutsideQuotes(raw, '#');
            String comment = hash < 0 ? "" : " " + raw.substring(hash);
            lines.set(i, KEY + " = " + value + comment);
            return String.join(eol, lines);
        }
        String entry = KEY + " = " + value;
        if (insertAt < 0) {
            if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
                lines.add(lines.size() - 1, entry);
            } else {
                lines.add(entry);
            }
        } else {
            lines.add(insertAt, "");
            lines.add(insertAt, entry);
        }
        return String.join(eol, lines);
    }

    /** 从文件内容取 registerWandItem。整份读不懂时抛 IllegalArgumentException，调用方按默认值 true 处理。 */
    public static boolean readRegisterWandItem(String text) {
        Object v = parseTopLevel(text, KEY);
        if (v == null) {
            return true;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        String s = v.toString().trim().toLowerCase(Locale.ROOT);
        if (s.equals("true") || s.equals("false")) {
            return Boolean.parseBoolean(s);
        }
        LOGGER.warn("{} = {} is not true/false, using true", KEY, v);
        return true;
    }

    private static Object parseTopLevel(String text, String key) {
        if (!text.isEmpty() && text.charAt(0) == (char) 0xFEFF) {
            text = text.substring(1);
        }
        String[] lines = text.split("\r?\n", -1);
        Set<String> seen = new HashSet<>();
        String table = "";
        Object found = null;
        for (int i = 0; i < lines.length; i++) {
            String line = stripComment(lines[i]).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[")) {
                boolean array = line.startsWith("[[");
                if (!line.endsWith(array ? "]]" : "]")) {
                    throw bad(i, "bad table header");
                }
                String name = line.substring(array ? 2 : 1, line.length() - (array ? 2 : 1)).trim();
                if (name.isEmpty()) {
                    throw bad(i, "empty table name");
                }
                table = "[" + name + "]";
                if (!array && !seen.add(table)) {
                    throw bad(i, "duplicate table " + name);
                }
                continue;
            }
            int eq = indexOutsideQuotes(line, '=');
            if (eq < 0) {
                throw bad(i, "expected key = value");
            }
            String k = unquoteKey(line.substring(0, eq).trim(), i);
            String raw = line.substring(eq + 1).trim();
            while (unclosed(raw)) {
                if (++i >= lines.length) {
                    throw bad(i - 1, "unterminated value");
                }
                raw = raw + "\n" + stripComment(lines[i]).trim();
            }
            Object value = value(raw, i);
            if (!seen.add(table + "\n" + k)) {
                throw bad(i, "duplicate key " + k);
            }
            if (table.isEmpty() && k.equals(key)) {
                found = value;
            }
        }
        return found;
    }

    private static Object value(String raw, int line) {
        if (raw.isEmpty()) {
            throw bad(line, "missing value");
        }
        if (raw.equals("true") || raw.equals("false")) {
            return Boolean.parseBoolean(raw);
        }
        char c = raw.charAt(0);
        // 只认单行字符串；三引号的多行字符串这个文件用不上，当写坏处理
        if (c == '"' || c == '\'') {
            if (raw.length() < 2 || closingQuote(raw, c, 1) != raw.length() - 1) {
                throw bad(line, "bad string");
            }
            String body = raw.substring(1, raw.length() - 1);
            return c == '"' ? body.replace("\\\"", "\"").replace("\\\\", "\\") : body;
        }
        if (c == '[' || c == '{') {
            return raw;
        }
        if (NUMBER.matcher(raw).matches() || DATE.matcher(raw).matches()) {
            return raw;
        }
        throw bad(line, "bad value " + raw);
    }

    private static String unquoteKey(String k, int line) {
        if (k.length() >= 2 && (k.charAt(0) == '"' || k.charAt(0) == '\'') && k.charAt(k.length() - 1) == k.charAt(0)) {
            return k.substring(1, k.length() - 1);
        }
        for (String part : k.split("\\.", -1)) {
            if (!BARE_KEY.matcher(part.trim()).matches()) {
                throw bad(line, "bad key " + k);
            }
        }
        return k;
    }

    private static int closingQuote(String s, char quote, int from) {
        for (int i = from; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && quote == '"') {
                i++;
            } else if (ch == quote) {
                return i;
            }
        }
        return -1;
    }

    private static boolean unclosed(String raw) {
        if (raw.isEmpty() || (raw.charAt(0) != '[' && raw.charAt(0) != '{')) {
            return false;
        }
        int depth = 0;
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '"' || ch == '\'') {
                int end = closingQuote(raw, ch, i + 1);
                if (end < 0) {
                    return true;
                }
                i = end;
            } else if (ch == '[' || ch == '{') {
                depth++;
            } else if (ch == ']' || ch == '}') {
                depth--;
            }
        }
        return depth > 0;
    }

    private static String stripComment(String line) {
        int at = indexOutsideQuotes(line, '#');
        return at < 0 ? line : line.substring(0, at);
    }

    private static int indexOutsideQuotes(String s, char target) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch == '\'') {
                int end = closingQuote(s, ch, i + 1);
                if (end < 0) {
                    return -1;
                }
                i = end;
            } else if (ch == target) {
                return i;
            }
        }
        return -1;
    }

    private static IllegalArgumentException bad(int line, String what) {
        return new IllegalArgumentException(FILE_NAME + " line " + (line + 1) + ": " + what);
    }
}
