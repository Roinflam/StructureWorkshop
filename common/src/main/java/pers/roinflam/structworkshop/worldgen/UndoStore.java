package pers.roinflam.structworkshop.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 撤销快照：{@code <world>/structworkshop/undo/<玩家UUID>/<n>.swt + <n>.after.swt + <n>.json}，n 递增，重启后还能撤。
 * 撤销进行中的那份挪在 claimed/ 下，旁边的 {@code <n>.progress} 记着已经开始写到第几个区块。
 * <p>
 * 所有读写都在单线程 IO 执行器上（先写 .tmp 再原子移动，一对文件先 .swt 后 .json），编号也在那条线程上分配，
 * 存、读、删天然按提交顺序串行。每人只留 placement.undoPerPlayer 份，多出来的删最旧的。
 * 主线程只负责记下方块（PlaceJob 的切片），序列化和落盘都不在主线程。
 */
public final class UndoStore {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Path root;

    public UndoStore(Path root) {
        this.root = root;
    }

    /**
     * 一份快照的说明：region 是记下来的范围（快照的原点和尺寸），placed 是当时放下的结构包围盒，
     * entities 是当时生成的实体（含乘客），撤销时移除。
     * residual 表示这是上一次撤销跳过的那些格：after 记的是跳过时的样子，再撤销时先把现有方块打掉（东西掉在原地）再还原。
     * fingerprints 是放下时每个实体的物品、乘客等（SNBT，见 {@link UndoEntities}），撤销时对不上的不收；
     * 旧记录没有这一项，为 null。
     */
    public record Record(int n, ResourceKey<Level> dim, BoundingBox region, BoundingBox placed, List<UUID> entities,
                         boolean residual, @Nullable Map<UUID, String> fingerprints, int format) {
        public Record(int n, ResourceKey<Level> dim, BoundingBox region, BoundingBox placed, List<UUID> entities) {
            this(n, dim, region, placed, entities, false, null, FORMAT);
        }

        public Record(int n, ResourceKey<Level> dim, BoundingBox region, BoundingBox placed, List<UUID> entities,
                      boolean residual) {
            this(n, dim, region, placed, entities, residual, null, FORMAT);
        }

        public Record(int n, ResourceKey<Level> dim, BoundingBox region, BoundingBox placed, List<UUID> entities,
                      boolean residual, @Nullable Map<UUID, String> fingerprints) {
            this(n, dim, region, placed, entities, residual, fingerprints, FORMAT);
        }
    }

    /**
     * 记录格式。2 起每格「只被边缘形状更新改过」的标记在放置时当场记下（kept）。
     * 更早的记录（json 里没有 format，或者没有 .after.swt）分不清哪些格的原物一直在原地，照着写回会刷物品，一律不撤。
     */
    public static final int FORMAT = 2;

    /**
     * snapshot 是放置前的样子（只有放置改过的格，别的是空位）；after 是放置刚做完时这些格的样子，
     * 撤销时现状和它对不上的格就不动。kept 是只被边缘形状更新改过样子的格（按 region 的线性下标），撤销只改回状态。
     */
    public record Loaded(Record record, SwTemplate snapshot, @Nullable SwTemplate after, BitSet kept,
                         boolean otherGameVersion) {
        public Loaded(Record record, SwTemplate snapshot, @Nullable SwTemplate after, BitSet kept) {
            this(record, snapshot, after, kept, false);
        }

        public Loaded(Record record, SwTemplate snapshot, @Nullable SwTemplate after) {
            this(record, snapshot, after, new BitSet());
        }

        /** 旧版本写的记录、别的游戏版本写的记录：不能撤（DataFixer 升级过的方块数据和世界里的对不上，比对会大面积误判）。 */
        public boolean legacy() {
            return record.format() < FORMAT || after == null || otherGameVersion;
        }
    }

    /** 撤销停在半路时还没开始写的那部分。 */
    record Rest(SwTemplate.Builder snapshot, SwTemplate.Builder after, BitSet kept) {
    }

    private Path dir(UUID player) {
        return root.resolve(player.toString());
    }

    /** 领走、还没用完的那份放这里，列编号时看不见，所以同一份不会被领两次。 */
    private static Path claimedDir(Path d) {
        return d.resolve("claimed");
    }

    /** 存一份（异步）：快照在 IO 线程上拼好、序列化、落盘，再按上限删旧的。 */
    public void save(UUID player, SwTemplate.Builder snapshot, SwTemplate.Builder after, BitSet kept, Record rec) {
        WgExecutors.io().execute(() -> {
            try {
                writeRecord(dir(player), snapshot, after, kept, rec);
            } catch (IOException | RuntimeException e) {
                LOGGER.error("structworkshop: could not save undo snapshot for {}", player, e);
            }
        });
    }

    private static void writeRecord(Path d, SwTemplate.Builder snapshot, SwTemplate.Builder after, BitSet kept,
                                    Record rec) throws IOException {
        Files.createDirectories(d);
        int n = maxIndex(d) + 1;
        write(d.resolve(n + ".swt"), SwTemplateIO.write(snapshot.build()).gzip());
        write(d.resolve(n + ".after.swt"), SwTemplateIO.write(after.build()).gzip());
        // .json 最后写：有它才算一份完整的快照
        write(d.resolve(n + ".json"), toJson(rec, kept).toString().getBytes(StandardCharsets.UTF_8));
        prune(d, Math.max(0, WgSettings.undoPerPlayer()));
    }

    /**
     * 撤销写到一半停了（出错、关服）：从 chunks 的第 from 个区块起还没动过，这部分另存成一份新的，下次接着撤。
     * 已经开始写的区块不能再放进去：那里的格已经还原过，再撤一遍会被当成「放置后有人动过」，进剩余快照后打掉重写，又能刷。
     */
    public void keepRest(UUID player, Loaded l, int from) {
        WgExecutors.io().execute(() -> {
            try {
                saveRest(dir(player), l, from);
            } catch (IOException | RuntimeException e) {
                LOGGER.error("structworkshop: could not keep the rest of an interrupted undo for {}", player, e);
            }
        });
    }

    private static void saveRest(Path d, Loaded l, int from) throws IOException {
        Rest rest = rest(l, from);
        if (rest == null) {
            return;
        }
        Record r = l.record();
        writeRecord(d, rest.snapshot(), rest.after(), rest.kept(), new Record(0, r.dim(), r.region(), r.placed(),
                List.of(), r.residual(), Map.of(), FORMAT));
    }

    /** chunks 里第 from 个起的区块里的格（快照、放置后的样子、kept 一起），一格都没有返回 null。 */
    @Nullable
    static Rest rest(Loaded l, int from) {
        BoundingBox r = l.record().region();
        List<ChunkPos> chunks = new PlaceJob.Region(r).chunks();
        SwTemplate s = l.snapshot();
        SwTemplate a = Objects.requireNonNull(l.after());
        SwTemplate.Builder sb = SwTemplate.builder(s.size());
        SwTemplate.Builder ab = SwTemplate.builder(s.size());
        BitSet kept = new BitSet();
        int cells = 0;
        for (int c = Math.max(0, from); c < chunks.size(); c++) {
            ChunkPos cp = chunks.get(c);
            int x0 = Math.max(r.minX(), cp.getMinBlockX()) - r.minX();
            int x1 = Math.min(r.maxX(), cp.getMaxBlockX()) - r.minX();
            int z0 = Math.max(r.minZ(), cp.getMinBlockZ()) - r.minZ();
            int z1 = Math.min(r.maxZ(), cp.getMaxBlockZ()) - r.minZ();
            for (int y = 0; y < s.sizeY(); y++) {
                for (int z = z0; z <= z1; z++) {
                    for (int x = x0; x <= x1; x++) {
                        int lin = s.linear(x, y, z);
                        if (!copy(s, sb, lin, x, y, z)) {
                            continue;
                        }
                        copy(a, ab, lin, x, y, z);
                        if (l.kept().get(lin)) {
                            kept.set(lin);
                        }
                        cells++;
                    }
                }
            }
        }
        return cells == 0 ? null : new Rest(sb, ab, kept);
    }

    private static boolean copy(SwTemplate from, SwTemplate.Builder to, int lin, int x, int y, int z) {
        int idx = from.indexAt(lin);
        if (idx == SwTemplate.VOID) {
            return false;
        }
        if (from.missing(idx)) {
            to.setMissing(x, y, z, Objects.requireNonNull(from.missingEntry(idx)));
        } else {
            to.set(x, y, z, from.state(idx));
        }
        CompoundTag nbt = from.blockEntityAt(lin);
        if (nbt != null) {
            to.blockEntity(x, y, z, nbt);
        }
        return true;
    }

    /**
     * 撤销开始写第 started 个区块之前调（主线程、同步落盘）：崩服后开服时凭它知道从哪个区块起还没动过。
     * 写不下来就抛出，让这次撤销停下，免得崩服后把已经写过的区块当成没写过、再撤一遍。
     */
    public void markStarted(UUID player, int n, int started) {
        Path cd = claimedDir(dir(player));
        try {
            Files.writeString(cd.resolve(n + ".progress"), Integer.toString(started), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 领走最新的一份：读出来的同时挪进 claimed/，之后用完删掉（{@link #dropClaim}），
     * 一下都没用上就放回去（{@link #unclaim}）。没有返回 null。future 在 IO 线程完成。
     */
    public CompletableFuture<Loaded> claimLatest(UUID player) {
        return CompletableFuture.supplyAsync(() -> {
            Path d = dir(player);
            Path cd = claimedDir(d);
            List<Integer> ns = indices(d);
            for (int i = ns.size() - 1; i >= 0; i--) {
                int n = ns.get(i);
                Path json = d.resolve(n + ".json");
                Path swt = d.resolve(n + ".swt");
                Path aft = d.resolve(n + ".after.swt");
                if (!Files.isRegularFile(json) || !Files.isRegularFile(swt)) {
                    continue;
                }
                Loaded loaded;
                try {
                    loaded = read(n, json, swt, aft);
                } catch (Exception e) {
                    LOGGER.warn("structworkshop: undo snapshot {} is broken, skipped", swt, e);
                    continue;
                }
                if (loaded.legacy()) {
                    // 旧版本的记录不撤，文件原样留着，交给管理员处理
                    return loaded;
                }
                try {
                    Files.createDirectories(cd);
                    Files.move(json, cd.resolve(n + ".json"), StandardCopyOption.REPLACE_EXISTING);
                    moveIfExists(swt, cd.resolve(n + ".swt"));
                    moveIfExists(aft, cd.resolve(n + ".after.swt"));
                } catch (IOException e) {
                    // 挪不走就不给，宁可这次撤不了，也不能让同一份被用两次
                    LOGGER.error("structworkshop: could not claim undo snapshot {} of {}", n, player, e);
                    throw new UncheckedIOException(e);
                }
                return loaded;
            }
            return null;
        }, WgExecutors.io());
    }

    private static Loaded read(int n, Path json, Path swt, Path aft) throws IOException {
        JsonObject o = JsonParser.parseString(Files.readString(json, StandardCharsets.UTF_8)).getAsJsonObject();
        int[] snapVersion = {-1};
        SwTemplate before = SwTemplateIO.read(Files.readAllBytes(swt), v -> snapVersion[0] = v);
        // 早于记 gameData 的记录看快照本身的 DataVersion，两样都没有就当是这个版本写的
        int written = snapVersion[0] >= 0 ? snapVersion[0] : gameData();
        if (o.has("gameData") && o.get("gameData").isJsonPrimitive() && o.getAsJsonPrimitive("gameData").isNumber()) {
            written = o.get("gameData").getAsInt();
        }
        return new Loaded(fromJson(n, o), before,
                Files.isRegularFile(aft) ? SwTemplateIO.read(aft) : null, keptOf(o), written != gameData());
    }

    /**
     * 开服时收拾上次没收尾的撤销（崩服）：一个区块都还没开始写的放回去；写过的按进度记录把还没开始写的区块另存一份，
     * 已经写过的不再撤。没有进度记录、读不出来的（旧版本留下的）宁可不再撤。
     */
    public void dropStaleClaims() {
        WgExecutors.io().execute(() -> {
            if (!Files.isDirectory(root)) {
                return;
            }
            try (Stream<Path> s = Files.list(root)) {
                for (Path d : (Iterable<Path>) s::iterator) {
                    recoverClaims(d);
                    wipe(claimedDir(d));
                }
            } catch (IOException e) {
                LOGGER.warn("structworkshop: could not list {}", root, e);
            }
        });
    }

    private static void recoverClaims(Path d) {
        Path cd = claimedDir(d);
        for (int n : indices(cd)) {
            try {
                Loaded l = read(n, cd.resolve(n + ".json"), cd.resolve(n + ".swt"), cd.resolve(n + ".after.swt"));
                if (l.legacy()) {
                    continue;
                }
                Path progress = cd.resolve(n + ".progress");
                if (!Files.isRegularFile(progress)) {
                    int m = maxIndex(d) + 1;
                    Files.move(cd.resolve(n + ".swt"), d.resolve(m + ".swt"), StandardCopyOption.REPLACE_EXISTING);
                    Files.move(cd.resolve(n + ".after.swt"), d.resolve(m + ".after.swt"),
                            StandardCopyOption.REPLACE_EXISTING);
                    Files.move(cd.resolve(n + ".json"), d.resolve(m + ".json"), StandardCopyOption.REPLACE_EXISTING);
                    prune(d, Math.max(0, WgSettings.undoPerPlayer()));
                    continue;
                }
                int started = Integer.parseInt(Files.readString(progress, StandardCharsets.UTF_8).trim());
                saveRest(d, l, started);
                LOGGER.warn("structworkshop: undo {} in {} was interrupted after {} chunk(s); kept the rest as a new "
                        + "undo record", n, d, started);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: could not recover interrupted undo {} in {}", n, d, e);
            }
        }
    }

    /** 领走的那份一下都没用上（区块没加载、还没开始写就失败了）：放回去，仍是最新的一份。 */
    public void unclaim(UUID player, int n) {
        WgExecutors.io().execute(() -> {
            Path d = dir(player);
            Path cd = claimedDir(d);
            try {
                if (!Files.isRegularFile(cd.resolve(n + ".json"))) {
                    return;
                }
                int m = maxIndex(d) + 1;
                moveIfExists(cd.resolve(n + ".swt"), d.resolve(m + ".swt"));
                moveIfExists(cd.resolve(n + ".after.swt"), d.resolve(m + ".after.swt"));
                Files.move(cd.resolve(n + ".json"), d.resolve(m + ".json"), StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(cd.resolve(n + ".progress"));
                prune(d, Math.max(0, WgSettings.undoPerPlayer()));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: could not put back undo snapshot {} of {}", n, player, e);
            }
        });
    }

    /** 领走的那份用过了（做完，或者写到一半失败）：删掉，不再重放。 */
    public void dropClaim(UUID player, int n) {
        WgExecutors.io().execute(() -> {
            Path cd = claimedDir(dir(player));
            try {
                Files.deleteIfExists(cd.resolve(n + ".json"));
                Files.deleteIfExists(cd.resolve(n + ".swt"));
                Files.deleteIfExists(cd.resolve(n + ".after.swt"));
                Files.deleteIfExists(cd.resolve(n + ".progress"));
            } catch (IOException e) {
                LOGGER.warn("structworkshop: could not delete undo snapshot {} of {}", n, player, e);
            }
        });
    }

    /** 这个玩家现在有几份（在 IO 线程上数，测试用）。 */
    public CompletableFuture<Integer> count(UUID player) {
        return CompletableFuture.supplyAsync(() -> indices(dir(player)).size(), WgExecutors.io());
    }

    // ------------------------------------------------------------------

    private static void write(Path file, byte[] bytes) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static void moveIfExists(Path from, Path to) throws IOException {
        if (Files.exists(from)) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void wipe(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            LOGGER.warn("structworkshop: could not clean {}", dir, e);
        }
    }

    private static void prune(Path d, int keep) throws IOException {
        List<Integer> ns = indices(d);
        for (int i = 0; i < ns.size() - keep; i++) {
            Files.deleteIfExists(d.resolve(ns.get(i) + ".json"));
            Files.deleteIfExists(d.resolve(ns.get(i) + ".swt"));
            Files.deleteIfExists(d.resolve(ns.get(i) + ".after.swt"));
        }
    }

    private static int maxIndex(Path d) {
        List<Integer> ns = indices(d);
        return ns.isEmpty() ? 0 : ns.get(ns.size() - 1);
    }

    /** 目录里有 .json 的编号，从小到大。 */
    private static List<Integer> indices(Path d) {
        List<Integer> out = new ArrayList<>();
        if (!Files.isDirectory(d)) {
            return out;
        }
        try (Stream<Path> s = Files.list(d)) {
            s.forEach(p -> {
                String name = p.getFileName().toString();
                if (name.endsWith(".json")) {
                    try {
                        out.add(Integer.parseInt(name.substring(0, name.length() - 5)));
                    } catch (NumberFormatException ignored) {
                        // 不是我们写的文件
                    }
                }
            });
        } catch (IOException e) {
            LOGGER.warn("structworkshop: could not list {}", d, e);
        }
        out.sort(Integer::compare);
        return out;
    }

    private static int gameData() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }

    private static JsonObject toJson(Record r, BitSet kept) {
        JsonObject o = new JsonObject();
        o.addProperty("format", r.format());
        o.addProperty("gameData", gameData());
        o.addProperty("dim", r.dim().location().toString());
        JsonArray k = new JsonArray();
        kept.stream().forEach(k::add);
        o.add("kept", k);
        o.add("region", box(r.region()));
        o.add("placed", box(r.placed()));
        JsonArray ents = new JsonArray();
        for (UUID u : r.entities()) {
            ents.add(u.toString());
        }
        o.add("entities", ents);
        if (r.fingerprints() != null) {
            JsonObject fp = new JsonObject();
            r.fingerprints().forEach((u, s) -> fp.addProperty(u.toString(), s));
            o.add("fingerprints", fp);
        }
        if (r.residual()) {
            o.addProperty("residual", true);
        }
        o.addProperty("created", System.currentTimeMillis());
        return o;
    }

    private static Record fromJson(int n, JsonObject o) {
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(o.get("dim").getAsString()));
        List<UUID> ents = new ArrayList<>();
        if (o.has("entities")) {
            for (JsonElement e : o.getAsJsonArray("entities")) {
                ents.add(UUID.fromString(e.getAsString()));
            }
        }
        boolean residual = o.has("residual") && o.get("residual").getAsBoolean();
        Map<UUID, String> fp = null;
        if (o.has("fingerprints") && o.get("fingerprints").isJsonObject()) {
            fp = new HashMap<>();
            for (Map.Entry<String, JsonElement> kv : o.getAsJsonObject("fingerprints").entrySet()) {
                fp.put(UUID.fromString(kv.getKey()), kv.getValue().getAsString());
            }
        }
        int format = o.has("format") ? o.get("format").getAsInt() : 0;
        return new Record(n, dim, unbox(o.getAsJsonArray("region")), unbox(o.getAsJsonArray("placed")),
                List.copyOf(ents), residual, fp, format);
    }

    private static BitSet keptOf(JsonObject o) {
        BitSet out = new BitSet();
        if (o.has("kept") && o.get("kept").isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray("kept")) {
                out.set(e.getAsInt());
            }
        }
        return out;
    }

    private static JsonArray box(BoundingBox b) {
        JsonArray a = new JsonArray();
        a.add(b.minX());
        a.add(b.minY());
        a.add(b.minZ());
        a.add(b.maxX());
        a.add(b.maxY());
        a.add(b.maxZ());
        return a;
    }

    private static BoundingBox unbox(@Nullable JsonArray a) {
        if (a == null || a.size() != 6) {
            throw new IllegalArgumentException("bad box");
        }
        return new BoundingBox(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt(),
                a.get(4).getAsInt(), a.get(5).getAsInt());
    }
}
