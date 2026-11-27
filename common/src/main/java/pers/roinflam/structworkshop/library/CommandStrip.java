package pers.roinflam.structworkshop.library;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.SwConfig;

/**
 * stripCommandBlocks 开着时，抓取和导入对实体、方块实体数据做的清理。
 * 管的是原版只许 OP 设数据的那几类：命令方块矿车、falling_block、刷怪笼（方块和矿车），
 * 告示牌、讲台（载入时以 2 级权限解析文字里的 nbt / selector / score，告示牌还能带点击命令）。
 */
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

    /** stripCommandBlocks 的当前值；配置还没载入时按开着算。 */
    public static boolean enabled() {
        try {
            return SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /** 实体 NBT 的 id，转小写、补全命名空间后再比；认不出返回空串。 */
    static String entityId(CompoundTag nbt) {
        ResourceLocation id = ResourceLocation.tryParse(nbt.getString("id").toLowerCase(Locale.ROOT));
        return id == null ? "" : id.toString();
    }

    public static boolean isCommandBlockId(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name.toLowerCase(Locale.ROOT));
        return id != null && COMMAND_BLOCKS.contains(id.toString());
    }

    /**
     * 要整个丢掉的实体：命令方块矿车、方块是命令方块的 falling_block，或者乘客里（逐层）有这两样的。
     * 嵌套太深的也当要丢，免得清理时一层层递归下去。
     */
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

    /**
     * 留下的实体再清一遍（原地改）：刷怪笼矿车的刷怪数据、falling_block 带的方块实体数据、
     * 文字展示实体的文字（载入时同样以 2 级权限解析），乘客逐层。先用 {@link #isCommandEntity} 筛过再调。
     */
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

    /** 方块实体数据（原地改）：告示牌文字、刷怪笼的刷怪数据、讲台上成书的页面。 */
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

    /**
     * 刷怪笼（方块和矿车同一套键）：SpawnData 里的实体要丢就整个去掉 SpawnData，
     * SpawnPotentials 里要丢的那几项删掉，留下的逐层清理。去掉 SpawnData 后原版会从 SpawnPotentials 里另挑，都没有就是空笼。
     */
    private static void cleanSpawner(CompoundTag tag, int depth) {
        if (tag.contains("SpawnData", Tag.TAG_COMPOUND)) {
            CompoundTag data = tag.getCompound("SpawnData");
            if (data.contains("entity", Tag.TAG_COMPOUND)) {
                CompoundTag e = data.getCompound("entity");
                if (isCommandEntity(e, depth + 1)) {
                    tag.remove("SpawnData");
                } else {
                    cleanEntity(e, depth + 1);
                }
            }
        }
        if (tag.contains("SpawnPotentials", Tag.TAG_LIST)) {
            ListTag list = tag.getList("SpawnPotentials", Tag.TAG_COMPOUND);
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

    /** 讲台载入成书时以 2 级权限解析页面，和告示牌一样处理；解析不了的页照原版的做法当纯文字。 */
    private static void cleanBook(CompoundTag stack) {
        ResourceLocation id = ResourceLocation.tryParse(stack.getString("id").toLowerCase(Locale.ROOT));
        if (id == null || !id.toString().equals("minecraft:written_book") || !stack.contains("tag", Tag.TAG_COMPOUND)) {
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

    /**
     * 告示牌每行重新解析、规范化：点击事件去掉（点一下就以告示牌身份跑命令），
     * 含 nbt / selector / score 的整行换成纯文字（载入时会以 2 级权限解析），解析不了的换成空行。
     * 新旧两种存法都管（front_text / back_text 和 1.20 以前的 Text1～4）。原地改。
     */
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

    /**
     * 一段文字组件 JSON 的安全版本。用宽松解析：严格解析能读的它都能读，输出一律是规范化的严格 JSON，
     * 原版不管用哪种解析读回来都一样。解析不了时返回 fallback 的纯文字（null 就是空行）。
     */
    static String cleanText(String json, String fallback) {
        Component c;
        try {
            c = Component.Serializer.fromJsonLenient(json);
        } catch (RuntimeException | StackOverflowError e) {
            c = null;
        }
        if (c == null) {
            return Component.Serializer.toJson(Component.literal(fallback == null ? "" : fallback));
        }
        JsonElement tree;
        try {
            tree = Component.Serializer.toJsonTree(c);
            if (resolvesOnLoad(tree)) {
                return Component.Serializer.toJson(Component.literal(c.getString()));
            }
        } catch (RuntimeException | StackOverflowError e) {
            return Component.Serializer.toJson(Component.literal(fallback == null ? "" : fallback));
        }
        dropClicks(tree);
        return tree.toString();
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
