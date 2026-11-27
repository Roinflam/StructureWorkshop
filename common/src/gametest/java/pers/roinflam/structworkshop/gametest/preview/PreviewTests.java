package pers.roinflam.structworkshop.gametest.preview;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import pers.roinflam.structworkshop.client.preview.BlockGrid;
import pers.roinflam.structworkshop.client.preview.BlockSource;
import pers.roinflam.structworkshop.client.preview.ClientTemplateCache;
import pers.roinflam.structworkshop.client.preview.GhostMath;
import pers.roinflam.structworkshop.client.preview.LodBuilder;
import pers.roinflam.structworkshop.client.preview.PreviewCamera;
import pers.roinflam.structworkshop.client.preview.PreviewStats;
import pers.roinflam.structworkshop.client.preview.TemplateBlockSource;
import pers.roinflam.structworkshop.client.preview.TemplateDiskCache;
import pers.roinflam.structworkshop.client.preview.TransferBuffer;
import pers.roinflam.structworkshop.client.preview.VoxelRay;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.SampleMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.data.WaterRule;
import pers.roinflam.structworkshop.net.s2c.S2CTransferAbort;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 预览模块里不碰客户端类的那部分：相机数学、分片拼装、磁盘缓存淘汰、模板接收流程、方块网格和计数、
 * 简化体素、虚影的变换和落点预估、体素射线。GameTest 服是专用服，界面和 GL 那部分要开客户端验收。
 */
public final class PreviewTests {
    private static final String EMPTY = "empty";

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static void near(float a, float b, float eps, String msg) {
        check(Math.abs(a - b) <= eps, msg + ": " + a + " vs " + b);
    }

    private static Path tempDir(String name) throws IOException {
        Path base = Path.of("structworkshop-test", "preview", name + "-" + System.nanoTime());
        Files.createDirectories(base);
        return base;
    }

    private static void deleteTree(Path p) {
        if (!Files.exists(p)) {
            return;
        }
        try (Stream<Path> s = Files.walk(p)) {
            s.sorted(Comparator.reverseOrder()).forEach(x -> {
                try {
                    Files.deleteIfExists(x);
                } catch (IOException ignored) {
                    // 测试目录，删不掉下次再说
                }
            });
        } catch (IOException ignored) {
            // 同上
        }
    }

    /** 不对称的小模板：一层石头地板、一个箱子、一个命令方块、一块玻璃、一格水。 */
    private static SwTemplate sampleTemplate() {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(4, 3, 5));
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 5; z++) {
                b.set(x, 0, z, Blocks.STONE.defaultBlockState());
            }
        }
        b.set(1, 1, 1, Blocks.CHEST.defaultBlockState());
        b.set(2, 1, 1, Blocks.COMMAND_BLOCK.defaultBlockState());
        b.set(3, 1, 4, Blocks.GLASS.defaultBlockState());
        b.set(0, 2, 0, Blocks.WATER.defaultBlockState());
        b.set(0, 1, 3, Blocks.AIR.defaultBlockState());
        b.set(1, 2, 3, Blocks.STRUCTURE_VOID.defaultBlockState());
        return b.build();
    }

    /** 体积任意、只在给定格子放石头的来源（测稀疏存储和简化体素用）。 */
    private static BlockSource source(int sx, int sy, int sz, long... filled) {
        java.util.Set<Long> set = new java.util.HashSet<>();
        for (long f : filled) {
            set.add(f);
        }
        return new BlockSource() {
            @Override
            public int sizeX() {
                return sx;
            }

            @Override
            public int sizeY() {
                return sy;
            }

            @Override
            public int sizeZ() {
                return sz;
            }

            @Nullable
            @Override
            public BlockState stateAt(int x, int y, int z) {
                return set.contains(BlockPos.asLong(x, y, z)) ? Blocks.STONE.defaultBlockState() : null;
            }
        };
    }

    private static BlockSource solid(int sx, int sy, int sz) {
        return new BlockSource() {
            @Override
            public int sizeX() {
                return sx;
            }

            @Override
            public int sizeY() {
                return sy;
            }

            @Override
            public int sizeZ() {
                return sz;
            }

            @Override
            public BlockState stateAt(int x, int y, int z) {
                return Blocks.STONE.defaultBlockState();
            }
        };
    }

    // ---- 相机 ----

    /** 包围球、基准距离、near / far、缩放和俯仰的夹取、相机位置都照设计 10.6 的公式。 */
    @GameTest(template = EMPTY)
    public static void cameraMath(GameTestHelper helper) {
        run(helper, () -> {
            PreviewCamera cam = new PreviewCamera();
            cam.setSize(10, 10, 10);
            float r = 0.5f * (float) Math.sqrt(300);
            near(cam.radius(), r, 1e-4f, "radius");
            float d = r / (float) Math.sin(Math.toRadians(15)) * 1.05f;
            near(cam.baseDistance(), d, 1e-3f, "base distance");
            near(cam.yaw(), 225f, 0f, "default yaw");
            near(cam.pitch(), 28f, 0f, "default pitch");
            Vector3f eye = PreviewCamera.eye(cam.view(0));
            near(eye.distance(5, 5, 5), d, 1e-2f, "eye distance from center");
            // 相机在中心的上方（俯视）
            check(eye.y > 5, "camera should look down at the default pitch");
            cam.scroll(-100, 0);
            near(cam.zoom(), PreviewCamera.MAX_ZOOM, 1e-6f, "zoom clamps at 3");
            cam.scroll(100, 0);
            near(cam.zoom(), PreviewCamera.MIN_ZOOM, 1e-6f, "zoom clamps at 0.25");
            cam.scroll(-1, 0);
            near(cam.zoom(), PreviewCamera.MIN_ZOOM / PreviewCamera.WHEEL_STEP, 1e-5f, "one notch out");
            cam.rotate(0, 10000, 0);
            near(cam.pitch(), 89f, 1e-4f, "pitch clamps at 89");
            cam.rotate(0, -100000, 0);
            near(cam.pitch(), -89f, 1e-4f, "pitch clamps at -89");
            cam.rotate(1, 0, 0);
            near(cam.yaw(), 225.6f, 1e-3f, "0.6 degrees per pixel");
            cam.resetAnimated(1000);
            cam.view(1000 + PreviewCamera.TRANSITION_MS + 1);
            near(cam.pitch(), 28f, 1e-4f, "reset pitch");
            near(cam.zoom(), 1f, 1e-6f, "reset zoom");
            // near / far 夹住包围球
            Matrix4f proj = cam.projection(1f, 5000);
            check(proj.isFinite(), "projection finite");
            // 自动旋转：静止 2.5 s 后才开始，渐入
            PreviewCamera auto = new PreviewCamera();
            auto.setSize(4, 4, 4);
            auto.touch(0);
            auto.tick(1000, 16, true);
            near(auto.yaw(), 225f, 0f, "no auto rotate before idle");
            for (long t = 2500; t <= 6500; t += 50) {
                auto.tick(t, 50, true);
            }
            check(auto.yaw() > 225f + 15f && auto.yaw() < 225f + 26f, "auto rotate about 6 deg/s: " + auto.yaw());
            float before = auto.yaw();
            auto.tick(7000, 50, false);
            near(auto.yaw(), before, 0f, "auto rotate stops when not allowed");
        });
    }

    // ---- 分片拼装 ----

    @GameTest(template = EMPTY)
    public static void transferBufferRules(GameTestHelper helper) {
        run(helper, () -> {
            TransferBuffer b = new TransferBuffer(10, 3);
            check(!b.accept(0, new byte[] {1, 2, 3, 4}), "not done after first part");
            check(!b.accept(1, new byte[] {5, 6, 7}), "not done after second part");
            check(b.accept(2, new byte[] {8, 9, 10}), "done after the third part");
            check(Arrays.equals(b.bytes(), new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10}), "bytes in order");
            near(b.progress(), 1f, 0f, "progress 1");

            TransferBuffer outOfOrder = new TransferBuffer(4, 2);
            expectThrow(() -> outOfOrder.accept(1, new byte[] {1}), "out of order part");
            TransferBuffer tooBig = new TransferBuffer(4, 2);
            expectThrow(() -> tooBig.accept(0, new byte[5]), "more bytes than announced");
            TransferBuffer shortEnd = new TransferBuffer(4, 1);
            expectThrow(() -> shortEnd.accept(0, new byte[3]), "ended short");
            expectThrow(() -> new TransferBuffer(-1, 1), "negative size");
            expectThrow(() -> new TransferBuffer(5, 0), "bytes but no parts");
            expectThrow(() -> new TransferBuffer(TransferBuffer.MAX_BYTES + 1, 10), "over the cap");
            check(new TransferBuffer(0, 0).complete(), "empty transfer is complete at once");
        });
    }

    private static void expectThrow(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalStateException e) {
            return;
        }
        throw new GameTestAssertException("expected a failure: " + what);
    }

    // ---- 磁盘缓存 ----

    /** 超过上限按「最后访问」删最旧的；读一次算访问；刚写进去的不删。 */
    @GameTest(template = EMPTY)
    public static void diskCacheEviction(GameTestHelper helper) {
        run(helper, () -> {
            Path dir = tempDir("disk");
            try {
                TemplateDiskCache cache = new TemplateDiskCache(dir);
                String a = "aaaaaaaaaaaaaaaa", b = "bbbbbbbbbbbbbbbb", c = "cccccccccccccccc";
                cache.write(a, new byte[1000], 10_000);
                cache.write(b, new byte[1000], 10_000);
                long t0 = System.currentTimeMillis() - 100_000;
                Files.setLastModifiedTime(dir.resolve(a + ".swt"), FileTime.fromMillis(t0));
                Files.setLastModifiedTime(dir.resolve(b + ".swt"), FileTime.fromMillis(t0 + 1000));
                check(cache.read(a) != null, "a readable");
                // 读过 a 以后它最新，b 最旧
                cache.write(c, new byte[1000], 2500);
                check(Files.exists(dir.resolve(a + ".swt")), "a was used recently and stays");
                check(!Files.exists(dir.resolve(b + ".swt")), "b is the oldest and goes");
                check(Files.exists(dir.resolve(c + ".swt")), "the new file stays");
                check(cache.read("../../evil") == null, "bad hash refused");
                cache.write(c, new byte[100], 0);
                check(Files.size(dir.resolve(c + ".swt")) == 1000, "limit 0 means no writes");
            } finally {
                deleteTree(dir);
            }
        });
    }

    // ---- 模板接收流程 ----

    /** 分片收齐 → 进内存、存磁盘；OUTLINE_ONLY 只记尺寸；序号乱了整个作废；内存清掉后从磁盘读回；联机导出存进 export/。 */
    @GameTest(template = EMPTY)
    public static void templateCacheReceive(GameTestHelper helper) {
        run(helper, () -> {
            Path root = tempDir("cache");
            ClientTemplateCache cache = ClientTemplateCache.get();
            cache.configureForTest(root, Runnable::run, true);
            try {
                SwTemplate t = sampleTemplate();
                SwTemplateIO.Written w = SwTemplateIO.write(t);
                byte[] bytes = w.gzip();
                int a = bytes.length / 3, b2 = 2 * bytes.length / 3;
                cache.onBegin(new S2CTransferBegin(7, 0, w.hash(), TransferKind.TEMPLATE, "", bytes.length, 3,
                        4, 3, 5));
                cache.onPart(new S2CTransferPart(7, 0, Arrays.copyOfRange(bytes, 0, a)));
                check(cache.progress(w.hash()) > 0 && cache.progress(w.hash()) < 1, "partial progress");
                cache.onPart(new S2CTransferPart(7, 1, Arrays.copyOfRange(bytes, a, b2)));
                cache.onPart(new S2CTransferPart(7, 2, Arrays.copyOfRange(bytes, b2, bytes.length)));
                SwTemplate got = cache.getNow(w.hash());
                check(got != null, "template in memory after the last part");
                check(got.hash().equals(w.hash()), "hash kept");
                check(got.stateAt(1, 1, 1).is(Blocks.CHEST), "content kept");
                check(Files.exists(root.resolve("cache").resolve(w.hash() + ".swt")), "written to disk cache");
                CompletableFuture<SwTemplate> hit = cache.request("x", w.hash());
                check(hit.isDone() && hit.get() == got, "memory hit completes at once");

                // 清掉内存，从磁盘读回（离线：磁盘没有就失败）
                cache.clear();
                check(cache.getNow(w.hash()) == null, "memory cleared");
                CompletableFuture<SwTemplate> disk = cache.request("x", w.hash());
                check(disk.isDone() && disk.get().hash().equals(w.hash()), "read back from disk");
                CompletableFuture<SwTemplate> missing = cache.request("x", "0123456789abcdef");
                check(missing.isCompletedExceptionally(), "offline and not on disk fails");

                // 只发外框
                String big = "fedcba9876543210";
                cache.onBegin(new S2CTransferBegin(8, 0, big, TransferKind.OUTLINE_ONLY, "", 0, 0, 300, 200, 300));
                check(cache.outlineOnly(big), "outline only recorded");
                check(new Vec3i(300, 200, 300).equals(cache.outlineSize(big)), "outline size");
                CompletableFuture<SwTemplate> outline = cache.request("y", big);
                check(outline.isCompletedExceptionally(), "outline only request fails");
                try {
                    outline.get();
                } catch (ExecutionException e) {
                    check(e.getCause() instanceof ClientTemplateCache.OutlineOnlyException, "outline exception type");
                }

                // 序号乱了：整个传输作废，之后的分片不再收
                String bad = "1111111111111111";
                cache.onBegin(new S2CTransferBegin(9, 0, bad, TransferKind.TEMPLATE, "", 10, 2, 1, 1, 1));
                cache.onPart(new S2CTransferPart(9, 1, new byte[5]));
                check(cache.getNow(bad) == null && cache.progress(bad) == 0f, "broken transfer dropped");
                cache.onAbort(new S2CTransferAbort(9, Component.literal("gone")));

                // 联机导出
                byte[] export = {1, 2, 3, 4, 5};
                cache.onBegin(new S2CTransferBegin(10, 3, "", TransferKind.EXPORT_FILE, "../海边小屋.schem",
                        export.length, 1, 0, 0, 0));
                cache.onPart(new S2CTransferPart(10, 0, export));
                Path saved = root.resolve("export").resolve("海边小屋.schem");
                check(Files.exists(saved), "export saved under export/ without the path part");
                check(Arrays.equals(Files.readAllBytes(saved), export), "export bytes");
                check(ClientTemplateCache.safeExportName("a/b/../x.exe") == null, "only nbt / schem");
                check(ClientTemplateCache.safeExportName(".hidden.nbt") == null, "no dot files");
                check("a_b.nbt".equals(ClientTemplateCache.safeExportName("a:b.nbt")), "odd characters replaced");
            } finally {
                cache.configureForTest(null, null, false);
                cache.clear();
                deleteTree(root);
            }
        });
    }

    // ---- 方块网格 ----

    /** 稠密存储：空位 / 空气 / structure_void 不画，范围外是空气；计数和建议嵌入层数按设计。 */
    @GameTest(template = EMPTY)
    public static void blockGridDenseAndStats(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate t = sampleTemplate();
            TemplateBlockSource src = new TemplateBlockSource(t);
            BlockGrid g = BlockGrid.build(src, 0, () -> false, null);
            check(g != null && g.isDense(), "dense grid");
            PreviewStats s = g.stats();
            // 20 石头 + 箱子 + 命令方块 + 玻璃 + 水
            check(s.blocks() == 24, "blocks " + s.blocks());
            check(g.filled().length == 24, "filled " + g.filled().length);
            check(s.containers() == 1, "containers " + s.containers());
            check(s.commandBlocks() == 1, "command blocks " + s.commandBlocks());
            check(s.blockEntities() == 2, "block entities " + s.blockEntities());
            check(s.suggestedSink() == 1, "suggested sink " + s.suggestedSink());
            check(g.get(1, 2, 3).isAir(), "structure_void is not drawn");
            check(g.get(-1, 0, 0).isAir() && g.get(4, 0, 0).isAir(), "outside is air");
            check(g.get(1, 1, 1).is(Blocks.CHEST), "chest kept");
            check(BlockGrid.build(src, 10, () -> false, null) == null, "too many blocks gives up");
            PreviewStats counted = BlockGrid.countOnly(src, () -> false);
            check(counted.equals(s), "countOnly agrees: " + counted + " vs " + s);
        });
    }

    /** 体积 > 4M 用稀疏存储，结果和稠密一样。 */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void blockGridSparse(GameTestHelper helper) {
        run(helper, () -> {
            BlockSource src = source(2100, 1, 2100, BlockPos.asLong(0, 0, 0), BlockPos.asLong(2099, 0, 2099),
                    BlockPos.asLong(1000, 0, 7));
            BlockGrid g = BlockGrid.build(src, 0, () -> false, null);
            check(g != null && !g.isDense(), "sparse grid");
            check(g.filled().length == 3, "three blocks");
            check(g.get(2099, 0, 2099).is(Blocks.STONE) && g.get(1000, 0, 7).is(Blocks.STONE), "lookups");
            check(g.get(5, 0, 5).isAir(), "empty cell is air");
            check(g.xOf(g.filled()[2]) == 2099 && g.zOf(g.filled()[2]) == 2099, "index decode");
        });
    }

    // ---- 简化体素 ----

    @GameTest(template = EMPTY)
    public static void lodFaces(GameTestHelper helper) {
        run(helper, () -> {
            long[] count = new long[1];
            LodBuilder.QuadSink sink = (v, argb) -> count[0]++;
            check(LodBuilder.build(solid(8, 8, 8), 2, sink, 0, () -> false, null) == 96, "8³ cube at k=2: 6 × 16");
            check(count[0] == 96, "sink saw every quad");
            // 3³ 按 k=2 分成 2³ 格，边上的格子只有 1~4 格体积，照样按 1/3 算实心
            check(LodBuilder.build(solid(3, 3, 3), 2, sink, 0, () -> false, null) == 24, "3³ cube: 6 × 4");
            // 8³ 里只有一个方块：那一格 1/8 < 1/3，不算实心
            check(LodBuilder.build(source(8, 8, 8, BlockPos.asLong(3, 3, 3)), 2, sink, 0, () -> false, null) == 0,
                    "lonely block disappears");
            // 两个相邻实心格中间那个面不画
            check(LodBuilder.build(solid(4, 2, 2), 2, sink, 0, () -> false, null) == 10, "two cells share a face");
            check(LodBuilder.build(solid(8, 8, 8), 2, sink, 10, () -> false, null) == -1, "quad budget");
            check(LodBuilder.pickK(3_200_000) == 2 && LodBuilder.pickK(3_200_001) == 4
                    && LodBuilder.pickK(25_000_001) == 8, "k thresholds");
            // 顶点从外面看是逆时针：法线朝外
            float[] v = new float[12];
            for (int dir = 0; dir < 6; dir++) {
                LodBuilder.face(v, 0, 0, 0, 1, 1, 1, dir);
                Vector3f e1 = new Vector3f(v[3] - v[0], v[4] - v[1], v[5] - v[2]);
                Vector3f e2 = new Vector3f(v[6] - v[0], v[7] - v[1], v[8] - v[2]);
                Vector3f n = e1.cross(e2);
                Vector3f c = new Vector3f((v[0] + v[6]) / 2 - 0.5f, (v[1] + v[7]) / 2 - 0.5f, (v[2] + v[8]) / 2 - 0.5f);
                check(n.dot(c) > 0, "face " + dir + " points outwards");
            }
        });
    }

    // ---- 虚影 ----

    /** 方块格的变换照设计 5.6 的表；连续坐标的矩阵和格子变换一致；转 90° 时足迹互换。 */
    @GameTest(template = EMPTY)
    public static void ghostTransforms(GameTestHelper helper) {
        run(helper, () -> {
            int sx = 5, sz = 7;
            check(Arrays.equals(GhostMath.transformCell(0, 0, sx, sz, Rotation.CLOCKWISE_90, Mirror.NONE),
                    new int[] {6, 0}), "cw90 (0,0) -> (sz-1, 0)");
            check(Arrays.equals(GhostMath.transformCell(1, 2, sx, sz, Rotation.CLOCKWISE_180, Mirror.NONE),
                    new int[] {3, 4}), "180");
            check(Arrays.equals(GhostMath.transformCell(1, 2, sx, sz, Rotation.COUNTERCLOCKWISE_90, Mirror.NONE),
                    new int[] {2, 3}), "ccw90");
            check(Arrays.equals(GhostMath.transformCell(1, 2, sx, sz, Rotation.NONE, Mirror.LEFT_RIGHT),
                    new int[] {1, 4}), "mirror left_right flips z");
            check(Arrays.equals(GhostMath.transformCell(1, 2, sx, sz, Rotation.NONE, Mirror.FRONT_BACK),
                    new int[] {3, 2}), "mirror front_back flips x");
            for (Rotation r : Rotation.values()) {
                int[] fp = GhostMath.footprint(sx, sz, r);
                for (Mirror m : Mirror.values()) {
                    Matrix4f mat = GhostMath.placementMatrix(sx, sz, r, m);
                    for (int x = 0; x < sx; x++) {
                        for (int z = 0; z < sz; z++) {
                            int[] cell = GhostMath.transformCell(x, z, sx, sz, r, m);
                            check(cell[0] >= 0 && cell[0] < fp[0] && cell[1] >= 0 && cell[1] < fp[1],
                                    "cell inside footprint " + r + " " + m);
                            Vector3f p = mat.transformPosition(new Vector3f(x + 0.5f, 3.5f, z + 0.5f));
                            near(p.x, cell[0] + 0.5f, 1e-4f, "matrix x " + r + " " + m);
                            near(p.z, cell[1] + 0.5f, 1e-4f, "matrix z " + r + " " + m);
                            near(p.y, 3.5f, 1e-6f, "y untouched");
                        }
                    }
                    check(GhostMath.flipsWinding(m) == (m != Mirror.NONE), "winding flip");
                }
            }
            check(GhostMath.rotate(Rotation.NONE, 1) == Rotation.CLOCKWISE_90, "wheel up turns clockwise");
            check(GhostMath.rotate(Rotation.NONE, -1) == Rotation.COUNTERCLOCKWISE_90, "wheel down turns back");
            check(GhostMath.cycleMirror(Mirror.NONE, 1) == Mirror.LEFT_RIGHT
                    && GhostMath.cycleMirror(Mirror.FRONT_BACK, 1) == Mirror.NONE
                    && GhostMath.cycleMirror(Mirror.NONE, -1) == Mirror.FRONT_BACK, "mirror cycle");
            Map<String, JsonElement> changes = new LinkedHashMap<>();
            changes.put("template.hash", new JsonPrimitive("x"));
            changes.put("position.yOffset", new JsonPrimitive(2));
            String json = GhostMath.changesJson(changes);
            check(json != null && JsonParser.parseString(json).getAsJsonObject().size() == 1
                    && json.contains("position.yOffset"), "template.* is never sent: " + json);
            check(GhostMath.changesJson(Map.of("template.size", new JsonPrimitive(1))) == null, "nothing left");
            check(GhostMath.changesJson(null) == null, "null stays null");
        });
    }

    private static StructureEntry entry(int sx, int sy, int sz, int groundLayer,
                                        StructureEntry.PositionRules pos) {
        StructureEntry.TemplateInfo ti = new StructureEntry.TemplateInfo("0123456789abcdef", new Vec3i(sx, sy, sz),
                10, 0, 0, CaptureAir.SMART, groundLayer, List.of(), List.of());
        return StructureEntry.defaults("ghost_test", ti, Level.OVERWORLD, "Roinflam", Instant.EPOCH)
                .withPosition(pos);
    }

    private static StructureEntry.PositionRules rules(HeightMode mode, SampleMode sample, WaterRule water,
                                                      int sink, int yOffset, int maxSlope) {
        StructureEntry.PositionRules d = StructureEntry.PositionRules.DEFAULT;
        return new StructureEntry.PositionRules(mode, sample, 100, 110, d.autoRange(), false, sink, yOffset, water,
                d.minWaterDepth(), d.maxWaterDepth(), maxSlope, d.minCover(), d.solidRatio(), d.needHeadroom());
    }

    private static GhostMath.Columns flat(int floor, int water, boolean ceiling) {
        return new GhostMath.Columns() {
            @Override
            public int floorY(int x, int z) {
                return floor + (x >= 1000 ? 20 : 0);
            }

            @Override
            public int waterDepth(int x, int z) {
                return water;
            }

            @Override
            public int minBuildHeight() {
                return -64;
            }

            @Override
            public int seaLevel() {
                return 63;
            }

            @Override
            public boolean hasCeiling() {
                return ceiling;
            }
        };
    }

    /** 落点预估：水平中心、原点 y = 基准 − 嵌入 + 偏移、起伏、水、取样点个数和合成方式。 */
    @GameTest(template = EMPTY)
    public static void ghostLanding(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry e = entry(6, 5, 9, 2, rules(HeightMode.SURFACE, SampleMode.AVERAGE, WaterRule.LAND_ONLY,
                    -1, 1, 8));
            GhostMath.Landing l = GhostMath.estimate(e, Rotation.NONE, 100, 70, 200, flat(64, 0, false));
            check(l.ok(), "flat dry land is fine: " + l.problems());
            check(l.origin().equals(new BlockPos(97, 64 - 2 + 1, 196)), "origin " + l.origin());
            check(l.width() == 6 && l.depth() == 9, "footprint");
            GhostMath.Landing turned = GhostMath.estimate(e, Rotation.CLOCKWISE_90, 100, 70, 200, flat(64, 0, false));
            check(turned.width() == 9 && turned.depth() == 6 && turned.origin().getX() == 96, "turned footprint");

            GhostMath.Landing wet = GhostMath.estimate(e, Rotation.NONE, 100, 70, 200, flat(64, 3, false));
            check(wet.problems().contains(RejectReason.WATER), "land only refuses water");
            GhostMath.Landing steep = GhostMath.estimate(e, Rotation.NONE, 998, 70, 200, flat(64, 0, false));
            check(steep.problems().contains(RejectReason.SLOPE), "20 blocks of slope is too much");

            StructureEntry under = entry(6, 5, 9, 0, rules(HeightMode.SURFACE, SampleMode.AVERAGE,
                    WaterRule.UNDERWATER, 0, 0, 8));
            check(GhostMath.estimate(under, Rotation.NONE, 0, 0, 0, flat(40, 5, false)).ok(), "underwater ok");
            check(!GhostMath.estimate(under, Rotation.NONE, 0, 0, 0, flat(40, 0, false)).ok(), "underwater needs water");

            StructureEntry abs = entry(6, 5, 9, 0, rules(HeightMode.ABSOLUTE, SampleMode.AVERAGE, WaterRule.ANY, 0, 0,
                    8));
            check(GhostMath.estimate(abs, Rotation.NONE, 0, 0, 0, flat(40, 0, false)).baseY() == 105, "absolute mid");
            StructureEntry cave = entry(6, 5, 9, 0, rules(HeightMode.CAVE_FLOOR, SampleMode.AVERAGE, WaterRule.ANY, 0,
                    0, 8));
            GhostMath.Landing c = GhostMath.estimate(cave, Rotation.NONE, 0, 30, 0, flat(40, 0, false));
            check(c.approximate() && c.baseY() == 31, "cave floor is a rough guess from the crosshair");
            GhostMath.Landing nether = GhostMath.estimate(e, Rotation.NONE, 0, 30, 0, flat(40, 0, true));
            check(nether.approximate(), "surface under a ceiling behaves like cave floor");

            check(GhostMath.samplePoints(0, 0, 32, 10).size() == 5, "small: 5 points");
            check(GhostMath.samplePoints(0, 0, 33, 10).size() == 9, "medium: 9 points");
            check(GhostMath.samplePoints(0, 0, 97, 10).size() == 13, "large: 13 points");
            int[] vals = {10, 4, 20, 6, 10};
            check(GhostMath.compose(vals, SampleMode.LOWEST) == 4, "lowest");
            check(GhostMath.compose(vals, SampleMode.HIGHEST) == 20, "highest");
            check(GhostMath.compose(vals, SampleMode.CENTER) == 10, "center");
            check(GhostMath.compose(vals, SampleMode.AVERAGE) == 10, "average");
        });
    }

    // ---- 体素射线 ----

    @GameTest(template = EMPTY)
    public static void voxelRayPicks(GameTestHelper helper) {
        run(helper, () -> {
            VoxelRay.Filled one = (x, y, z) -> x == 2 && y == 1 && z == 3;
            BlockPos hit = VoxelRay.cast(new Vector3f(-5, 1.5f, 3.5f), new Vector3f(1, 0, 0), 4, 4, 4,
                    Integer.MAX_VALUE, one);
            check(new BlockPos(2, 1, 3).equals(hit), "hit from the west: " + hit);
            BlockPos down = VoxelRay.cast(new Vector3f(2.5f, 10, 3.5f), new Vector3f(0, -1, 0), 4, 4, 4,
                    Integer.MAX_VALUE, (x, y, z) -> y <= 1);
            check(new BlockPos(2, 1, 3).equals(down), "first filled from above: " + down);
            BlockPos clipped = VoxelRay.cast(new Vector3f(2.5f, 10, 3.5f), new Vector3f(0, -1, 0), 4, 4, 4, 0,
                    (x, y, z) -> y <= 1);
            check(new BlockPos(2, 0, 3).equals(clipped), "slice skips layers above: " + clipped);
            check(VoxelRay.cast(new Vector3f(-5, 10, -5), new Vector3f(-1, 0, 0), 4, 4, 4, Integer.MAX_VALUE,
                    (x, y, z) -> true) == null, "pointing away misses");
            BlockPos diag = VoxelRay.cast(new Vector3f(-1, -1, -1), new Vector3f(1, 1, 1), 4, 4, 4,
                    Integer.MAX_VALUE, (x, y, z) -> x == 3 && y == 3 && z == 3);
            check(new BlockPos(3, 3, 3).equals(diag), "diagonal walk reaches the far corner: " + diag);
        });
    }

    // ---- 在预览里定位（设计 15.3） ----

    @GameTest(template = EMPTY)
    public static void locateMovesCameraAndMarks(GameTestHelper helper) {
        run(helper, () -> {
            PreviewCamera cam = new PreviewCamera();
            cam.setSize(12, 6, 9);
            cam.rotate(37, -12, 0);
            pers.roinflam.structworkshop.client.preview.PreviewFocus focus =
                    new pers.roinflam.structworkshop.client.preview.PreviewFocus();
            BlockPos cell = new BlockPos(10, 1, 2);
            focus.locate(cell, cam, 1000);
            check(cell.equals(focus.marked()), "定位后应标出那一格");
            long done = 1000 + PreviewCamera.TRANSITION_MS + 1;
            // 过渡结束后，那一格的中心落在画面正中（视空间的 x、y 为 0）
            Vector3f v = cam.view(done).transformPosition(new Vector3f(10.5f, 1.5f, 2.5f));
            // target() 是同一条视线在包围盒中心深度上的点，也在画面正中
            Vector3f t = cam.view(done).transformPosition(cam.target());
            near(t.x, 0f, 1e-3f, "target x");
            near(t.y, 0f, 1e-3f, "target y");
            near(v.x, 0f, 1e-3f, "view x");
            near(v.y, 0f, 1e-3f, "view y");
            check(v.z < 0, "那一格应在镜头前方");
            near(cam.yaw(), 225f + 37 * PreviewCamera.DEG_PER_PX, 1e-3f, "定位不改朝向");
            // 过渡中途是插值，不会一下跳过去
            PreviewCamera mid = new PreviewCamera();
            mid.setSize(12, 6, 9);
            focus.locate(new BlockPos(0, 0, 0), mid, 0);
            Vector3f half = mid.view(PreviewCamera.TRANSITION_MS / 2).transformPosition(new Vector3f(0.5f, 0.5f, 0.5f));
            check(Math.abs(half.x) > 1e-3f || Math.abs(half.y) > 1e-3f, "过渡中途不该已经对准");
            focus.locate(null, cam, 2000);
            check(focus.marked() == null, "传 null 后标记应没了");
            focus.locate(new BlockPos(12, 0, 0), cam, 3000);
            check(focus.marked() == null, "超出模板范围的坐标不标");
            focus.locate(cell, cam, 4000);
            focus.clear();
            check(focus.marked() == null, "换结构后标记作废");
        });
    }
}
