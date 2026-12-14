package pers.roinflam.structworkshop.library;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwServer;

// 管的是原版只许 OP 设数据的那几类：命令方块矿车、falling_block、刷怪笼（方块和矿车）、试炼刷怪笼、
// 告示牌、讲台（载入时以 2 级权限解析文字里的 nbt / selector / score，告示牌还能带点击命令）。
public final class CommandStrip {
    // 后两个是 1.11～1.12 和更早的叫法，导入时一般已经被 DataFixer 改掉，留着防没改到的
    private static final Set<String> COMMAND_MINECARTS = Set.of("minecraft:command_block_minecart",
            "minecraft:commandblock_minecart", "minecraft:minecartcommandblock");
    private static final Set<String> COMMAND_BLOCKS = Set.of("minecraft:command_block",
            "minecraft:chain_command_block", "minecraft:repeating_command_block");
    private static final Set<String> FALLING_BLOCKS = Set.of("minecraft:falling_block", "minecraft:fallingsand");
    private static final String TEXT_DISPLAY = "minecraft:text_display";
    private static final Set<String> SIGNS = Set.of("minecraft:sign", "minecraft:hanging_sign");
    private static final Set<String> RESOLVED_KEYS = Set.of("nbt", "selector", "score");
    private static final int MAX_DEPTH = 16;

    private CommandStrip() {
    }

    // 配置还没载入时按开着算
    public static boolean enabled() {
        try {
            return SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    static String entityId(CompoundTag nbt) {
        ResourceLocation id = ResourceLocation.tryParse(nbt.getString("id").toLowerCase(Locale.ROOT));
        return id == null ? "" : id.toString();
    }

    public static boolean isCommandBlockId(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name.toLowerCase(Locale.ROOT));
        return id != null && COMMAND_BLOCKS.contains(id.toString());
    }

    // 嵌套太深的也当要丢，免得清理时一层层递归下去
    public static boolean isCommandEntity(CompoundTag nbt) {
        return isCommandEntity(nbt, 0);
    }

    private static boolean isCommandEntity(CompoundTag nbt, int depth) {
        if (depth > MAX_DEPTH) {
            return true;
        }
        String id = entityId(nbt);
        if (COMMAND_MINECARTS.contains(id)) {
            return true;
        }
        if (FALLING_BLOCKS.contains(id) && isCommandBlockId(nbt.getCompound("BlockState").getString("Name"))) {
            return true;
        }
        ListTag riders = nbt.getList("Passengers", Tag.TAG_COMPOUND);
        for (int i = 0; i < riders.size(); i++) {
            if (isCommandEntity(riders.getCompound(i), depth + 1)) {
                return true;
            }
        }
        return false;
    }

    // 先用 isCommandEntity 筛过再调
    public static void cleanEntity(CompoundTag nbt) {
        cleanEntity(nbt, 0);
    }

    private static void cleanEntity(CompoundTag nbt, int depth) {
        cleanSpawner(nbt, depth);
        String id = entityId(nbt);
        if (FALLING_BLOCKS.contains(id) && nbt.contains("TileEntityData", Tag.TAG_COMPOUND)) {
            cleanBlockEntity(nbt.getCompound("TileEntityData"), depth + 1);
        }
        if (TEXT_DISPLAY.equals(id) && nbt.contains("text", Tag.TAG_STRING)) {
            nbt.putString("text", cleanText(nbt.getString("text"), null));
        }
        ListTag riders = nbt.getList("Passengers", Tag.TAG_COMPOUND);
        for (int i = 0; i < riders.size(); i++) {
            cleanEntity(riders.getCompound(i), depth + 1);
        }
    }

    public static void cleanBlockEntity(CompoundTag be) {
        cleanBlockEntity(be, 0);
    }

    private static void cleanBlockEntity(CompoundTag be, int depth) {
        cleanSign(be);
        cleanSpawner(be, depth);
        if (be.contains("Book", Tag.TAG_COMPOUND)) {
            cleanBook(be.getCompound("Book"));
        }
    }

    // 去掉 SpawnData 后原版会从 SpawnPotentials 里另挑，都没有就是空笼
    private static void cleanSpawner(CompoundTag tag, int depth) {
        cleanSpawnData(tag, "SpawnData", depth);
        cleanPotentials(tag, "SpawnPotentials", depth);
        // 试炼刷怪笼：两套配置各一份刷怪表，加上已经挑好的下一只（小写键）
        cleanSpawnData(tag, "spawn_data", depth);
        for (String config : new String[]{"normal_config", "ominous_config"}) {
            if (tag.contains(config, Tag.TAG_COMPOUND)) {
                cleanPotentials(tag.getCompound(config), "spawn_potentials", depth);
            }
        }
    }

    private static void cleanSpawnData(CompoundTag tag, String key, int depth) {
        if (tag.contains(key, Tag.TAG_COMPOUND)) {
            CompoundTag data = tag.getCompound(key);
            if (data.contains("entity", Tag.TAG_COMPOUND)) {
                CompoundTag e = data.getCompound("entity");
                if (isCommandEntity(e, depth + 1)) {
                    tag.remove(key);
                } else {
                    cleanEntity(e, depth + 1);
                }
            }
        }
    }

    private static void cleanPotentials(CompoundTag tag, String key, int depth) {
        if (tag.contains(key, Tag.TAG_LIST)) {
            ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
            for (int i = list.size() - 1; i >= 0; i--) {
                CompoundTag data = list.getCompound(i).getCompound("data");
                if (data.contains("entity", Tag.TAG_COMPOUND)) {
                    CompoundTag e = data.getCompound("entity");
                    if (isCommandEntity(e, depth + 1)) {
                        list.remove(i);
                    } else {
                        cleanEntity(e, depth + 1);
                    }
                }
            }
        }
    }

    // 解析不了的页照原版的做法当纯文字。1.20.5 起书页在 components 的 written_book_content 里，
    // 旧的 tag.pages 写法（没经过 DataFixer 的数据）也要管。
    private static void cleanBook(CompoundTag stack) {
        ResourceLocation id = ResourceLocation.tryParse(stack.getString("id").toLowerCase(Locale.ROOT));
        if (id == null || !id.toString().equals("minecraft:written_book")) {
            return;
        }
        CompoundTag content = stack.getCompound("components").getCompound("minecraft:written_book_content");
        if (content.contains("pages", Tag.TAG_LIST)) {
            ListTag pages = (ListTag) content.get("pages");
            for (int i = 0; i < pages.size(); i++) {
                if (pages.get(i) instanceof StringTag page) {
                    pages.set(i, StringTag.valueOf(cleanText(page.getAsString(), page.getAsString())));
                } else if (pages.get(i) instanceof CompoundTag page) {
                    for (String k : new String[]{"raw", "filtered"}) {
                        if (page.contains(k, Tag.TAG_STRING)) {
                            String text = page.getString(k);
                            page.putString(k, cleanText(text, text));
                        }
                    }
                }
            }
        }
        if (!stack.contains("tag", Tag.TAG_COMPOUND)) {
            return;
        }
        CompoundTag tag = stack.getCompound("tag");
        ListTag pages = tag.getList("pages", Tag.TAG_STRING);
        for (int i = 0; i < pages.size(); i++) {
            pages.set(i, StringTag.valueOf(cleanText(pages.getString(i), pages.getString(i))));
        }
        if (tag.contains("filtered_pages", Tag.TAG_COMPOUND)) {
            CompoundTag filtered = tag.getCompound("filtered_pages");
            for (String k : filtered.getAllKeys()) {
                if (filtered.contains(k, Tag.TAG_STRING)) {
                    String page = filtered.getString(k);
                    filtered.putString(k, cleanText(page, page));
                }
            }
        }
    }

    // 点击事件去掉（点一下就以告示牌身份跑命令）；含 nbt / selector / score 的整行换成纯文字，因为载入时会以 2 级权限解析。
    // 新旧两种存法都管（front_text / back_text 和 1.20 以前的 Text1～4）。
    static void cleanSign(CompoundTag be) {
        for (String side : new String[]{"front_text", "back_text"}) {
            if (be.contains(side, Tag.TAG_COMPOUND)) {
                CompoundTag text = be.getCompound(side);
                for (String key : new String[]{"messages", "filtered_messages"}) {
                    ListTag lines = text.getList(key, Tag.TAG_STRING);
                    for (int i = 0; i < lines.size(); i++) {
                        lines.set(i, StringTag.valueOf(cleanText(lines.getString(i), null)));
                    }
                }
            }
        }
        // Text1～4 是 1.20 以前原版告示牌的存法，别的方块实体可能拿同名键存普通字符串，只认原版告示牌
        String id = be.getString("id");
        for (int i = 1; i <= 4 && (id.isEmpty() || SIGNS.contains(id)); i++) {
            String key = "Text" + i;
            if (be.contains(key, Tag.TAG_STRING)) {
                be.putString(key, cleanText(be.getString(key), null));
            }
        }
    }

    // 用宽松解析：严格解析能读的它都能读，输出一律是规范化的严格 JSON，原版不管用哪种解析读回来都一样
    static String cleanText(String json, String fallback) {
        HolderLookup.Provider registries = registries();
        Component c;
        try {
            c = Component.Serializer.fromJsonLenient(json, registries);
        } catch (RuntimeException | StackOverflowError e) {
            c = null;
        }
        if (c == null) {
            return Component.Serializer.toJson(Component.literal(fallback == null ? "" : fallback), registries);
        }
        JsonElement tree;
        try {
            tree = JsonParser.parseString(Component.Serializer.toJson(c, registries));
            if (resolvesOnLoad(tree)) {
                return Component.Serializer.toJson(Component.literal(c.getString()), registries);
            }
        } catch (RuntimeException | StackOverflowError e) {
            return Component.Serializer.toJson(Component.literal(fallback == null ? "" : fallback), registries);
        }
        dropClicks(tree);
        return tree.toString();
    }

    // 悬停显示物品这类文字要注册表才读得出；服务器没起来时（导入测试等）用空的，读不出的整段按纯文字兜底
    private static HolderLookup.Provider registries() {
        MinecraftServer server = SwServer.get();
        return server != null ? server.registryAccess() : RegistryAccess.EMPTY;
    }

    private static boolean resolvesOnLoad(JsonElement e) {
        if (e instanceof JsonObject o) {
            for (Map.Entry<String, JsonElement> kv : o.entrySet()) {
                if (RESOLVED_KEYS.contains(kv.getKey()) || resolvesOnLoad(kv.getValue())) {
                    return true;
                }
            }
        } else if (e instanceof JsonArray a) {
            for (JsonElement x : a) {
                if (resolvesOnLoad(x)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void dropClicks(JsonElement e) {
        if (e instanceof JsonObject o) {
            o.remove("clickEvent");
            for (Map.Entry<String, JsonElement> kv : o.entrySet()) {
                dropClicks(kv.getValue());
            }
        } else if (e instanceof JsonArray a) {
            for (JsonElement x : a) {
                dropClicks(x);
            }
        }
    }
}
