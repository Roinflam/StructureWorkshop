package pers.roinflam.structworkshop.gametest.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.ProbeItem;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeGlobal;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.data.NsLabel;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.data.TemplateState;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.net.c2s.C2SNativeAction;
import pers.roinflam.structworkshop.net.c2s.C2SNativeDetail;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.net.c2s.C2SNativeList;
import pers.roinflam.structworkshop.net.c2s.C2SNativePreview;
import pers.roinflam.structworkshop.net.c2s.C2SNativeTemplates;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;
import pers.roinflam.structworkshop.net.s2c.S2CNativeActionResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeChanged;
import pers.roinflam.structworkshop.net.s2c.S2CNativeDetail;
import pers.roinflam.structworkshop.net.s2c.S2CNativeEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeList;
import pers.roinflam.structworkshop.net.s2c.S2CNativeState;
import pers.roinflam.structworkshop.net.s2c.S2CNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.NativeNet;
import pers.roinflam.structworkshop.net.c2s.C2SCategoryOp;
import pers.roinflam.structworkshop.net.c2s.C2SRemapApply;
import pers.roinflam.structworkshop.net.c2s.C2SRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CCategories;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.ConflictPolicy;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.GroundReq;
import pers.roinflam.structworkshop.data.IntegrityTier;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.LocateStatus;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.data.OpenScreen;
import pers.roinflam.structworkshop.data.Phase;
import pers.roinflam.structworkshop.data.PickMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.SaveForm;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.SimpleFit;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.StructureEntry.Avoid;
import pers.roinflam.structworkshop.data.StructureEntry.FixedPoint;
import pers.roinflam.structworkshop.data.StructureEntry.Meta;
import pers.roinflam.structworkshop.data.StructureEntry.PlacementRules;
import pers.roinflam.structworkshop.data.StructureEntry.Rings;
import pers.roinflam.structworkshop.data.StructureEntry.TemplateInfo;
import pers.roinflam.structworkshop.data.TemplatePurpose;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.data.ValidationContext;
import pers.roinflam.structworkshop.net.NetIo;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2SBatchEdit;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SEntryAction;
import pers.roinflam.structworkshop.net.c2s.C2SEntryEdit;
import pers.roinflam.structworkshop.net.c2s.C2SEntryRequest;
import pers.roinflam.structworkshop.net.c2s.C2SEstimate;
import pers.roinflam.structworkshop.net.c2s.C2SListRequest;
import pers.roinflam.structworkshop.net.c2s.C2SLocate;
import pers.roinflam.structworkshop.net.c2s.C2SLookup;
import pers.roinflam.structworkshop.net.c2s.C2SPanel;
import pers.roinflam.structworkshop.net.c2s.C2SSaveRequest;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;
import pers.roinflam.structworkshop.net.c2s.C2SSetPoint;
import pers.roinflam.structworkshop.net.c2s.C2STemplateRequest;
import pers.roinflam.structworkshop.net.c2s.C2STestPlace;
import pers.roinflam.structworkshop.net.c2s.C2SUndo;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CEntryDetail;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CHello;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryList;
import pers.roinflam.structworkshop.net.s2c.S2CLocateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLookup;
import pers.roinflam.structworkshop.net.s2c.S2COpenScreen;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;
import pers.roinflam.structworkshop.net.s2c.S2CSelection;
import pers.roinflam.structworkshop.net.s2c.S2CToast;
import pers.roinflam.structworkshop.net.s2c.S2CTransferAbort;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;
import pers.roinflam.structworkshop.template.TemplateMeta;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/**
 * 阶段 0 的编解码往返测试：36 个网络包、各复合字段、参数文件 JSON（排版规则见设计 4.2）。
 *
 * <p>字符串样本用 3 字节的中文填到上限：原版 writeUtf(s, n) 的 n 是字符数，只用英文数字填会测不出
 * 「字符数没超、字节数超了」的情况；单人游戏走内存通道不重新解码，这类问题也只有专用服才暴露，所以这里要在编码层把关。
 * 客户端发服务端的包都断言编码后小于 32767 字节；服务端发客户端的包断言小于 1048576 字节。
 *
 * <p>C2SEntryAction / C2SBatchEdit 的 ID 列表每项按字节限长，中文、英文填到同样的字节数都要小于上限。
 *
 * <p>后半部分是数据层的单测：EntryPaths 的取值写值与补丁、EntryValidator 每条规则的正反例、
 * SimpleMappings 的简易控件往返、SwTemplateIO 的模板读写与升级、PieceData 的存读。
 */
public final class CoreCodecTests {
    private static final String EMPTY = "empty";
    /** 客户端发服务端的自定义包上限。 */
    private static final int C2S_MAX = 32767;
    /** 服务端发客户端的自定义包上限。 */
    private static final int S2C_MAX = 1048576;

    /** 设计 4.2 的参数文件例子，读入再写出必须逐字相同。 */
    private static final String EXAMPLE = """
        {
          "format": 1,
          "id": "seaside_hut",
          "revision": 7,
          "enabled": true,
          "meta": {
            "name": "海边小屋",
            "description": "两层木屋，屋里有个箱子",
            "category": "村落",
            "tags": ["木屋", "海边"],
            "author": "Roinflam",
            "notes": "",
            "created": "2026-10-31T14:30:00Z",
            "modified": "2026-10-31T15:02:11Z",
            "modifiedBy": "Roinflam"
          },
          "template": {
            "hash": "3f1c9a0d6b2e4f77",
            "size": [12, 8, 15],
            "blocks": 1203,
            "blockEntities": 6,
            "entities": 2,
            "airMode": "smart",
            "groundLayer": 1,
            "containers": [[3, 1, 5]],
            "missingBlocks": []
          },
          "placement": {
            "mode": "grid",
            "spacing": 32,
            "separation": 8,
            "spread": "linear",
            "chance": 1.0,
            "salt": 1849203311,
            "priority": 0,
            "weight": 10,
            "minSpawnDistance": 0,
            "maxSpawnDistance": 0,
            "avoid": [{ "set": "minecraft:villages", "chunks": 6 }],
            "avoidAll": 0,
            "avoidOwn": 0,
            "fixed": [],
            "rings": { "count": 3, "distance": 8, "spread": 3 }
          },
          "where": {
            "dimensions": ["minecraft:overworld"],
            "excludeDimensions": [],
            "biomes": ["#minecraft:is_beach", "#forge:is_plains"],
            "excludeBiomes": ["#minecraft:is_ocean"],
            "biomeCheck": "corners"
          },
          "position": {
            "heightMode": "surface",
            "sample": "average",
            "minY": 0,
            "maxY": 0,
            "autoRange": true,
            "relativeToSeaLevel": false,
            "sink": -1,
            "yOffset": 0,
            "water": "land_only",
            "minWaterDepth": 1,
            "maxWaterDepth": 0,
            "maxSlope": 8,
            "minCover": 4,
            "solidRatio": 0.6,
            "needHeadroom": true
          },
          "transform": {
            "rotations": ["none", "clockwise_90", "180", "counterclockwise_90"],
            "mirrors": ["none"]
          },
          "terrain": {
            "adapt": "beard_thin",
            "stage": "late",
            "foundation": { "mode": "terrain", "block": "minecraft:cobblestone", "maxDepth": 24 },
            "clear": { "mode": "vegetation", "height": 24 }
          },
          "blocks": {
            "air": "clear",
            "overwrite": "all",
            "integrity": 1.0,
            "integrityOnly": [],
            "protectBlockEntities": true,
            "aging": 0.0,
            "waterlog": "auto",
            "ignore": [],
            "replace": [{ "from": "minecraft:stone_bricks", "to": "minecraft:mossy_stone_bricks", "chance": 0.2 }]
          },
          "entities": { "mode": "keep", "persistent": true },
          "loot": {
            "mode": "table",
            "table": "minecraft:chests/village/village_fisher",
            "overrides": [{ "pos": [3, 1, 5], "mode": "table", "table": "minecraft:chests/shipwreck_treasure" }]
          }
        }
        """;
    /** 例子里的单设一行，和旧写法（没有 mode）。 */
    private static final String OVERRIDES_LINE =
            "\"overrides\": [{ \"pos\": [3, 1, 5], \"mode\": \"table\", \"table\": \"minecraft:chests/shipwreck_treasure\" }]";
    private static final String OVERRIDES_LINE_OLD =
            "\"overrides\": [{ \"pos\": [3, 1, 5], \"table\": \"minecraft:chests/shipwreck_treasure\" }]";

    private CoreCodecTests() {
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    private interface Body {
        void run() throws Exception;
    }

    /** 跑一个测试体：抛什么都算失败，把原因带进失败信息。 */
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

    private static <E extends Throwable> void expectThrows(Class<E> type, String what, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                return;
            }
            throw new GameTestAssertException(what + "：应抛 " + type.getSimpleName() + "，实际抛 "
                    + t.getClass().getSimpleName() + " " + t.getMessage());
        }
        throw new GameTestAssertException(what + "：应抛 " + type.getSimpleName() + "，实际没抛");
    }

    /** n 个中文字符，UTF-8 下 3n 字节。 */
    private static String cjk(int n) {
        return "测".repeat(n);
    }

    private static String ascii(int n) {
        return "a".repeat(n);
    }

    private static List<String> many(int n, String s) {
        return new ArrayList<>(Collections.nCopies(n, s));
    }

    /** 一个四字节字符（UTF-16 里占两个 char，UTF-8 是 4 字节）。 */
    private static String emoji() {
        return new String(Character.toChars(0x1F600));
    }

    private static byte[] data(int n) {
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) (i * 31 + 7);
        }
        return out;
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(SwIds.MODID, path);
    }

    private static List<ResourceLocation> dims(int n) {
        List<ResourceLocation> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(rl("dimension_" + i));
        }
        return out;
    }

    private static Component text(String s) {
        return Component.literal(s);
    }

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    private static String abbreviate(Object o) {
        String s = String.valueOf(o);
        return s.length() <= 300 ? s : s.substring(0, 300) + "…(共 " + s.length() + " 字符)";
    }

    /** 逐字段比较：记录按分量递归，数组按内容，聊天组件按 JSON，列表、映射逐项。 */
    private static boolean deepEq(Object a, Object b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        if (a instanceof byte[] x && b instanceof byte[] y) {
            return Arrays.equals(x, y);
        }
        if (a instanceof Component x && b instanceof Component y) {
            return Component.Serializer.toJson(x, RegistryAccess.EMPTY).equals(Component.Serializer.toJson(y, RegistryAccess.EMPTY));
        }
        if (a instanceof List<?> x && b instanceof List<?> y) {
            if (x.size() != y.size()) {
                return false;
            }
            for (int i = 0; i < x.size(); i++) {
                if (!deepEq(x.get(i), y.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
            if (x.size() != y.size()) {
                return false;
            }
            for (Map.Entry<?, ?> e : x.entrySet()) {
                if (!y.containsKey(e.getKey()) || !deepEq(e.getValue(), y.get(e.getKey()))) {
                    return false;
                }
            }
            return true;
        }
        if (a.getClass() != b.getClass()) {
            return false;
        }
        if (a.getClass().isRecord()) {
            try {
                for (RecordComponent rc : a.getClass().getRecordComponents()) {
                    Method m = rc.getAccessor();
                    m.setAccessible(true);
                    if (!deepEq(m.invoke(a), m.invoke(b))) {
                        return false;
                    }
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            return true;
        }
        return a.equals(b);
    }

    /** 往返测试器：写 → 读 → 逐字段比较 → 再写一遍比字节，同时记下覆盖了哪些类。 */
    private static final class Rt {
        final Set<Class<?>> covered = new LinkedHashSet<>();
        List<String> dump;

        /** limit 大于 0 时断言编码后的字节数小于它。 */
        <T> void rt(T sample, BiConsumer<T, FriendlyByteBuf> writer, Function<FriendlyByteBuf, T> reader, int limit) {
            String name = sample.getClass().getSimpleName();
            covered.add(sample.getClass());
            FriendlyByteBuf buf = buf();
            writer.accept(sample, buf);
            int size = buf.readableBytes();
            if (limit > 0) {
                check(size < limit, name + "：编码后 " + size + " 字节，超过上限 " + limit);
            }
            byte[] first = new byte[size];
            buf.getBytes(buf.readerIndex(), first);
            if (dump != null) {
                dump.add(name + " " + HexFormat.of().formatHex(first));
            }
            T back = reader.apply(buf);
            check(buf.readableBytes() == 0, name + "：读完还剩 " + buf.readableBytes() + " 字节");
            check(deepEq(sample, back), name + "：读回来的和写进去的不一样\n写入 " + abbreviate(sample)
                    + "\n读回 " + abbreviate(back));
            FriendlyByteBuf again = buf();
            writer.accept(back, again);
            byte[] second = new byte[again.readableBytes()];
            again.getBytes(again.readerIndex(), second);
            check(Arrays.equals(first, second), name + "：读回后再写，字节和第一次不同");
            buf.release();
            again.release();
        }

        <T> void rt(T sample, BiConsumer<T, FriendlyByteBuf> writer, Function<FriendlyByteBuf, T> reader) {
            rt(sample, writer, reader, 0);
        }
    }

    // ------------------------------------------------------------------
    // 复合字段的样本
    // ------------------------------------------------------------------

    private static EntrySummary summaryMin() {
        return new EntrySummary("", "", "", List.of(), "", false, Vec3i.ZERO, 0, 0, 0, "", PlacementMode.GRID, 0, 0,
                0.0f, List.of(), 0, 0L, 0, 0L, 0, -1f, "");
    }

    /** 每个文本字段都填满，列表填到条数上限。 */
    private static EntrySummary summaryMax() {
        return new EntrySummary(cjk(64), cjk(64), cjk(32), many(EntrySummary.MAX_TAGS, cjk(16)), cjk(32), true,
                new Vec3i(Integer.MAX_VALUE, 384, Integer.MAX_VALUE), Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MAX_VALUE, cjk(16), PlacementMode.RINGS, Integer.MAX_VALUE, Integer.MAX_VALUE, 0.25f,
                dims(EntrySummary.MAX_DIMS), 1023, Long.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE, Integer.MAX_VALUE,
                8f, ascii(EntrySummary.MAX_ORIGIN));
    }

    private static SaveForm saveFormMin() {
        return new SaveForm("", "", "", "", List.of(), CaptureAir.SMART, EntityFilter.NONE, List.of(), false, -1,
                ConflictPolicy.ASK, false, Rarity.NORMAL, SimplePlace.SURFACE, List.of(), List.of());
    }

    private static SaveForm saveFormMax() {
        return new SaveForm(cjk(64), cjk(64), cjk(256), cjk(32), many(SaveForm.MAX_TAGS, cjk(16)), CaptureAir.NONE,
                EntityFilter.ALL_NON_PLAYER, many(SaveForm.MAX_IGNORE, cjk(128)), true, -64, ConflictPolicy.RENAME,
                true, Rarity.LEGENDARY, SimplePlace.CAVE, dims(SaveForm.MAX_DIMS),
                many(SaveForm.MAX_BIOMES, cjk(128)));
    }

    private static FieldError errorMax() {
        return new FieldError(cjk(128), Severity.WARNING, cjk(128), many(FieldError.MAX_ARGS, cjk(256)));
    }

    private static List<FieldError> errors(int n) {
        List<FieldError> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(errorMax());
        }
        return out;
    }

    private static PlaceOutcome outcomeMax() {
        List<CheckLine> checks = new ArrayList<>();
        RejectReason[] reasons = RejectReason.values();
        for (int i = 0; i < PlaceOutcome.MAX_CHECKS; i++) {
            checks.add(new CheckLine(reasons[i % reasons.length], i % 2 == 0,
                    Component.translatable(reasons[i % reasons.length].langKey(), cjk(40), "12", "-3")));
        }
        return new PlaceOutcome(PlaceStatus.CHECK_FAILED, checks, new BoundingBox(-30000000, -64, -30000000,
                29999999, 319, 29999999), true);
    }

    private static EstimateResult estimateMax() {
        Map<RejectReason, Integer> rejects = new EnumMap<>(RejectReason.class);
        for (RejectReason r : RejectReason.values()) {
            rejects.put(r, r.ordinal() * 1000 + Integer.MAX_VALUE / 2);
        }
        List<Long> points = new ArrayList<>();
        for (int i = 0; i < EstimateResult.MAX_POINTS; i++) {
            points.add(((long) (i - 128) << 32) | (i * 7919L & 0xffffffffL));
        }
        List<Component> hints = new ArrayList<>();
        for (int i = 0; i < EstimateResult.MAX_HINTS - 1; i++) {
            hints.add(Component.translatable("structworkshop.wg.estimate_avoid_ignored", "minecraft:set_" + i));
        }
        hints.add(Component.literal(cjk(200)));
        return new EstimateResult(1.0f, true, true, Integer.MAX_VALUE, Integer.MAX_VALUE, rejects, 123.456f, -1,
                points, hints);
    }

    private static EstimateResult estimateMin() {
        return new EstimateResult(0.0f, false, false, 0, 0, new EnumMap<>(RejectReason.class), 0.0f, -1, List.of());
    }

    // ------------------------------------------------------------------
    // 60 个包的样本
    // ------------------------------------------------------------------

    private static void c2sSamples(Rt rt) {
        for (PickMode m : PickMode.values()) {
            rt.rt(new C2SSetPoint(m.ordinal() % 2, new BlockPos(-30000000, -64, 29999999), m), C2SSetPoint::write,
                    C2SSetPoint::read, C2S_MAX);
        }
        for (SelOp op : SelOp.values()) {
            for (Direction d : Direction.values()) {
                rt.rt(new C2SSelectionOp(op, d, 64), C2SSelectionOp::write, C2SSelectionOp::read, C2S_MAX);
            }
        }
        rt.rt(new C2SSelectionOp(SelOp.CLEAR, Direction.DOWN, 0), C2SSelectionOp::write, C2SSelectionOp::read,
                C2S_MAX);
        rt.rt(new C2SPanel(true), C2SPanel::write, C2SPanel::read, C2S_MAX);
        rt.rt(new C2SPanel(false), C2SPanel::write, C2SPanel::read, C2S_MAX);
        rt.rt(new C2SListRequest(1), C2SListRequest::write, C2SListRequest::read, C2S_MAX);
        rt.rt(new C2SListRequest(Integer.MAX_VALUE), C2SListRequest::write, C2SListRequest::read, C2S_MAX);
        rt.rt(new C2SEntryRequest(0, ""), C2SEntryRequest::write, C2SEntryRequest::read, C2S_MAX);
        rt.rt(new C2SEntryRequest(Integer.MAX_VALUE, cjk(64)), C2SEntryRequest::write, C2SEntryRequest::read, C2S_MAX);

        rt.rt(new C2SEntryEdit(0, "", 0, false, "", 0), C2SEntryEdit::write, C2SEntryEdit::read, C2S_MAX);
        rt.rt(new C2SEntryEdit(Integer.MAX_VALUE, cjk(64), Integer.MAX_VALUE, true,
                cjk(C2SEntryEdit.MAX_JSON_BYTES / 3), Integer.MAX_VALUE), C2SEntryEdit::write, C2SEntryEdit::read,
                C2S_MAX);
        // 四字节字符和中英混排，补丁里常见的引号、反斜杠、换行
        rt.rt(new C2SEntryEdit(5, "a", 2, false, "{\"meta.name\":\"" + emoji() + "引号\\\"\\n\"}", 0),
                C2SEntryEdit::write, C2SEntryEdit::read, C2S_MAX);

        for (EntryAction a : EntryAction.values()) {
            rt.rt(new C2SEntryAction(3, a, List.of("seaside_hut", "forest_tower"), "arg"), C2SEntryAction::write,
                    C2SEntryAction::read, C2S_MAX);
        }
        rt.rt(new C2SEntryAction(0, EntryAction.ENABLE, List.of(), ""), C2SEntryAction::write, C2SEntryAction::read,
                C2S_MAX);
        // ids 每项按字节限长：英文填满 256 条 × 96 字节，arg 用中文填到 1024 字节
        rt.rt(new C2SEntryAction(Integer.MAX_VALUE, EntryAction.PURGE, many(C2SEntryAction.MAX_IDS, ascii(96)),
                cjk(341) + "a"), C2SEntryAction::write, C2SEntryAction::read, C2S_MAX);
        // 中文填到同样的 96 字节（32 个字），体积照样要小于上限
        rt.rt(new C2SEntryAction(1, EntryAction.DELETE, many(C2SEntryAction.MAX_IDS, cjk(32)), cjk(341) + "a"),
                C2SEntryAction::write, C2SEntryAction::read, C2S_MAX);

        rt.rt(new C2SBatchEdit(0, List.of(), ""), C2SBatchEdit::write, C2SBatchEdit::read, C2S_MAX);
        rt.rt(new C2SBatchEdit(Integer.MAX_VALUE, many(C2SBatchEdit.MAX_IDS, ascii(64)),
                cjk(C2SBatchEdit.MAX_JSON_BYTES / 3) + "ab"), C2SBatchEdit::write, C2SBatchEdit::read, C2S_MAX);
        rt.rt(new C2SBatchEdit(1, many(C2SBatchEdit.MAX_IDS, cjk(21) + "a"),
                cjk(C2SBatchEdit.MAX_JSON_BYTES / 3) + "ab"), C2SBatchEdit::write, C2SBatchEdit::read, C2S_MAX);

        rt.rt(new C2SSaveRequest(0, saveFormMin()), C2SSaveRequest::write, C2SSaveRequest::read, C2S_MAX);
        rt.rt(new C2SSaveRequest(Integer.MAX_VALUE, saveFormMax()), C2SSaveRequest::write, C2SSaveRequest::read,
                C2S_MAX);

        for (TemplatePurpose p : TemplatePurpose.values()) {
            rt.rt(new C2STemplateRequest(7, "seaside_hut", "3f1c9a0d6b2e4f77", p), C2STemplateRequest::write,
                    C2STemplateRequest::read, C2S_MAX);
        }
        rt.rt(new C2STemplateRequest(Integer.MAX_VALUE, cjk(64), cjk(16), TemplatePurpose.DOWNLOAD),
                C2STemplateRequest::write, C2STemplateRequest::read, C2S_MAX);

        rt.rt(new C2STestPlace(0, "", 0, null, BlockPos.ZERO, null, null, PlaceMode.RULES, false),
                C2STestPlace::write, C2STestPlace::read, C2S_MAX);
        for (PlaceMode pm : PlaceMode.values()) {
            for (Rotation r : Rotation.values()) {
                for (Mirror m : Mirror.values()) {
                    rt.rt(new C2STestPlace(9, "hut", 4, "{}", new BlockPos(1, 2, 3), r, m, pm, true),
                            C2STestPlace::write, C2STestPlace::read, C2S_MAX);
                }
            }
        }
        rt.rt(new C2STestPlace(Integer.MAX_VALUE, cjk(64), Integer.MAX_VALUE, cjk(C2STestPlace.MAX_JSON_BYTES / 3),
                new BlockPos(-30000000, -64, 29999999), Rotation.COUNTERCLOCKWISE_90, Mirror.FRONT_BACK,
                PlaceMode.FORCE, true), C2STestPlace::write, C2STestPlace::read, C2S_MAX);

        rt.rt(new C2SUndo(1), C2SUndo::write, C2SUndo::read, C2S_MAX);
        rt.rt(new C2SLocate(0, "", 0, false), C2SLocate::write, C2SLocate::read, C2S_MAX);
        rt.rt(new C2SLocate(Integer.MAX_VALUE, cjk(64), 30000, true), C2SLocate::write, C2SLocate::read, C2S_MAX);

        rt.rt(new C2SEstimate(0, "", 0, null, 256, false), C2SEstimate::write, C2SEstimate::read, C2S_MAX);
        rt.rt(new C2SEstimate(Integer.MAX_VALUE, cjk(64), Integer.MAX_VALUE, cjk(C2SEstimate.MAX_JSON_BYTES / 3), 8192,
                true), C2SEstimate::write, C2SEstimate::read, C2S_MAX);

        rt.rt(new C2SCancel(Integer.MAX_VALUE), C2SCancel::write, C2SCancel::read, C2S_MAX);
        for (LookupKind k : LookupKind.values()) {
            rt.rt(new C2SLookup(11, k), C2SLookup::write, C2SLookup::read, C2S_MAX);
        }
        for (UploadKind k : UploadKind.values()) {
            rt.rt(new C2SUploadBegin(1, 2, k, "x.nbt", 1024, "da39a3ee5e6b4b0d3255bfef95601890afd80709"),
                    C2SUploadBegin::write, C2SUploadBegin::read, C2S_MAX);
        }
        rt.rt(new C2SUploadBegin(Integer.MAX_VALUE, Integer.MAX_VALUE, UploadKind.TEMPLATE_FILE, cjk(128),
                Integer.MAX_VALUE, cjk(40)), C2SUploadBegin::write, C2SUploadBegin::read, C2S_MAX);
        rt.rt(new C2SUploadPart(0, 0, new byte[0]), C2SUploadPart::write, C2SUploadPart::read, C2S_MAX);
        rt.rt(new C2SUploadPart(Integer.MAX_VALUE, Integer.MAX_VALUE, data(C2SUploadPart.MAX_DATA)),
                C2SUploadPart::write, C2SUploadPart::read, C2S_MAX);

        for (CategoryOp op : CategoryOp.values()) {
            rt.rt(new C2SCategoryOp(3, op, "村落", ""), C2SCategoryOp::write, C2SCategoryOp::read, C2S_MAX);
        }
        rt.rt(new C2SCategoryOp(Integer.MAX_VALUE, CategoryOp.RENAME, cjk(C2SCategoryOp.MAX_BYTES / 3),
                cjk(C2SCategoryOp.MAX_BYTES / 3)), C2SCategoryOp::write, C2SCategoryOp::read, C2S_MAX);
        rt.rt(new pers.roinflam.structworkshop.net.c2s.C2SContainers(0, ""),
                pers.roinflam.structworkshop.net.c2s.C2SContainers::write,
                pers.roinflam.structworkshop.net.c2s.C2SContainers::read, C2S_MAX);
        rt.rt(new pers.roinflam.structworkshop.net.c2s.C2SContainers(Integer.MAX_VALUE, "a".repeat(64)),
                pers.roinflam.structworkshop.net.c2s.C2SContainers::write,
                pers.roinflam.structworkshop.net.c2s.C2SContainers::read, C2S_MAX);
        for (RemapSource src : RemapSource.values()) {
            rt.rt(new C2SRemapProbe(0, src, List.of()), C2SRemapProbe::write, C2SRemapProbe::read, C2S_MAX);
            rt.rt(new C2SRemapApply(0, src, List.of(), "", 0), C2SRemapApply::write, C2SRemapApply::read, C2S_MAX);
        }
        List<String> longNames = many(C2SRemapProbe.MAX_NAMES, cjk(C2SRemapProbe.MAX_NAME_BYTES / 3));
        rt.rt(new C2SRemapProbe(Integer.MAX_VALUE, RemapSource.IMPORT_FILES, longNames), C2SRemapProbe::write,
                C2SRemapProbe::read, C2S_MAX);
        // 名字占满后规则表只剩 30000 - 24576 字节；合计正好到上限能发
        String rest = ascii(C2SRemapApply.MAX_INLINE_BYTES - C2SRemapApply.inlineBytes(longNames, ""));
        rt.rt(new C2SRemapApply(Integer.MAX_VALUE, RemapSource.ENTRIES, longNames, rest, Integer.MAX_VALUE),
                C2SRemapApply::write, C2SRemapApply::read, C2S_MAX);
        rt.rt(new C2SRemapApply(5, RemapSource.IMPORT_FILES, List.of("a.nbt"),
                ascii(C2SRemapApply.MAX_INLINE_BYTES - 5), 0), C2SRemapApply::write, C2SRemapApply::read, C2S_MAX);
        expectThrows(EncoderException.class, "名字和规则合计超过 30000 字节",
                () -> new C2SRemapApply(1, RemapSource.ENTRIES, longNames, rest + "a", 0).write(buf()));
        expectThrows(EncoderException.class, "超过 32 个名字",
                () -> new C2SRemapProbe(1, RemapSource.ENTRIES, many(C2SRemapProbe.MAX_NAMES + 1, "a")).write(buf()));
        expectThrows(DecoderException.class, "读端也查合计", () -> {
            FriendlyByteBuf b = buf();
            b.writeVarInt(1);
            b.writeEnum(RemapSource.ENTRIES);
            b.writeVarInt(longNames.size());
            for (String n : longNames) {
                NetIo.writeUtfBytes(b, n, C2SRemapProbe.MAX_NAME_BYTES);
            }
            NetIo.writeUtfBytes(b, rest + "a", C2SRemapApply.MAX_INLINE_BYTES);
            b.writeVarInt(0);
            C2SRemapApply.read(b);
        });

        rt.rt(new C2SNativeList(0), C2SNativeList::write, C2SNativeList::read, C2S_MAX);
        rt.rt(new C2SNativeList(Integer.MAX_VALUE), C2SNativeList::write, C2SNativeList::read, C2S_MAX);
        for (NativeKind k : NativeKind.values()) {
            rt.rt(new C2SNativeDetail(1, k, rl("x")), C2SNativeDetail::write, C2SNativeDetail::read, C2S_MAX);
        }
        rt.rt(new C2SNativeEdit(1, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, 0L, false, "{}"), C2SNativeEdit::write,
                C2SNativeEdit::read, C2S_MAX);
        rt.rt(new C2SNativeEdit(Integer.MAX_VALUE, NativeKind.SET, ResourceLocation.fromNamespaceAndPath("minecraft", "villages"),
                Long.MAX_VALUE, true, cjk(C2SNativeEdit.MAX_CHANGES_BYTES / 3)), C2SNativeEdit::write,
                C2SNativeEdit::read, C2S_MAX);
        for (NativeAction a : NativeAction.values()) {
            rt.rt(new C2SNativeAction(1, a, NativeKind.STRUCTURE, List.of(rl("a")), "", false), C2SNativeAction::write,
                    C2SNativeAction::read, C2S_MAX);
        }
        List<ResourceLocation> nativeIds = new ArrayList<>();
        for (int i = 0; i < C2SNativeAction.MAX_IDS; i++) {
            nativeIds.add(ResourceLocation.fromNamespaceAndPath("minecraft", ascii(50)));
        }
        // 341 个中文加一个字母正好 1024 字节
        rt.rt(new C2SNativeAction(Integer.MAX_VALUE, NativeAction.APPLY_TEMPLATE, NativeKind.POOL, nativeIds,
                cjk(341) + "a", true), C2SNativeAction::write, C2SNativeAction::read, C2S_MAX);
        rt.rt(new C2SNativeTemplates(1, null, "", 0), C2SNativeTemplates::write, C2SNativeTemplates::read, C2S_MAX);
        rt.rt(new C2SNativeTemplates(Integer.MAX_VALUE, rl("village_plains"), cjk(85) + "a", Integer.MAX_VALUE),
                C2SNativeTemplates::write, C2SNativeTemplates::read, C2S_MAX);
        rt.rt(new C2SNativePreview(1, rl("village_plains"), null, 0), C2SNativePreview::write,
                C2SNativePreview::read, C2S_MAX);
        rt.rt(new C2SNativePreview(Integer.MAX_VALUE, ResourceLocation.fromNamespaceAndPath("minecraft", ascii(200)),
                ResourceLocation.fromNamespaceAndPath("minecraft", ascii(200)), C2SNativePreview.MAX_VARIANT), C2SNativePreview::write,
                C2SNativePreview::read, C2S_MAX);
        rt.rt(new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, true), C2STerrainFitSet::write,
                C2STerrainFitSet::read, C2S_MAX);
        rt.rt(new C2STerrainFitSet(C2STerrainFitSet.WHAT_ENABLED, false), C2STerrainFitSet::write,
                C2STerrainFitSet::read, C2S_MAX);
        expectThrows(EncoderException.class, "超过 30000 字节",
                () -> new C2SNativeEdit(1, NativeKind.SET, rl("a"), 0, false, cjk(10001)).write(buf()));
        List<ResourceLocation> overIds = new ArrayList<>(nativeIds);
        overIds.add(rl("a"));
        expectThrows(EncoderException.class, "超过 256 个 ID",
                () -> new C2SNativeAction(1, NativeAction.RESET, NativeKind.SET, overIds, "", false).write(buf()));
        expectThrows(EncoderException.class, "参数超过 1024 字节",
                () -> new C2SNativeAction(1, NativeAction.RESET, NativeKind.SET, List.of(), cjk(341) + "ab", false)
                        .write(buf()));
    }

    /** 容器清单里最长的一项：方块 ID 和自带表都是 256 个字符的合法 ResourceLocation。 */
    static pers.roinflam.structworkshop.data.ContainerInfo containerMax(int i) {
        ResourceLocation block = ResourceLocation.fromNamespaceAndPath("m", "b".repeat(ContainerInfo_MAX - 2));
        String table = "t:" + "c".repeat(ContainerInfo_MAX - 2);
        return new pers.roinflam.structworkshop.data.ContainerInfo(new BlockPos(Integer.MAX_VALUE, i, 0), block,
                i % 2 == 0, Integer.MAX_VALUE, Integer.MAX_VALUE, table);
    }

    private static final int ContainerInfo_MAX = pers.roinflam.structworkshop.data.ContainerInfo.MAX_ID;

    private static void s2cSamples(Rt rt) {
        Limits big = new Limits(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MAX_VALUE, Integer.MAX_VALUE, true, false);
        rt.rt(new S2CHello("", new Limits(0, 0, 0, 0, 0, 0, false, true), 0, false), S2CHello::write, S2CHello::read,
                S2C_MAX);
        rt.rt(new S2CHello(SwIds.PROTOCOL, Limits.DEFAULT, 15, true), S2CHello::write, S2CHello::read, S2C_MAX);
        rt.rt(new S2CHello(cjk(8), big, Integer.MAX_VALUE, true), S2CHello::write, S2CHello::read, S2C_MAX);

        rt.rt(new S2CSelection(Level.OVERWORLD, null, null), S2CSelection::write, S2CSelection::read, S2C_MAX);
        rt.rt(new S2CSelection(Level.NETHER, new BlockPos(-5, 70, 9), null), S2CSelection::write, S2CSelection::read,
                S2C_MAX);
        rt.rt(new S2CSelection(Level.END, null, new BlockPos(-30000000, -64, 29999999)), S2CSelection::write,
                S2CSelection::read, S2C_MAX);
        rt.rt(new S2CSelection(Level.OVERWORLD, new BlockPos(1, 2, 3), new BlockPos(4, 5, 6)), S2CSelection::write,
                S2CSelection::read, S2C_MAX);

        rt.rt(new S2CLibraryList(0, 0L, 0, 0, List.of()), S2CLibraryList::write, S2CLibraryList::read, S2C_MAX);
        rt.rt(new S2CLibraryList(Integer.MAX_VALUE, Long.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
                summaries(S2CLibraryList.MAX_ENTRIES)), S2CLibraryList::write, S2CLibraryList::read, S2C_MAX);

        rt.rt(new S2CLibraryChanged(0L, List.of(), List.of(), List.of()), S2CLibraryChanged::write,
                S2CLibraryChanged::read, S2C_MAX);
        List<EntrySummary> upserted = new ArrayList<>();
        for (int i = 0; i < S2CLibraryChanged.MAX_UPSERTED; i++) {
            upserted.add(summaryMax());
        }
        List<RenamePair> renamed = new ArrayList<>();
        for (int i = 0; i < S2CLibraryChanged.MAX_RENAMED; i++) {
            renamed.add(new RenamePair(cjk(64), cjk(64)));
        }
        rt.rt(new S2CLibraryChanged(Long.MAX_VALUE, upserted, many(S2CLibraryChanged.MAX_REMOVED, cjk(64)), renamed),
                S2CLibraryChanged::write, S2CLibraryChanged::read, S2C_MAX);

        rt.rt(new S2CEntryDetail(0, "", 0, "", 0, List.of()), S2CEntryDetail::write, S2CEntryDetail::read, S2C_MAX);
        rt.rt(new S2CEntryDetail(Integer.MAX_VALUE, cjk(64), Integer.MAX_VALUE, cjk(S2CEntryDetail.MAX_JSON_CHARS),
                Integer.MAX_VALUE, errors(S2CEntryDetail.MAX_ERRORS)), S2CEntryDetail::write, S2CEntryDetail::read,
                S2C_MAX);

        for (EditStatus s : EditStatus.values()) {
            rt.rt(new S2CEditResult(2, s, "hut", 8, List.of(FieldError.error("placement.spacing", "valid.range", "a",
                    "1", "2")), List.of("placement.chance"), "{}", "Roinflam", 1_700_000_000_000L),
                    S2CEditResult::write, S2CEditResult::read, S2C_MAX);
        }
        rt.rt(new S2CEditResult(0, EditStatus.NOT_FOUND, "", 0, List.of(), List.of(), null, "", 0L),
                S2CEditResult::write, S2CEditResult::read, S2C_MAX);
        rt.rt(new S2CEditResult(Integer.MAX_VALUE, EditStatus.CONFLICT, cjk(64), Integer.MAX_VALUE,
                errors(S2CEditResult.MAX_ERRORS), many(S2CEditResult.MAX_CONFLICT_PATHS, cjk(128)),
                cjk(S2CEditResult.MAX_JSON_CHARS), cjk(32), Long.MAX_VALUE), S2CEditResult::write,
                S2CEditResult::read, S2C_MAX);

        for (SaveStatus s : SaveStatus.values()) {
            rt.rt(new S2CSaveResult(4, s, "hut", "hut_2", List.of()), S2CSaveResult::write, S2CSaveResult::read,
                    S2C_MAX);
        }
        rt.rt(new S2CSaveResult(Integer.MAX_VALUE, SaveStatus.INVALID, cjk(64), cjk(64),
                errors(S2CSaveResult.MAX_ERRORS)), S2CSaveResult::write, S2CSaveResult::read, S2C_MAX);

        for (TransferKind k : TransferKind.values()) {
            rt.rt(new S2CTransferBegin(1, 2, "3f1c9a0d6b2e4f77", k, "x.nbt", 4096, k == TransferKind.OUTLINE_ONLY ? 0
                    : 1, 12, 8, 15), S2CTransferBegin::write, S2CTransferBegin::read, S2C_MAX);
        }
        rt.rt(new S2CTransferBegin(Integer.MAX_VALUE, Integer.MAX_VALUE, cjk(16), TransferKind.EXPORT_FILE, cjk(128),
                Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE),
                S2CTransferBegin::write, S2CTransferBegin::read, S2C_MAX);
        rt.rt(new S2CTransferPart(0, 0, new byte[0]), S2CTransferPart::write, S2CTransferPart::read, S2C_MAX);
        rt.rt(new S2CTransferPart(Integer.MAX_VALUE, Integer.MAX_VALUE, data(S2CTransferPart.MAX_DATA)),
                S2CTransferPart::write, S2CTransferPart::read, S2C_MAX);
        rt.rt(new S2CTransferAbort(1, text("")), S2CTransferAbort::write, S2CTransferAbort::read, S2C_MAX);
        rt.rt(new S2CTransferAbort(Integer.MAX_VALUE, text(cjk(1000))), S2CTransferAbort::write,
                S2CTransferAbort::read, S2C_MAX);

        rt.rt(new S2CPlaceResult(0, new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false)),
                S2CPlaceResult::write, S2CPlaceResult::read, S2C_MAX);
        rt.rt(new S2CPlaceResult(Integer.MAX_VALUE, outcomeMax()), S2CPlaceResult::write, S2CPlaceResult::read,
                S2C_MAX);

        for (LocateStatus s : LocateStatus.values()) {
            rt.rt(new S2CLocateResult(6, s, List.of(new LocateHit(new BlockPos(-100, 64, 250), 270, true))),
                    S2CLocateResult::write, S2CLocateResult::read, S2C_MAX);
        }
        List<LocateHit> hits = new ArrayList<>();
        for (int i = 0; i < S2CLocateResult.MAX_HITS; i++) {
            hits.add(new LocateHit(new BlockPos(-30000000 + i, -64, 29999999 - i), Integer.MAX_VALUE - i, i % 2 == 0));
        }
        rt.rt(new S2CLocateResult(Integer.MAX_VALUE, LocateStatus.OK, hits), S2CLocateResult::write,
                S2CLocateResult::read, S2C_MAX);

        rt.rt(new S2CEstimateResult(0, estimateMin()), S2CEstimateResult::write, S2CEstimateResult::read, S2C_MAX);
        rt.rt(new S2CEstimateResult(Integer.MAX_VALUE, estimateMax()), S2CEstimateResult::write,
                S2CEstimateResult::read, S2C_MAX);
        {
            // 提示列表是后加在末尾的：没有这一段的旧格式照样能读，提示为空
            EstimateResult full = estimateMax();
            FriendlyByteBuf withHints = buf();
            full.write(withHints);
            FriendlyByteBuf noHints = buf();
            full.withHints(List.of()).write(noHints);
            noHints.writerIndex(noHints.writerIndex() - 1);
            EstimateResult old = EstimateResult.read(noHints);
            check(old.hints().isEmpty() && old.points().equals(full.points()) && !noHints.isReadable(),
                    "不带提示的旧格式估算结果应能读回、提示为空");
            check(EstimateResult.read(withHints).hints().size() == EstimateResult.MAX_HINTS, "提示条数读回不对");
        }

        for (LookupKind k : LookupKind.values()) {
            rt.rt(new S2CLookup(3, k, List.of(new LookupEntry("minecraft:chests/simple_dungeon", 3, "地牢"))),
                    S2CLookup::write, S2CLookup::read, S2C_MAX);
        }
        rt.rt(new S2CLookup(0, LookupKind.CATEGORIES, List.of()), S2CLookup::write, S2CLookup::read, S2C_MAX);
        List<LookupEntry> entries = new ArrayList<>();
        for (int i = 0; i < S2CLookup.MAX_ENTRIES; i++) {
            entries.add(new LookupEntry(ascii(60), Integer.MAX_VALUE, cjk(20)));
        }
        rt.rt(new S2CLookup(Integer.MAX_VALUE, LookupKind.LOOT_TABLES, entries), S2CLookup::write, S2CLookup::read,
                S2C_MAX);

        for (Phase p : Phase.values()) {
            rt.rt(new S2CProgress(8, p, 0.5f, Component.translatable("structworkshop.status.working", "a")),
                    S2CProgress::write, S2CProgress::read, S2C_MAX);
        }
        rt.rt(new S2CProgress(Integer.MAX_VALUE, Phase.ESTIMATE, 1.0f, text(cjk(1000))), S2CProgress::write,
                S2CProgress::read, S2C_MAX);

        for (ToastKind k : ToastKind.values()) {
            rt.rt(new S2CToast(k, text("已保存"), k.ordinal() % 2 == 0), S2CToast::write, S2CToast::read, S2C_MAX);
        }
        rt.rt(new S2CToast(ToastKind.WARN, text(cjk(1000)), true), S2CToast::write, S2CToast::read, S2C_MAX);

        for (OpenScreen s : OpenScreen.values()) {
            rt.rt(new S2COpenScreen(s, null), S2COpenScreen::write, S2COpenScreen::read, S2C_MAX);
            rt.rt(new S2COpenScreen(s, "seaside_hut"), S2COpenScreen::write, S2COpenScreen::read, S2C_MAX);
        }
        rt.rt(new S2COpenScreen(OpenScreen.LIBRARY, cjk(64)), S2COpenScreen::write, S2COpenScreen::read, S2C_MAX);

        for (ReqError e : ReqError.values()) {
            rt.rt(new S2CRequestFailed(12, e, Component.translatable("structworkshop.status.busy")),
                    S2CRequestFailed::write, S2CRequestFailed::read, S2C_MAX);
        }
        rt.rt(new S2CRequestFailed(Integer.MAX_VALUE, ReqError.ERROR, text(cjk(1000))), S2CRequestFailed::write,
                S2CRequestFailed::read, S2C_MAX);

        rt.rt(new S2CCategories(false, List.of(), List.of()), S2CCategories::write, S2CCategories::read, S2C_MAX);
        List<String> fullTable = new ArrayList<>();
        for (int i = 0; i < S2CCategories.MAX_CUSTOM; i++) {
            fullTable.add(cjk(S2CCategories.MAX_CHARS - 3) + String.format("%03d", i));
        }
        List<S2CCategories.Renamed> renames = new ArrayList<>();
        for (int i = 0; i < S2CCategories.MAX_RENAMED; i++) {
            renames.add(new S2CCategories.Renamed(cjk(S2CCategories.MAX_CHARS), i % 2 == 0 ? "" : "@house"));
        }
        rt.rt(new S2CCategories(true, fullTable, renames), S2CCategories::write, S2CCategories::read, S2C_MAX);
        for (CategoryStatus st : CategoryStatus.values()) {
            rt.rt(new S2CCategoryResult(4, st, "海边", 1, 0), S2CCategoryResult::write, S2CCategoryResult::read,
                    S2C_MAX);
        }
        rt.rt(new S2CCategoryResult(Integer.MAX_VALUE, CategoryStatus.PARTIAL, cjk(S2CCategoryResult.MAX_CHARS),
                Integer.MAX_VALUE, Integer.MAX_VALUE), S2CCategoryResult::write, S2CCategoryResult::read, S2C_MAX);
        rt.rt(new S2CContainers(0, "", "", 0, List.of()), S2CContainers::write, S2CContainers::read, S2C_MAX);
        List<pers.roinflam.structworkshop.data.ContainerInfo> full = new ArrayList<>();
        for (int i = 0; i < S2CContainers.MAX_ITEMS; i++) {
            full.add(containerMax(i));
        }
        rt.rt(new S2CContainers(Integer.MAX_VALUE, "a".repeat(64), "0123456789abcdef", Integer.MAX_VALUE, full),
                S2CContainers::write, S2CContainers::read, S2C_MAX);
        List<pers.roinflam.structworkshop.data.ContainerInfo> over = new ArrayList<>(full);
        over.add(containerMax(0));
        try {
            new S2CContainers(1, "a", "0123456789abcdef", over.size(), over).write(buf());
            throw new GameTestAssertException("超过 1024 项的容器清单写端应抛异常");
        } catch (EncoderException expected) {
            // 写端拦住
        }
        remapS2cSamples(rt);
    }

    /** 缺失方块的两个回包（设计 15.5 第 42、44 号）：空的、填满的、各种状态，填满的也在 1 MB 以内。 */
    private static void remapS2cSamples(Rt rt) {
        rt.rt(new S2CRemapProbe(0, RemapSource.IMPORT_FILES, List.of(), List.of(), 0), S2CRemapProbe::write,
                S2CRemapProbe::read, S2C_MAX);
        List<ProbeItem> items = new ArrayList<>();
        for (int i = 0; i < S2CRemapProbe.MAX_ITEMS; i++) {
            items.add(i % 2 == 0 ? new ProbeItem(cjk(ProbeItem.MAX_NAME), true, "", Integer.MAX_VALUE,
                    Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE)
                    : ProbeItem.failed(cjk(ProbeItem.MAX_NAME), ascii(ProbeItem.MAX_ERROR)));
        }
        RemapAction[] acts = RemapAction.values();
        List<MissingKind> kinds = new ArrayList<>();
        for (int i = 0; i < S2CRemapProbe.MAX_KINDS; i++) {
            RemapAction a = i % 4 == 0 ? RemapAction.KEEP : RemapAction.REPLACE;
            if (i % 4 == 1) {
                a = RemapAction.VOID;
            }
            kinds.add(new MissingKind(cjk(MissingKind.MAX_NAME), Integer.MAX_VALUE, Integer.MAX_VALUE, a,
                    a == RemapAction.REPLACE ? ResourceLocation.fromNamespaceAndPath("m", "b".repeat(MissingKind.MAX_ID - 2)) : null));
        }
        check(acts.length == 3, "处理只有三种");
        rt.rt(new S2CRemapProbe(Integer.MAX_VALUE, RemapSource.ENTRIES, items, kinds, Integer.MAX_VALUE),
                S2CRemapProbe::write, S2CRemapProbe::read, S2C_MAX);
        List<MissingKind> overKinds = new ArrayList<>(kinds);
        overKinds.add(kinds.get(0));
        expectThrows(EncoderException.class, "超过 512 种",
                () -> new S2CRemapProbe(1, RemapSource.ENTRIES, List.of(), overKinds, 0).write(buf()));
        expectThrows(IllegalArgumentException.class, "换成不带目标",
                () -> new MissingKind("a", 1, 1, RemapAction.REPLACE, null));
        // 格数相加超过 int 时夹到上限（15.9 的 3-9）
        check(MissingKind.of("a", 5L * Integer.MAX_VALUE, 3, null).blocks() == Integer.MAX_VALUE
                && ProbeItem.of("a", 1, 1, 1, 1L << 40, 1, 1L << 40).missingBlocks() == Integer.MAX_VALUE,
                "格数应夹到 int 上限");

        for (RemapStatus st : RemapStatus.values()) {
            rt.rt(S2CRemapResult.rejected(3, st, st == RemapStatus.INVALID_RULE ? "somemod:lamp" : ""),
                    S2CRemapResult::write, S2CRemapResult::read, S2C_MAX);
        }
        List<RemapItem> results = new ArrayList<>();
        for (int i = 0; i < S2CRemapResult.MAX_ITEMS; i++) {
            results.add(new RemapItem(cjk(RemapItem.MAX_NAME), i % 2 == 0, ascii(RemapItem.MAX_ID),
                    ascii(RemapItem.MAX_ERROR), many(RemapItem.MAX_ARGS, cjk(RemapItem.MAX_ARG)), Integer.MAX_VALUE));
        }
        rt.rt(new S2CRemapResult(Integer.MAX_VALUE, RemapStatus.OK, cjk(S2CRemapResult.MAX_BAD_RULE), results,
                Integer.MAX_VALUE, Integer.MAX_VALUE), S2CRemapResult::write, S2CRemapResult::read, S2C_MAX);
        RemapItem clipped = RemapItem.of("n".repeat(999), true, "i".repeat(99), "", many(6, "x".repeat(999)), -1);
        check(clipped.name().length() == RemapItem.MAX_NAME && clipped.args().size() == RemapItem.MAX_ARGS
                && clipped.args().get(0).length() == RemapItem.MAX_ARG && clipped.strippedCommandBlocks() == 0,
                "超长字段应截到包的上限：" + clipped.args().size());

        List<NsLabel> labels = new ArrayList<>();
        for (int i = 0; i < S2CNativeList.MAX_NAMESPACES; i++) {
            labels.add(new NsLabel(cjk(NsLabel.MAX), cjk(NsLabel.MAX)));
        }
        List<NativeSetSummary> fullSets = new ArrayList<>();
        for (int i = 0; i < S2CNativeList.MAX_SETS; i++) {
            fullSets.add(setSummaryMax(i));
        }
        List<NativeStructureSummary> fullStructures = new ArrayList<>();
        for (int i = 0; i < S2CNativeList.MAX_STRUCTURES; i++) {
            fullStructures.add(structSummaryMax(i));
        }
        rt.rt(new S2CNativeList(0, 0L, 0, 1, List.of(), List.of(), List.of(), List.of()), S2CNativeList::write,
                S2CNativeList::read, S2C_MAX);
        rt.rt(new S2CNativeList(Integer.MAX_VALUE, Long.MAX_VALUE, 0, Integer.MAX_VALUE, labels, fullSets,
                fullStructures, orphans(S2CNativeList.MAX_ORPHANS)), S2CNativeList::write, S2CNativeList::read,
                S2C_MAX);

        for (NativeKind k : NativeKind.values()) {
            rt.rt(new S2CNativeDetail(1, k, rl("x"), 0L, "{}"), S2CNativeDetail::write, S2CNativeDetail::read,
                    S2C_MAX);
        }
        rt.rt(new S2CNativeDetail(Integer.MAX_VALUE, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, Long.MAX_VALUE,
                cjk(S2CNativeDetail.MAX_JSON_CHARS / 3)), S2CNativeDetail::write, S2CNativeDetail::read, S2C_MAX);

        for (NativeEditStatus st : NativeEditStatus.values()) {
            rt.rt(new S2CNativeEditResult(1, st, NativeKind.STRUCTURE, rl("x"), 0L, List.of(), List.of(), null,
                    List.of(), "", 0L), S2CNativeEditResult::write, S2CNativeEditResult::read, S2C_MAX);
            rt.rt(new S2CNativeEditResult(Integer.MAX_VALUE, st, NativeKind.SET,
                    ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)), Long.MAX_VALUE,
                    errors(S2CNativeEditResult.MAX_ERRORS),
                    many(S2CNativeEditResult.MAX_CONFLICT_PATHS, cjk(S2CNativeEditResult.MAX_PATH_CHARS)), cjk(60000),
                    many(S2CNativeEditResult.MAX_RESTART_PATHS, ascii(S2CNativeEditResult.MAX_RESTART_CHARS)),
                    cjk(S2CNativeEditResult.MAX_BY), Long.MAX_VALUE), S2CNativeEditResult::write,
                    S2CNativeEditResult::read, S2C_MAX);
        }
        // 原版最长的模板路径（77 字符）和客户端造的超长键，经服务端组包后要编得出去
        String longWeight = "weights.minecraft:village/savanna/zombie/town_centers/savanna_meeting_point_1";
        S2CNativeEditResult folded = NativeNet.editResult(new C2SNativeEdit(3, NativeKind.POOL,
                        rl("village/savanna/zombie/town_centers"), 0L, false, "{}"),
                new EditResult(NativeEditStatus.CONFLICT, 5L, List.of(), List.of("weights." + ascii(200)), null,
                        List.of(longWeight, "weights.minecraft:short")), "", 0L);
        check(folded.restartPaths().equals(List.of("weights", "weights.minecraft:short")),
                "超长的重启路径应折成 weights，实际 " + folded.restartPaths());
        check(folded.conflictPaths().equals(List.of("weights")), "超长的冲突路径应折成 weights");
        rt.rt(folded, S2CNativeEditResult::write, S2CNativeEditResult::read, S2C_MAX);

        rt.rt(new S2CNativeChanged(0L, List.of(), List.of(), List.of()), S2CNativeChanged::write,
                S2CNativeChanged::read, S2C_MAX);
        rt.rt(new S2CNativeChanged(Long.MAX_VALUE, fullSets, fullStructures, orphans(S2CNativeChanged.MAX_ORPHANS)),
                S2CNativeChanged::write, S2CNativeChanged::read, S2C_MAX);

        rt.rt(new S2CNativeState(false, (byte) 3, true, 0L, NativeGlobal.DEFAULT, 0, 0), S2CNativeState::write,
                S2CNativeState::read, S2C_MAX);
        rt.rt(new S2CNativeState(true, S2CNativeState.REASON_NONE, false, Long.MAX_VALUE, globalMax(),
                Integer.MAX_VALUE, Integer.MAX_VALUE), S2CNativeState::write, S2CNativeState::read, S2C_MAX);

        for (NativeActionStatus st : NativeActionStatus.values()) {
            rt.rt(new S2CNativeActionResult(1, st, "", List.of(), 0, 0), S2CNativeActionResult::write,
                    S2CNativeActionResult::read, S2C_MAX);
        }
        List<Component> lines = new ArrayList<>();
        for (int i = 0; i < S2CNativeActionResult.MAX_LINES; i++) {
            lines.add(text(cjk(200)));
        }
        rt.rt(new S2CNativeActionResult(Integer.MAX_VALUE, NativeActionStatus.OK, cjk(S2CNativeActionResult.MAX_ENTRY),
                lines, Integer.MAX_VALUE, Integer.MAX_VALUE), S2CNativeActionResult::write,
                S2CNativeActionResult::read, S2C_MAX);

        for (ContentClass c : ContentClass.values()) {
            rt.rt(new S2CNativeTemplates(1, null, c, 0, 1, 0, List.of()), S2CNativeTemplates::write,
                    S2CNativeTemplates::read, S2C_MAX);
        }
        List<NativeTemplateInfo> templates = new ArrayList<>();
        for (int i = 0; i < S2CNativeTemplates.MAX_ITEMS; i++) {
            templates.add(templateInfoMax(i));
        }
        rt.rt(new S2CNativeTemplates(Integer.MAX_VALUE, rl("village_plains"), ContentClass.JIGSAW, Integer.MAX_VALUE,
                Integer.MAX_VALUE, Integer.MAX_VALUE, templates), S2CNativeTemplates::write, S2CNativeTemplates::read,
                S2C_MAX);

        for (int i = 0; i < 8; i++) {
            rt.rt(new S2CTerrainFitState((i & 1) != 0, (i & 2) != 0, (byte) ((i & 4) != 0 ? 17 : 0)),
                    S2CTerrainFitState::write, S2CTerrainFitState::read, S2C_MAX);
        }
    }

    private static NativeSetSummary setSummaryMax(int i) {
        PlacementKind[] kinds = PlacementKind.values();
        return new NativeSetSummary(ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)), kinds[i % kinds.length],
                ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)), Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
                Integer.MAX_VALUE, 0.125f, Integer.MAX_VALUE, 7);
    }

    private static NativeStructureSummary structSummaryMax(int i) {
        FitChoice[] fits = FitChoice.values();
        ContentClass[] classes = ContentClass.values();
        List<ResourceLocation> sets = new ArrayList<>();
        for (int j = 0; j < NativeStructureSummary.MAX_SETS; j++) {
            sets.add(ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)));
        }
        return new NativeStructureSummary(ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)),
                ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)), classes[i % classes.length], sets, Integer.MAX_VALUE,
                Integer.MAX_VALUE, i % 2 == 0, cjk(NativeStructureSummary.MAX_REPLACED_BY), Integer.MAX_VALUE,
                fits[i % fits.length], i % 2 == 1, 15);
    }

    /** 双数带池、权重 -1（varint 写负数 5 字节），单数不带池、权重 150。 */
    private static NativeTemplateInfo templateInfoMax(int i) {
        TemplateState[] states = TemplateState.values();
        boolean pooled = i % 2 == 0;
        return new NativeTemplateInfo(ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)), Integer.MAX_VALUE,
                Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
                pooled ? ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60)) : null, pooled ? -1 : 150,
                cjk(NativeTemplateInfo.MAX_ENTRY), states[i % states.length]);
    }

    private static NativeGlobal globalMax() {
        return new NativeGlobal(8f, false, true, true, true, many(NativeGlobal.MAX_MODS, cjk(NativeGlobal.MAX_MOD_CHARS)));
    }

    private static List<OrphanInfo> orphans(int n) {
        NativeKind[] kinds = NativeKind.values();
        List<OrphanInfo> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new OrphanInfo(kinds[i % kinds.length], ResourceLocation.fromNamespaceAndPath("minecraft", ascii(60))));
        }
        return out;
    }

    /** 摘要交替取最大和最小，条数由调用方定。 */
    private static List<EntrySummary> summaries(int n) {
        List<EntrySummary> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(i % 2 == 0 ? summaryMax() : summaryMin());
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 测试：包
    // ------------------------------------------------------------------

    /** 客户端 → 服务端 29 个包：往返相等、再写字节相同、最大样本小于 32767 字节。 */
    @GameTest(template = EMPTY)
    public static void c2sPacketsRoundTrip(GameTestHelper helper) {
        run(helper, () -> c2sSamples(new Rt()));
    }

    /** 服务端 → 客户端 31 个包：往返相等、再写字节相同、最大样本小于 1048576 字节。 */
    /** 每个包样本编码后的字节（十六进制，按样本顺序），导出线格式基准用。 */
    public static List<String> packetSampleBytes() {
        Rt rt = new Rt();
        rt.dump = new ArrayList<>();
        c2sSamples(rt);
        s2cSamples(rt);
        return rt.dump;
    }

    @GameTest(template = EMPTY)
    public static void s2cPacketsRoundTrip(GameTestHelper helper) {
        run(helper, () -> s2cSamples(new Rt()));
    }

    /** 样本覆盖了全部 60 个包，注册顺序和设计 7.1 / 7.2、15.5、17.7 的编号一致。 */
    @GameTest(template = EMPTY)
    public static void everyPacketIsCoveredAndOrdered(GameTestHelper helper) {
        run(helper, () -> {
            Rt rt = new Rt();
            c2sSamples(rt);
            s2cSamples(rt);
            List<Class<?>> registered = SwNetwork.registeredPackets();
            check(registered.size() == SwNetwork.PACKET_COUNT, "注册的包数 " + registered.size() + " != " + SwNetwork.PACKET_COUNT);
            String[] order = {"C2SSetPoint", "C2SSelectionOp", "C2SPanel", "C2SListRequest", "C2SEntryRequest",
                    "C2SEntryEdit", "C2SEntryAction", "C2SBatchEdit", "C2SSaveRequest", "C2STemplateRequest",
                    "C2STestPlace", "C2SUndo", "C2SLocate", "C2SEstimate", "C2SCancel", "C2SLookup",
                    "C2SUploadBegin", "C2SUploadPart", "S2CHello", "S2CSelection", "S2CLibraryList",
                    "S2CLibraryChanged", "S2CEntryDetail", "S2CEditResult", "S2CSaveResult", "S2CTransferBegin",
                    "S2CTransferPart", "S2CTransferAbort", "S2CPlaceResult", "S2CLocateResult", "S2CEstimateResult",
                    "S2CLookup", "S2CProgress", "S2CToast", "S2COpenScreen", "S2CRequestFailed", "C2SCategoryOp",
                    "S2CCategories", "S2CCategoryResult", "C2SContainers", "S2CContainers", "C2SRemapProbe",
                    "S2CRemapProbe", "C2SRemapApply", "S2CRemapResult", "C2SNativeList", "S2CNativeList",
                    "C2SNativeDetail", "S2CNativeDetail", "C2SNativeEdit", "S2CNativeEditResult", "S2CNativeChanged",
                    "S2CNativeState", "C2SNativeAction", "S2CNativeActionResult", "C2SNativeTemplates",
                    "S2CNativeTemplates", "C2STerrainFitSet", "S2CTerrainFitState", "C2SNativePreview"};
            for (int i = 0; i < order.length; i++) {
                check(registered.get(i).getSimpleName().equals(order[i]), "第 " + i + " 号应是 " + order[i]
                        + "，实际 " + registered.get(i).getSimpleName());
            }
            for (Class<?> c : registered) {
                check(rt.covered.contains(c), "没有样本覆盖 " + c.getSimpleName());
            }
            check(rt.covered.size() == SwNetwork.PACKET_COUNT, "样本类数 " + rt.covered.size() + " != " + SwNetwork.PACKET_COUNT);
            // 写成单独的类而不是新测试方法：清单类按方法集合定测试次序，多一个方法会挪动别的测试的摆位
            PacketBytes.checkAgainstBaseline();
        });
    }

    /** 列表填满时的体积：全部填满的 400 条摘要、256 条摘要的变更包也要在 1 MB 以内。 */
    @GameTest(template = EMPTY)
    public static void fullListsStayUnderS2cLimit(GameTestHelper helper) {
        run(helper, () -> {
            Rt rt = new Rt();
            List<EntrySummary> full = new ArrayList<>();
            for (int i = 0; i < S2CLibraryList.MAX_ENTRIES; i++) {
                full.add(summaryMax());
            }
            rt.rt(new S2CLibraryList(1, 1L, 0, 1, full), S2CLibraryList::write, S2CLibraryList::read, S2C_MAX);
        });
    }

    // ------------------------------------------------------------------
    // 测试：复合字段
    // ------------------------------------------------------------------

    @GameTest(template = EMPTY)
    public static void compositeFieldsRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            Rt rt = new Rt();
            rt.rt(Limits.DEFAULT, Limits::write, Limits::read, C2S_MAX);
            rt.rt(new Limits(0, 0, 0, 0, 0, 0, false, false), Limits::write, Limits::read, C2S_MAX);
            rt.rt(new Limits(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
                    Integer.MAX_VALUE, Integer.MAX_VALUE, true, true), Limits::write, Limits::read, C2S_MAX);

            rt.rt(summaryMin(), EntrySummary::write, EntrySummary::read, C2S_MAX);
            rt.rt(summaryMax(), EntrySummary::write, EntrySummary::read, C2S_MAX);
            for (PlacementMode m : PlacementMode.values()) {
                EntrySummary s = summaryMax();
                rt.rt(new EntrySummary(s.id(), s.name(), s.category(), s.tags(), s.author(), s.enabled(), s.size(),
                        s.blocks(), s.blockEntities(), s.entities(), s.hash(), m, s.spacing(), s.separation(),
                        s.chance(), s.dims(), s.flags(), s.modified(), s.revision(), s.created(), s.ringsCount(),
                        s.scale(), s.origin()),
                        EntrySummary::write, EntrySummary::read);
            }

            EntrySummary s0 = summaryMax();
            rt.rt(new EntrySummary(s0.id(), s0.name(), s0.category(), s0.tags(), s0.author(), s0.enabled(), s0.size(),
                    s0.blocks(), s0.blockEntities(), s0.entities(), s0.hash(), s0.mode(), s0.spacing(), s0.separation(),
                    s0.chance(), s0.dims(), s0.flags(), s0.modified(), s0.revision(), s0.created(), s0.ringsCount(),
                    0.25f, "template:minecraft:village/plains/houses/plains_small_house_1"), EntrySummary::write,
                    EntrySummary::read, C2S_MAX);

            rt.rt(new NsLabel("", ""), NsLabel::write, NsLabel::read, C2S_MAX);
            rt.rt(new NsLabel(cjk(NsLabel.MAX), cjk(NsLabel.MAX)), NsLabel::write, NsLabel::read, C2S_MAX);
            for (NativeKind k : NativeKind.values()) {
                rt.rt(new OrphanInfo(k, rl("x")), OrphanInfo::write, OrphanInfo::read, C2S_MAX);
            }
            rt.rt(new NativeSetSummary(rl("a"), PlacementKind.OTHER, rl("b"), 0, 0, 0, 0, 0f, 0, 0),
                    NativeSetSummary::write, NativeSetSummary::read, C2S_MAX);
            for (int i = 0; i < PlacementKind.values().length; i++) {
                rt.rt(setSummaryMax(i), NativeSetSummary::write, NativeSetSummary::read, C2S_MAX);
            }
            rt.rt(new NativeStructureSummary(rl("a"), rl("b"), ContentClass.CODE, List.of(), 0, 0, false, "", 0,
                    FitChoice.DEFAULT, false, 0), NativeStructureSummary::write, NativeStructureSummary::read, C2S_MAX);
            for (int i = 0; i < Math.max(FitChoice.values().length, ContentClass.values().length); i++) {
                rt.rt(structSummaryMax(i), NativeStructureSummary::write, NativeStructureSummary::read, C2S_MAX);
            }
            rt.rt(NativeGlobal.DEFAULT, NativeGlobal::write, NativeGlobal::read, C2S_MAX);
            rt.rt(globalMax(), NativeGlobal::write, NativeGlobal::read, C2S_MAX);
            for (int i = 0; i < Math.max(2, TemplateState.values().length); i++) {
                rt.rt(templateInfoMax(i), NativeTemplateInfo::write, NativeTemplateInfo::read, C2S_MAX);
            }
            rt.rt(new NativeTemplateInfo(rl("t"), 0, 0, 0, 0, 0, 0, null, -1, "", TemplateState.ORIGINAL),
                    NativeTemplateInfo::write, NativeTemplateInfo::read, C2S_MAX);

            rt.rt(new RenamePair("", ""), RenamePair::write, RenamePair::read, C2S_MAX);
            rt.rt(new RenamePair(cjk(64), cjk(64)), RenamePair::write, RenamePair::read, C2S_MAX);

            rt.rt(FieldError.error("", "valid.required"), FieldError::write, FieldError::read, C2S_MAX);
            rt.rt(FieldError.warning("placement.spacing", "valid.range", "placement.spacing", "1", "1000"),
                    FieldError::write, FieldError::read, C2S_MAX);
            rt.rt(errorMax(), FieldError::write, FieldError::read);

            rt.rt(saveFormMin(), SaveForm::write, SaveForm::read, C2S_MAX);
            rt.rt(saveFormMax(), SaveForm::write, SaveForm::read, C2S_MAX);
            for (Rarity r : Rarity.values()) {
                SaveForm f = saveFormMin();
                rt.rt(new SaveForm(f.id(), f.name(), f.description(), f.category(), f.tags(), f.air(), f.entities(),
                        f.ignore(), f.stripStructureBlocks(), 3, f.conflict(), f.generate(), r, f.place(), f.dims(),
                        f.biomes()), SaveForm::write, SaveForm::read, C2S_MAX);
            }

            for (PlaceStatus s : PlaceStatus.values()) {
                rt.rt(new PlaceOutcome(s, List.of(), null, s == PlaceStatus.PLACED), PlaceOutcome::write,
                        PlaceOutcome::read, S2C_MAX);
            }
            rt.rt(outcomeMax(), PlaceOutcome::write, PlaceOutcome::read, S2C_MAX);

            for (RejectReason r : RejectReason.values()) {
                rt.rt(new CheckLine(r, false, text("x=12")), CheckLine::write, CheckLine::read, S2C_MAX);
                rt.rt(new CheckLine(r, true, Component.translatable(r.langKey())), CheckLine::write,
                        CheckLine::read, S2C_MAX);
            }

            rt.rt(new LocateHit(BlockPos.ZERO, 0, false), LocateHit::write, LocateHit::read, S2C_MAX);
            rt.rt(new LocateHit(new BlockPos(-30000000, -64, 29999999), Integer.MAX_VALUE, true), LocateHit::write,
                    LocateHit::read, S2C_MAX);

            rt.rt(estimateMin(), EstimateResult::write, EstimateResult::read, S2C_MAX);
            rt.rt(estimateMax(), EstimateResult::write, EstimateResult::read, S2C_MAX);

            rt.rt(new LookupEntry("", 0, ""), LookupEntry::write, LookupEntry::read, S2C_MAX);
            rt.rt(new LookupEntry(cjk(256), Integer.MAX_VALUE, cjk(128)), LookupEntry::write, LookupEntry::read,
                    S2C_MAX);

            rt.rt(new SelectionBox(Level.OVERWORLD, null, null), SelectionBox::write, SelectionBox::read, S2C_MAX);
            rt.rt(new SelectionBox(Level.NETHER, new BlockPos(1, 2, 3), new BlockPos(-4, -5, -6)),
                    SelectionBox::write, SelectionBox::read, S2C_MAX);
            rt.rt(new SelectionBox(Level.END, new BlockPos(-30000000, -64, 29999999), null), SelectionBox::write,
                    SelectionBox::read, S2C_MAX);
        });
    }

    // ------------------------------------------------------------------
    // 测试：字节数限长、列表上限、越界枚举
    // ------------------------------------------------------------------

    @GameTest(template = EMPTY)
    public static void utfByteLimits(GameTestHelper helper) {
        run(helper, () -> {
            // 刚好 30000 字节的中文（10000 字符）可以过
            FriendlyByteBuf ok = buf();
            NetIo.writeUtfBytes(ok, cjk(10000), 30000);
            check(ok.readableBytes() == 30000 + 3, "字节数前缀应占 3 字节，实际总长 " + ok.readableBytes());
            check(NetIo.readUtfBytes(ok, 30000).equals(cjk(10000)), "30000 字节读回来不一样");
            check(ok.readableBytes() == 0, "读完还有剩余");

            // 多一个字符就写不出去：写端按字节数查，不是按字符数
            expectThrows(EncoderException.class, "30001 字节写出", () -> NetIo.writeUtfBytes(buf(),
                    cjk(10000) + "a", 30000));
            // 原版按字符数限：30000 个中文字符写得出去，却有 9 万字节，专用服解码时会被踢；这里留一条证据，
            // 说明为什么 C2S 的长文本不用 writeUtf
            FriendlyByteBuf vanilla = buf();
            vanilla.writeUtf(cjk(30000), 30000);
            check(vanilla.readableBytes() > C2S_MAX, "原版 writeUtf 应该能写出超过 32767 字节的内容");
            expectThrows(EncoderException.class, "C2SEntryEdit 写 30000 个中文字符",
                    () -> new C2SEntryEdit(1, "a", 1, false, cjk(30000), 0).write(buf()));
            expectThrows(EncoderException.class, "C2STestPlace 写超长补丁",
                    () -> new C2STestPlace(1, "a", 1, cjk(10001), BlockPos.ZERO, null, null, PlaceMode.RULES, false)
                            .write(buf()));
            expectThrows(EncoderException.class, "C2SEntryAction.arg 1025 字节",
                    () -> new C2SEntryAction(1, EntryAction.ENABLE, List.of(), cjk(341) + "ab").write(buf()));
            // 分类表：custom 超 512 条、名字超 32 字符、改名超 16 条，写端都抛异常
            List<String> tooMany = new ArrayList<>();
            for (int i = 0; i <= S2CCategories.MAX_CUSTOM; i++) {
                tooMany.add("c" + i);
            }
            expectThrows(EncoderException.class, "S2CCategories 513 条",
                    () -> new S2CCategories(true, tooMany, List.of()).write(buf()));
            expectThrows(EncoderException.class, "S2CCategories 33 字符的名字",
                    () -> new S2CCategories(true, List.of("a".repeat(33)), List.of()).write(buf()));
            List<S2CCategories.Renamed> tooManyRenames = new ArrayList<>();
            for (int i = 0; i <= S2CCategories.MAX_RENAMED; i++) {
                tooManyRenames.add(new S2CCategories.Renamed("a" + i, ""));
            }
            expectThrows(EncoderException.class, "S2CCategories 17 条改名",
                    () -> new S2CCategories(true, List.of(), tooManyRenames).write(buf()));
            expectThrows(EncoderException.class, "C2SCategoryOp.arg 97 字节",
                    () -> new C2SCategoryOp(1, CategoryOp.CREATE, "", cjk(32) + "a").write(buf()));

            // 空串、四字节字符
            FriendlyByteBuf empty = buf();
            NetIo.writeUtfBytes(empty, "", 10);
            check(NetIo.readUtfBytes(empty, 10).isEmpty(), "空串读回来不是空串");
            FriendlyByteBuf emo = buf();
            NetIo.writeUtfBytes(emo, emoji(), 4);
            check(NetIo.readUtfBytes(emo, 4).equals(emoji()), "四字节字符读回来不一样");
            expectThrows(EncoderException.class, "四字节字符超过 3 字节上限", () -> NetIo.writeUtfBytes(buf(), emoji(), 3));

            // 读端：声明的长度超限、为负、比剩下的数据多
            FriendlyByteBuf tooLong = buf();
            tooLong.writeVarInt(30001);
            expectThrows(DecoderException.class, "声明 30001 字节", () -> NetIo.readUtfBytes(tooLong, 30000));
            FriendlyByteBuf negative = buf();
            negative.writeVarInt(-1);
            expectThrows(DecoderException.class, "声明负长度", () -> NetIo.readUtfBytes(negative, 30000));
            FriendlyByteBuf truncated = buf();
            truncated.writeVarInt(100);
            truncated.writeBytes(new byte[10]);
            expectThrows(DecoderException.class, "数据不够", () -> NetIo.readUtfBytes(truncated, 30000));

            // 字节数组
            expectThrows(EncoderException.class, "C2SUploadPart 30001 字节",
                    () -> new C2SUploadPart(1, 0, data(30001)).write(buf()));
            FriendlyByteBuf bigPart = buf();
            bigPart.writeVarInt(1);
            bigPart.writeVarInt(0);
            bigPart.writeVarInt(30001);
            expectThrows(DecoderException.class, "读 C2SUploadPart 声明 30001 字节", () -> C2SUploadPart.read(bigPart));
            expectThrows(EncoderException.class, "S2CTransferPart 131073 字节",
                    () -> new S2CTransferPart(1, 0, data(131073)).write(buf()));
        });
    }

    /** SwNetwork 对外的两个字符串方法和 NetIo 一致（设计 12.2 规定的入口）。 */
    @GameTest(template = EMPTY)
    public static void swNetworkUtfBytesEntryPoints(GameTestHelper helper) {
        run(helper, () -> {
            FriendlyByteBuf b = buf();
            SwNetwork.writeUtfBytes(b, cjk(10000), 30000);
            check(SwNetwork.readUtfBytes(b, 30000).equals(cjk(10000)), "SwNetwork 的字节限长字符串往返不同");
            expectThrows(EncoderException.class, "SwNetwork.writeUtfBytes 超限",
                    () -> SwNetwork.writeUtfBytes(buf(), cjk(10001), 30000));
            FriendlyByteBuf tooLong = buf();
            tooLong.writeVarInt(30001);
            expectThrows(DecoderException.class, "SwNetwork.readUtfBytes 声明超限",
                    () -> SwNetwork.readUtfBytes(tooLong, 30000));
        });
    }

    @GameTest(template = EMPTY)
    public static void listCapsAndBadEnums(GameTestHelper helper) {
        run(helper, () -> {
            // 写端超上限抛 EncoderException
            expectThrows(EncoderException.class, "ids 257 条",
                    () -> new C2SEntryAction(1, EntryAction.DELETE, many(257, "a"), "").write(buf()));
            expectThrows(EncoderException.class, "批量 ids 257 条",
                    () -> new C2SBatchEdit(1, many(257, "a"), "{}").write(buf()));
            // ID 列表按字节限长：33 个中文是 99 字节，超过 96
            expectThrows(EncoderException.class, "ids 单项 99 字节",
                    () -> new C2SEntryAction(1, EntryAction.DELETE, List.of(cjk(33)), "").write(buf()));
            expectThrows(EncoderException.class, "批量 ids 单项 66 字节",
                    () -> new C2SBatchEdit(1, List.of(cjk(22)), "{}").write(buf()));
            expectThrows(EncoderException.class, "结构库一页 401 条", () -> new S2CLibraryList(1, 1L, 0, 1,
                    summaries(S2CLibraryList.MAX_ENTRIES + 1)).write(buf()));
            expectThrows(EncoderException.class, "id 超过 64 字符", () -> new C2SEntryRequest(1, ascii(65)).write(buf()));

            // 读端声明的条数超上限抛 DecoderException（不会先分配再检查）
            FriendlyByteBuf many = buf();
            many.writeVarInt(1);
            many.writeVarInt(EntryAction.DELETE.ordinal());
            many.writeVarInt(257);
            expectThrows(DecoderException.class, "读到 257 条 ids", () -> C2SEntryAction.read(many));

            // 越界的枚举序号抛 DecoderException，不是数组越界
            FriendlyByteBuf badEnum = buf();
            badEnum.writeVarInt(1);
            badEnum.writeVarInt(99);
            expectThrows(DecoderException.class, "LookupKind 序号 99", () -> C2SLookup.read(badEnum));
            FriendlyByteBuf negEnum = buf();
            negEnum.writeVarInt(1);
            negEnum.writeVarInt(-1);
            expectThrows(DecoderException.class, "LookupKind 序号 -1", () -> C2SLookup.read(negEnum));

            // 校验问题太多：写端只留前 MAX_ERRORS 条，不报错
            FriendlyByteBuf cut = buf();
            new S2CEntryDetail(1, "a", 1, "{}", 0, errors(40)).write(cut);
            S2CEntryDetail back = S2CEntryDetail.read(cut);
            check(back.errors().size() == S2CEntryDetail.MAX_ERRORS, "错误列表应被截到 " + S2CEntryDetail.MAX_ERRORS
                    + "，实际 " + back.errors().size());
            FriendlyByteBuf cut2 = buf();
            new S2CEditResult(1, EditStatus.INVALID, "a", 1, errors(40), many(40, "p"), null, "x", 0L).write(cut2);
            S2CEditResult back2 = S2CEditResult.read(cut2);
            check(back2.errors().size() == S2CEditResult.MAX_ERRORS && back2.conflictPaths().size()
                    == S2CEditResult.MAX_CONFLICT_PATHS, "S2CEditResult 的两个列表应被截到上限");
            FriendlyByteBuf cut3 = buf();
            new S2CSaveResult(1, SaveStatus.INVALID, "a", "b", errors(40)).write(cut3);
            check(S2CSaveResult.read(cut3).errors().size() == S2CSaveResult.MAX_ERRORS, "S2CSaveResult 应截到上限");
        });
    }

    // ------------------------------------------------------------------
    // 测试：客户端连接状态与请求登记
    // ------------------------------------------------------------------

    @GameTest(template = EMPTY)
    public static void clientSessionBasics(GameTestHelper helper) {
        run(helper, () -> {
            ClientSession.reset();
            try {
                check(!ClientSession.connected(), "刚重置应是未连接");
                check(ClientSession.limits().equals(Limits.DEFAULT), "未连接时上限应取默认值");
                for (Perm p : Perm.values()) {
                    check(!ClientSession.can(p), "未连接时不该有权限 " + p);
                }
                int a = ClientSession.nextReqId();
                int b = ClientSession.nextReqId();
                check(a >= 1 && b == a + 1, "reqId 应从 1 起递增：" + a + "," + b);

                int[] fired = {0};
                Runnable listener = () -> fired[0]++;
                ClientSession.addListener(listener);
                Limits custom = new Limits(100, 2000, 248, 64, 32, 4096, false, true);
                ClientSession.onHello(new S2CHello(SwIds.PROTOCOL, custom, Perm.VIEW.bit() | Perm.PLACE.bit(), true));
                check(ClientSession.connected(), "收到 Hello 后应是已连接");
                check(ClientSession.limits().equals(custom), "上限没记下");
                check(ClientSession.can(Perm.VIEW) && ClientSession.can(Perm.PLACE), "VIEW / PLACE 应有");
                check(!ClientSession.can(Perm.EDIT) && !ClientSession.can(Perm.ADMIN), "EDIT / ADMIN 不该有");
                check(ClientSession.dedicated(), "专用服标记没记下");
                check(fired[0] == 1, "监听者应被调用一次，实际 " + fired[0]);

                ClientSession.onHello(new S2CHello(SwIds.PROTOCOL, custom, Perm.ADMIN.bit(), false));
                check(!ClientSession.can(Perm.VIEW) && ClientSession.can(Perm.ADMIN) && !ClientSession.dedicated(),
                        "权限位变化后应整体替换");
                check(fired[0] == 2, "权限变化也应通知监听者");

                ClientSession.reset();
                check(!ClientSession.connected() && !ClientSession.can(Perm.ADMIN), "重置后应回到未连接");
                check(fired[0] == 3, "断开应通知监听者");
                ClientSession.removeListener(listener);
            } finally {
                ClientSession.reset();
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void clientRequestsDispatch(GameTestHelper helper) {
        run(helper, () -> {
            ClientRequests.reset();
            try {
                List<Object> got = new ArrayList<>();

                // 进度和未完成的估算：回调保留；完成的估算：交完移除
                int r1 = 9001;
                ClientRequests.listen(r1, got::add);
                check(ClientRequests.dispatch(r1, new S2CProgress(r1, Phase.ESTIMATE, 0.3f, text("a"))),
                        "进度应有人认领");
                check(ClientRequests.pendingCount() == 1, "进度之后回调应保留");
                check(ClientRequests.dispatch(r1, new S2CEstimateResult(r1, estimateMin())), "中间结果应有人认领");
                check(ClientRequests.pendingCount() == 1, "done = false 的估算之后回调应保留");
                EstimateResult done = estimateMax();
                check(ClientRequests.dispatch(r1, new S2CEstimateResult(r1, done)), "最后一次估算应有人认领");
                check(ClientRequests.pendingCount() == 0, "done = true 之后回调应移除");
                check(got.size() == 3, "回调应收到 3 次，实际 " + got.size());
                check(!ClientRequests.dispatch(r1, new S2CEstimateResult(r1, done)), "移除后不应再有人认领");

                // 失败回包：交完移除
                int r2 = 9002;
                ClientRequests.listen(r2, got::add);
                check(ClientRequests.dispatch(r2, new S2CRequestFailed(r2, ReqError.BUSY, text("忙"))),
                        "失败回包应有人认领");
                check(ClientRequests.pendingCount() == 0, "失败回包交完应移除");

                // 普通回包：交完移除
                int r3 = 9003;
                ClientRequests.listen(r3, got::add);
                check(ClientRequests.dispatch(r3, new S2CPlaceResult(r3, new PlaceOutcome(PlaceStatus.PLACED,
                        List.of(), null, true))), "试放回包应有人认领");
                check(ClientRequests.pendingCount() == 0, "试放回包交完应移除");

                // 取消之后迟到的回包直接丢掉（算已处理，不转交接收接口）；进度不清记号，最终回包清掉记号
                int r4 = 9004;
                int before = got.size();
                ClientRequests.listen(r4, got::add);
                ClientRequests.cancel(r4);
                check(ClientRequests.pendingCount() == 0, "取消后回调应移除");
                check(ClientRequests.dispatch(r4, new S2CProgress(r4, Phase.LOCATE, 0.5f, text("a"))),
                        "取消后迟到的进度应被丢掉");
                check(ClientRequests.dispatch(r4, new S2CRequestFailed(r4, ReqError.ERROR, text("x"))),
                        "取消后迟到的结果应被丢掉");
                check(got.size() == before, "取消后回调不该再被调用");
                check(!ClientRequests.dispatch(r4, new S2CRequestFailed(r4, ReqError.ERROR, text("x"))),
                        "最终回包之后记号应清掉");
                // 没登记过的 reqId 取消了也不留记号
                ClientRequests.cancel(9100);
                check(!ClientRequests.dispatch(9100, new S2CRequestFailed(9100, ReqError.ERROR, text("x"))),
                        "没登记过的请求取消后不该吞掉别人的回包");
                // 取消记号有上限：超出后最早的那个被挤掉
                for (int i = 0; i < 300; i++) {
                    ClientRequests.listen(20000 + i, got::add);
                    ClientRequests.cancel(20000 + i);
                }
                check(!ClientRequests.dispatch(20000, new S2CRequestFailed(20000, ReqError.ERROR, text("x"))),
                        "最早的取消记号应已被挤掉");
                check(ClientRequests.dispatch(20299, new S2CRequestFailed(20299, ReqError.ERROR, text("x"))),
                        "最近的取消记号应还在");

                // 回调里抛异常：吞掉，照样算有人认领并移除
                int r5 = 9005;
                ClientRequests.listen(r5, o -> {
                    throw new IllegalStateException("回调故意抛异常");
                });
                check(ClientRequests.dispatch(r5, new S2CRequestFailed(r5, ReqError.ERROR, text("x"))),
                        "回调抛异常也应算认领");
                check(ClientRequests.pendingCount() == 0, "回调抛异常后也应移除");

                // 没登记过的 reqId
                check(!ClientRequests.dispatch(123456, new S2CRequestFailed(123456, ReqError.ERROR, text("x"))),
                        "没登记的 reqId 不该有人认领");

                // 登出清空
                ClientRequests.listen(9006, got::add);
                ClientRequests.listen(9007, got::add);
                ClientRequests.listen(9008, got::add);
                ClientRequests.cancel(9008);
                ClientRequests.reset();
                check(ClientRequests.pendingCount() == 0, "reset 后应清空");
                check(!ClientRequests.dispatch(9008, new S2CRequestFailed(9008, ReqError.ERROR, text("x"))),
                        "reset 后取消记号也应清空");
            } finally {
                ClientRequests.reset();
            }
        });
    }

    // ------------------------------------------------------------------
    // 测试：参数文件 JSON（EntryCodecs）
    // ------------------------------------------------------------------

    private static String firstDiff(String a, String b) {
        String[] x = a.split("\n", -1);
        String[] y = b.split("\n", -1);
        int n = Math.min(x.length, y.length);
        for (int i = 0; i < n; i++) {
            if (!x[i].equals(y[i])) {
                return "第 " + (i + 1) + " 行\n期望 " + x[i] + "\n实际 " + y[i];
            }
        }
        return "行数不同：" + x.length + " vs " + y.length;
    }

    /** 设计 4.2 的例子读入再写出逐字相同，读入没有任何警告，没有未知键。 */
    @GameTest(template = EMPTY)
    public static void entryExampleIsStable(GameTestHelper helper) {
        run(helper, () -> {
            EntryCodecs.ReadResult r = EntryCodecs.readJson(EXAMPLE);
            check(r.warnings().isEmpty(), "例子读入不该有警告：" + r.warnings());
            check(r.unknownTopLevel().size() == 0, "例子里没有未知的顶层键");
            String out = EntryCodecs.writeJson(r.entry(), r.unknownTopLevel());
            check(out.equals(EXAMPLE), "写出来和设计 4.2 的例子不同：" + firstDiff(EXAMPLE, out));
            // 再来一轮
            EntryCodecs.ReadResult r2 = EntryCodecs.readJson(out);
            check(r2.entry().equals(r.entry()), "第二次读入和第一次不同");
            check(EntryCodecs.writeJson(r2.entry(), r2.unknownTopLevel()).equals(out), "第二次写出和第一次不同");
            // NBT 也走同一个 Codec
            Tag tag = EntryCodecs.toNbt(EntryCodecs.CODEC, r.entry());
            StructureEntry fromNbt = EntryCodecs.fromNbt(EntryCodecs.CODEC, tag);
            check(fromNbt.equals(r.entry()), "NBT 往返后条目不同");
        });
    }

    /** 默认条目：写出 → 读回相等，再写出逐字相同。 */
    @GameTest(template = EMPTY)
    public static void entryDefaultRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            TemplateInfo tpl = new TemplateInfo("0123456789abcdef", new Vec3i(5, 4, 5), 10, 1, 0, CaptureAir.SMART, 1,
                    List.of(new BlockPos(1, 1, 1)), List.of());
            StructureEntry e = StructureEntry.defaults("test_hut", tpl, Level.OVERWORLD, "Roinflam",
                    Instant.parse("2026-10-31T14:30:00Z"));
            String json = EntryCodecs.writeJson(e, null);
            check(json.endsWith("\n") && !json.contains("\r"), "文件应以换行结尾、只用 LF");
            EntryCodecs.ReadResult r = EntryCodecs.readJson(json);
            check(r.warnings().isEmpty(), "默认条目读回不该有警告：" + r.warnings());
            check(r.entry().equals(e), "默认条目读回后不相等\n" + e + "\n" + r.entry());
            String again = EntryCodecs.writeJson(r.entry(), r.unknownTopLevel());
            check(again.equals(json), "默认条目第二次写出不同：" + firstDiff(json, again));
            check(EntryCodecs.fromNbt(EntryCodecs.CODEC, EntryCodecs.toNbt(EntryCodecs.CODEC, e)).equals(e),
                    "默认条目 NBT 往返不同");
            check(EntryCodecs.fromTree(EntryCodecs.toTree(e)).equals(e), "默认条目树往返不同");
        });
    }

    /** 各段取非默认值、文本带引号 / 反斜杠 / 换行 / 四字节字符：写 → 读 → 再写，两次输出逐字相同。 */
    @GameTest(template = EMPTY)
    public static void entryVariedRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = EntryCodecs.readJson(EXAMPLE).entry();
            String tricky = "带\"引号\"与\\反斜杠\\、换行\n制表\t、" + emoji() + "、<tag> & '单引号'";
            Meta meta = new Meta(tricky, tricky + "第二行\r\n结束", "分类/子类", List.of("木屋", tricky, ""), "作者 A", tricky,
                    Instant.parse("2020-02-29T23:59:59Z"), Instant.parse("2038-01-19T03:14:07Z"), "改动人");
            PlacementRules p = new PlacementRules(PlacementMode.RINGS, 90, 30, RandomSpreadType.TRIANGULAR, 0.35f,
                    123456789, -2, 25, 100, 5000,
                    List.of(new Avoid(ResourceLocation.parse("minecraft:villages"), 6),
                            new Avoid(ResourceLocation.parse("mod:some_set"), 0)),
                    3, 2, List.of(new FixedPoint(ResourceLocation.parse("minecraft:the_nether"), -300, 450)),
                    new Rings(8, 12, 4), -1f);
            StructureEntry e = base.withMeta(meta).withPlacement(p).withRevision(99).withEnabled(false);
            String json = EntryCodecs.writeJson(e, null);
            EntryCodecs.ReadResult r = EntryCodecs.readJson(json);
            check(r.warnings().isEmpty(), "读回不该有警告：" + r.warnings());
            check(r.entry().equals(e), "读回后不相等\n" + e.meta() + "\n" + r.entry().meta());
            String again = EntryCodecs.writeJson(r.entry(), r.unknownTopLevel());
            check(again.equals(json), "第二次写出不同：" + firstDiff(json, again));

            // 浮点数用最短往返写法：几个容易出错的值
            for (float chance : new float[] {0.1f, 0.35f, 1.0E-4f, 0.0f, 1.0f, 123456.79f}) {
                PlacementRules q = new PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(), chance,
                        p.salt(), p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(), p.avoid(),
                        p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), p.scale());
                StructureEntry f = e.withPlacement(q);
                String text = EntryCodecs.writeJson(f, null);
                check(EntryCodecs.readJson(text).entry().equals(f), "chance = " + chance + " 往返后不同");
            }
        });
    }

    /** 顶层未知键保留；值的类型不对回落成默认并记一条警告；format 比当前新照常读；缺 format / 语法错抛异常。 */
    @GameTest(template = EMPTY)
    public static void entryTolerantReading(GameTestHelper helper) {
        run(helper, () -> {
            // 未知键
            check(EXAMPLE.startsWith("{\n"), "例子应以 { 换行开头");
            String withUnknown = "{\n  \"futureField\": { \"a\": [1, 2], \"b\": \"x\" },\n" + EXAMPLE.substring(2);
            EntryCodecs.ReadResult u = EntryCodecs.readJson(withUnknown);
            check(u.warnings().isEmpty(), "未知键不该产生警告：" + u.warnings());
            check(u.unknownTopLevel().has("futureField") && u.unknownTopLevel().size() == 1, "未知键没收集到");
            String written = EntryCodecs.writeJson(u.entry(), u.unknownTopLevel());
            check(written.contains("\"futureField\""), "写回时丢了未知键");
            EntryCodecs.ReadResult u2 = EntryCodecs.readJson(written);
            JsonObject expected = u.unknownTopLevel();
            check(u2.unknownTopLevel().equals(expected), "未知键写回再读，内容变了");
            check(EntryCodecs.writeJson(u2.entry(), u2.unknownTopLevel()).equals(written), "带未知键的文件第二次写出不同");
            check(EntryCodecs.writeJson(u.entry(), null).equals(EXAMPLE), "不带未知键写出，应和例子相同");

            // spacing 写成字符串：取默认值 + 一条警告
            String badSpacing = EXAMPLE.replace("\"spacing\": 32", "\"spacing\": \"abc\"");
            check(!badSpacing.equals(EXAMPLE), "替换 spacing 没生效");
            EntryCodecs.ReadResult b = EntryCodecs.readJson(badSpacing);
            check(b.entry().placement().spacing() == PlacementRules.DEFAULT.spacing(),
                    "spacing 无效时应取默认值 " + PlacementRules.DEFAULT.spacing() + "，实际 "
                            + b.entry().placement().spacing());
            check(b.warnings().size() == 1, "应恰有一条警告，实际 " + b.warnings());
            check(b.warnings().get(0).path().equals("placement.spacing"), "警告路径应是 placement.spacing，实际 "
                    + b.warnings().get(0).path());
            check(b.warnings().get(0).severity() == Severity.WARNING, "应是警告级别");
            // 其余字段不受影响
            check(b.entry().placement().separation() == 8 && b.entry().placement().chance() == 1.0f,
                    "其余字段不该被牵连");

            // format: 2 照常读
            String newer = EXAMPLE.replace("\"format\": 1", "\"format\": 2");
            check(!newer.equals(EXAMPLE), "替换 format 没生效");
            EntryCodecs.ReadResult n = EntryCodecs.readJson(newer);
            check(n.entry().format() == 2 && n.warnings().isEmpty(), "format 2 应照常读入：" + n.warnings());
            check(n.entry().id().equals("seaside_hut"), "format 2 读入后内容不对");

            // 缺 format / 语法错 / 顶层不是对象
            boolean threw = false;
            try {
                EntryCodecs.readJson(EXAMPLE.replace("  \"format\": 1,\n", ""));
            } catch (EntryFormatException e) {
                threw = true;
            }
            check(threw, "缺 format 应抛 EntryFormatException");
            threw = false;
            try {
                EntryCodecs.readJson("{ \"format\": 1, \"id\": ");
            } catch (EntryFormatException e) {
                threw = true;
            }
            check(threw, "语法错应抛 EntryFormatException");
            threw = false;
            try {
                EntryCodecs.readJson("[1, 2]");
            } catch (EntryFormatException e) {
                threw = true;
            }
            check(threw, "顶层不是对象应抛 EntryFormatException");

            // 带 BOM 的文件照读
            check(EntryCodecs.readJson('\uFEFF' + EXAMPLE).entry().equals(EntryCodecs.readJson(EXAMPLE).entry()),
                    "带 BOM 的文件读入应与不带的相同");
        });
    }

    // ------------------------------------------------------------------
    // 测试：EntryPaths
    // ------------------------------------------------------------------

    /**
     * 「放在」多选（设计 3.3a）：旧文件没有 morePlaces 读成只有一种放法；多选写出再读回逐字段相等、不报警告；
     * 只写了一部分字段的项按默认补齐、不报警告，值不对的照样报；简易页的加 / 去；校验的重复和逐种路径。
     */
    @GameTest(template = EMPTY)
    public static void morePlacesCodec(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry old = sampleEntry();
            check(!EXAMPLE.contains("morePlaces"), "例子应是没有 morePlaces 的旧格式");
            check(old.morePlaces().isEmpty() && old.placeCount() == 1 && old.places().get(0).equals(old.primaryPlace()),
                    "旧格式应读成只有一种放法");
            StructureEntry land = SimpleMappings.withPlace(old, SimplePlace.SURFACE);
            StructureEntry multi = SimpleMappings.togglePlace(land, SimplePlace.WATER_SURFACE);
            check(multi.placeCount() == 2, "加了水面应有两种放法：" + multi.placeCount());
            check(SimpleMappings.placesOf(multi).equals(java.util.Optional.of(List.of(SimplePlace.SURFACE,
                    SimplePlace.WATER_SURFACE))), "简易页应认出地表 + 水面：" + SimpleMappings.placesOf(multi));
            check(multi.primaryPlace().equals(land.primaryPlace()), "加一种不该动主放法");
            StructureEntry.PlaceOption water = multi.morePlaces().get(0);
            check(water.position().heightMode() == pers.roinflam.structworkshop.data.HeightMode.WATER_SURFACE
                            && water.air() == pers.roinflam.structworkshop.data.PlaceAir.KEEP_FLUIDS
                            && water.adapt() == TerrainAdjustment.NONE,
                    "水面这种应各存自己的空气 / 融入地形：" + water);
            check(multi.blocks().air() == pers.roinflam.structworkshop.data.PlaceAir.CLEAR
                    && multi.terrain().adapt() == TerrainAdjustment.BEARD_THIN, "主放法（地表）的设置被改了");

            String json = EntryCodecs.writeJson(multi, null);
            check(json.contains("\"morePlaces\""), "写出的文件里应有 morePlaces");
            EntryCodecs.ReadResult rr = EntryCodecs.readJson(json);
            check(rr.warnings().isEmpty(), "多选写出再读回不该有警告：" + rr.warnings());
            check(rr.entry().equals(multi), "多选写出再读回不相等");
            check(EntryCodecs.writeJson(rr.entry(), null).equals(json), "再写一遍字节应相同");
            check(json.indexOf("\"morePlaces\"") > json.indexOf("\"position\"")
                    && json.indexOf("\"morePlaces\"") < json.indexOf("\"transform\""), "morePlaces 应排在 position 后面");

            JsonObject tree = EntryCodecs.toTree(old);
            tree.add("morePlaces", JsonParser.parseString("[{\"position\": {\"heightMode\": \"water_surface\"}}]"));
            EntryCodecs.ReadResult part = EntryCodecs.readJson(tree.toString());
            check(part.warnings().isEmpty(), "只写了部分字段的放法不该报警告：" + part.warnings());
            StructureEntry.PlaceOption p0 = part.entry().morePlaces().get(0);
            check(p0.position().heightMode() == pers.roinflam.structworkshop.data.HeightMode.WATER_SURFACE
                    && p0.adapt() == StructureEntry.PlaceOption.DEFAULT.adapt()
                    && p0.position().maxSlope() == StructureEntry.PositionRules.DEFAULT.maxSlope(), "缺的字段应取默认：" + p0);
            tree.add("morePlaces", JsonParser.parseString("[{\"air\": \"bogus\"}]"));
            check(!EntryCodecs.readJson(tree.toString()).warnings().isEmpty(), "放法里的值不对应该报警告");
            StructureEntry patched = mut(old, "morePlaces",
                    "[{\"position\": {\"heightMode\": \"water_surface\"}, \"air\": \"keep_fluids\"}]");
            check(patched.placeCount() == 2, "按路径改 morePlaces 应得两种放法");
            check(EntryPaths.diff(old, patched).keySet().equals(Set.of("morePlaces")),
                    "差异应只有 morePlaces：" + EntryPaths.diff(old, patched).keySet());

            StructureEntry back = SimpleMappings.togglePlace(multi, SimplePlace.SURFACE);
            check(back.placeCount() == 1 && back.position().heightMode()
                            == pers.roinflam.structworkshop.data.HeightMode.WATER_SURFACE
                            && back.blocks().air() == pers.roinflam.structworkshop.data.PlaceAir.KEEP_FLUIDS,
                    "去掉主放法后第二种应顶上来，带着自己的设置");
            check(SimpleMappings.togglePlace(back, SimplePlace.WATER_SURFACE).equals(back), "只剩一种时点它不该去掉");
            check(SimpleMappings.togglePlace(multi, SimplePlace.WATER_SURFACE).equals(land), "再点水面应回到只放地表");

            TestCtx ctx = new TestCtx();
            StructureEntry dup = multi.withMorePlaces(List.of(multi.primaryPlace()));
            check(EntryValidator.validate(dup, ctx).stream().anyMatch(f -> f.key().equals("valid.place_duplicate")),
                    "两种放法一样应提醒");
            StructureEntry sky = SimpleMappings.togglePlace(multi, SimplePlace.SKY);
            check(sky.placeCount() == 3, "再加空中应有三种");
            StructureEntry badSky = SimpleMappings.mapPlaces(sky, s -> s == SimplePlace.SKY, v -> {
                StructureEntry.PositionRules q = v.position();
                return v.withPosition(new StructureEntry.PositionRules(q.heightMode(), q.sample(), 50, 10,
                        q.autoRange(), q.relativeToSeaLevel(), q.sink(), q.yOffset(), q.water(), q.minWaterDepth(),
                        q.maxWaterDepth(), q.maxSlope(), q.minCover(), q.solidRatio(), q.needHeadroom()));
            });
            List<FieldError> errs = EntryValidator.validate(badSky, ctx);
            check(errs.stream().anyMatch(f -> f.path().equals("morePlaces.2.position.maxY")
                    && f.key().equals("valid.min_le_max")), "第 3 种放法的区间错应记在 morePlaces.2 上：" + errs);
            check(EntryValidator.hasErrors(errs), "第 3 种放法的错误应挡住应用");
            check(badSky.primaryPlace().equals(sky.primaryPlace()) && badSky.morePlaces().get(0).equals(
                    sky.morePlaces().get(0)), "只改空中那种，别的放法不动");
            List<StructureEntry.PlaceOption> seven = new ArrayList<>();
            for (int i = 0; i < StructureEntry.MAX_PLACES; i++) {
                seven.add(sky.primaryPlace());
            }
            check(EntryValidator.validate(sky.withMorePlaces(seven), ctx).stream().anyMatch(f ->
                    f.path().equals("morePlaces") && f.key().equals("valid.too_many")), "超过 6 种应报错");
        });
    }

    /** 设计 4.2 的例子：各段都有非默认值，拿来当路径、校验、映射测试的底子。 */
    private static StructureEntry sampleEntry() throws EntryFormatException {
        return EntryCodecs.readJson(EXAMPLE).entry();
    }

    /** 按路径改几个值（值写成 JSON 字面量，成对给出），返回改好的条目。 */
    private static StructureEntry mut(StructureEntry e, String... pathAndJson) throws EntryFormatException {
        Map<String, JsonElement> changes = new LinkedHashMap<>();
        for (int i = 0; i < pathAndJson.length; i += 2) {
            changes.put(pathAndJson[i], JsonParser.parseString(pathAndJson[i + 1]));
        }
        return EntryPaths.apply(e, changes);
    }

    private static void expectFormatError(String what, Body body) throws Exception {
        try {
            body.run();
        } catch (EntryFormatException expected) {
            return;
        }
        throw new GameTestAssertException(what + "：应抛 EntryFormatException，实际没抛");
    }

    /** JSON 树里所有叶子的路径（对象往下走，数组和标量算叶子）。 */
    private static void leaves(JsonObject o, String prefix, Set<String> out) {
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            String p = prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey();
            if (e.getValue().isJsonObject()) {
                leaves(e.getValue().getAsJsonObject(), p, out);
            } else {
                out.add(p);
            }
        }
    }

    /** PATHS 里每条路径都能取到值、原值写回树不变；PATHS 正好是条目 JSON 的全部叶子。 */
    @GameTest(template = EMPTY)
    public static void entryPathsGetSet(GameTestHelper helper) {
        run(helper, () -> {
            JsonObject tree = EntryCodecs.toTree(sampleEntry());
            Set<String> seen = new LinkedHashSet<>();
            for (EntryPaths.PathInfo info : EntryPaths.PATHS) {
                check(seen.add(info.path()), "路径重复：" + info.path());
                check(EntryPaths.info(info.path()) == info, "info() 查不到 " + info.path());
                check(EntryPaths.editable(info.path()) == info.editable(), "editable() 和表不一致：" + info.path());
                if (info.kind() == EntryPaths.Kind.ENUM) {
                    check(info.enumType() != null, "枚举字段没给枚举类型：" + info.path());
                }
                JsonElement v = EntryPaths.get(tree, info.path());
                check(v != null, "树里取不到 " + info.path());
                JsonObject copy = tree.deepCopy();
                EntryPaths.set(copy, info.path(), v.deepCopy());
                check(copy.equals(tree), "原值写回后树变了：" + info.path());
            }
            Set<String> all = new LinkedHashSet<>();
            leaves(tree, "", all);
            check(all.equals(seen), "PATHS 和条目 JSON 的叶子不一致\nPATHS " + seen + "\n叶子 " + all);

            for (String p : List.of("format", "id", "revision", "template.hash", "template.size", "template.blocks",
                    "template.groundLayer", "template.containers")) {
                check(!EntryPaths.editable(p), p + " 不该能改");
            }
            for (String p : List.of("enabled", "meta.name", "placement.spacing", "placement.rings.count",
                    "terrain.foundation.block", "loot.overrides")) {
                check(EntryPaths.editable(p), p + " 应该能改");
            }
            check(!EntryPaths.editable("placement.nope") && EntryPaths.info("placement.nope") == null,
                    "不存在的路径不该能改");

            expectFormatError("写不存在的路径", () -> EntryPaths.set(tree.deepCopy(), "placement.nope",
                    new JsonPrimitive(1)));
            check(EntryPaths.get(new JsonObject(), "placement.spacing") == null, "缺一级应返回 null");
            JsonObject empty = new JsonObject();
            EntryPaths.set(empty, "placement.rings.count", new JsonPrimitive(5));
            check(EntryPaths.get(empty, "placement.rings.count").getAsInt() == 5, "中间缺的对象应自动补上");
        });
    }

    /** placement.scale、origin、terrain.fit：非默认值写出读回相等，默认值不写进文件，scale 设 null 等于跟随。 */
    @GameTest(template = EMPTY)
    public static void newEntryFieldsRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = sampleEntry();
            PlacementRules p = base.placement();
            StructureEntry.TerrainRules t = base.terrain();
            StructureEntry e = base
                    .withPlacement(new PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(), p.chance(),
                            p.salt(), p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(), p.avoid(),
                            p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), 2.0f))
                    .withOrigin(new StructureEntry.Origin(StructureEntry.Origin.KIND_TEMPLATE, "minecraft:a/b",
                            new Vec3i(3, 4, 5)))
                    .withTerrain(new StructureEntry.TerrainRules(t.adapt(), t.stage(), t.foundation(), t.clear(),
                            TerrainFit.OFF));
            String json = EntryCodecs.writeJson(e, null);
            EntryCodecs.ReadResult r = EntryCodecs.readJson(json);
            check(r.warnings().isEmpty(), "读回不该有警告：" + r.warnings());
            check(deepEq(e, r.entry()), "读回后不相等\n写入 " + abbreviate(e) + "\n读回 " + abbreviate(r.entry()));
            check(EntryCodecs.writeJson(r.entry(), r.unknownTopLevel()).equals(json), "第二次写出不同");
            JsonObject tree = JsonParser.parseString(json).getAsJsonObject();
            check(tree.getAsJsonObject("placement").get("scale").getAsFloat() == 2.0f, "placement.scale 没写出");
            JsonObject origin = tree.getAsJsonObject("origin");
            check(origin != null && origin.get("kind").getAsString().equals("template")
                    && origin.get("id").getAsString().equals("minecraft:a/b")
                    && origin.getAsJsonArray("size").size() == 3, "origin 写出不对：" + origin);
            check(tree.getAsJsonObject("terrain").get("fit").getAsString().equals("off"), "terrain.fit 没写出");

            JsonObject plain = JsonParser.parseString(EntryCodecs.writeJson(base, null)).getAsJsonObject();
            check(!plain.has("origin") && !plain.getAsJsonObject("placement").has("scale")
                    && !plain.getAsJsonObject("terrain").has("fit"), "默认值不该写进文件");
            StructureEntry noSize = e.withOrigin(new StructureEntry.Origin(StructureEntry.Origin.KIND_STRUCTURE,
                    "minecraft:village_plains", Vec3i.ZERO));
            JsonObject noSizeTree = JsonParser.parseString(EntryCodecs.writeJson(noSize, null)).getAsJsonObject();
            check(!noSizeTree.getAsJsonObject("origin").has("size"), "size 为 0 时不该写出");
            check(EntryCodecs.readJson(EntryCodecs.writeJson(noSize, null)).entry().equals(noSize), "没有 size 的读回不同");

            StructureEntry followed = EntryPaths.apply(e, Map.of("placement.scale", JsonNull.INSTANCE));
            check(followed.placement().scale() == PlacementRules.FOLLOW, "设 null 后应是跟随：" + followed.placement().scale());
            check(EntryCodecs.readJson(EntryCodecs.writeJson(followed, null)).entry().placement().scale() == -1f,
                    "跟随写出读回应是 -1");

            EntrySummary sum = EntrySummary.of(e, 0);
            check(sum.scale() == 2.0f && sum.origin().equals("template:minecraft:a/b"),
                    "摘要的新字段不对：" + sum.scale() + " " + sum.origin());
            check(EntrySummary.of(e.withOrigin(new StructureEntry.Origin(StructureEntry.Origin.KIND_TEMPLATE, cjk(4),
                    Vec3i.ZERO)), 0).origin().isEmpty(), "非 ASCII 的 origin 应发空串");
            check(EntrySummary.of(e.withOrigin(new StructureEntry.Origin(StructureEntry.Origin.KIND_TEMPLATE,
                    ascii(EntrySummary.MAX_ORIGIN), Vec3i.ZERO)), 0).origin().isEmpty(), "超过 300 字符的 origin 应发空串");
            check(EntrySummary.of(base, 0).origin().isEmpty() && EntrySummary.of(base, 0).scale() == -1f,
                    "普通条目的摘要应是空 origin、跟随");
        });
    }

    /** apply 和 diff 互逆；类型不对的补丁抛异常并带路径。 */
    @GameTest(template = EMPTY)
    public static void entryPathsApplyDiff(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = sampleEntry();
            Meta m = base.meta();
            StructureEntry changed = SimpleMappings.withIntegrity(base, IntegrityTier.RUINED)
                    .withEnabled(false)
                    .withMeta(new Meta("新名字", "新的描述", "遗迹", List.of("一", "二", "三"), "某人", "备注",
                            m.created(), m.modified(), m.modifiedBy()))
                    .withPlacement(new PlacementRules(PlacementMode.FIXED, 48, 16, RandomSpreadType.TRIANGULAR, 0.25f,
                            77, -5, 3, 100, 900, List.of(), 2, 4,
                            List.of(new FixedPoint(Level.NETHER.location(), 10, -20)), new Rings(5, 9, 4), -1f))
                    .withTransform(new StructureEntry.Transform(List.of(Rotation.NONE),
                            List.of(Mirror.NONE, Mirror.LEFT_RIGHT)));
            Map<String, JsonElement> d = EntryPaths.diff(base, changed);
            for (String p : d.keySet()) {
                check(EntryPaths.info(p) != null, "diff 给出了不在表里的路径 " + p);
            }
            for (String p : List.of("enabled", "meta.tags", "placement.mode", "placement.fixed",
                    "placement.rings.count", "transform.rotations", "blocks.integrity", "blocks.aging")) {
                check(d.containsKey(p), "diff 漏了 " + p);
            }
            check(!d.containsKey("id") && !d.containsKey("template.hash") && !d.containsKey("loot.table"),
                    "没改的路径不该出现：" + d.keySet());
            StructureEntry back = EntryPaths.apply(base, d);
            check(back.equals(changed), "apply(base, diff) 应得到 changed");
            check(EntryPaths.diff(changed, back).isEmpty(), "apply 之后再 diff 应为空");
            check(EntryPaths.apply(changed, EntryPaths.diff(changed, base)).equals(base), "反方向也应互逆");
            check(EntryPaths.apply(base, Map.of()).equals(base), "空补丁不该改任何东西");

            try {
                EntryPaths.apply(base, Map.of("placement.spacing", new JsonPrimitive("abc")));
                throw new GameTestAssertException("spacing 写成字符串应抛异常");
            } catch (EntryFormatException expected) {
                check(String.valueOf(expected.getMessage()).contains("placement.spacing"),
                        "异常消息里应带路径：" + expected.getMessage());
            }
            expectFormatError("不存在的路径", () -> EntryPaths.apply(base,
                    Map.of("placement.nope", new JsonPrimitive(1))));
        });
    }

    // ------------------------------------------------------------------
    // 测试：EntryValidator（设计 3.4 每条规则一正一反）
    // ------------------------------------------------------------------

    /** 只认几个固定 ID 的校验上下文；方块直接查注册表。 */
    private static final class TestCtx implements ValidationContext {
        final List<StructureEntry> others = new ArrayList<>();
        private static final Set<String> DIMS = Set.of("minecraft:overworld", "minecraft:the_nether");
        private static final Set<String> BIOMES = Set.of("minecraft:plains", "minecraft:beach");
        private static final Set<String> BIOME_TAGS = Set.of("minecraft:is_beach", "forge:is_plains",
                "minecraft:is_ocean", "minecraft:is_forest", "minecraft:is_end");
        private static final Set<String> SETS = Set.of("minecraft:villages");
        private static final Set<String> LOOT = Set.of("minecraft:chests/village/village_fisher",
                "minecraft:chests/shipwreck_treasure", "minecraft:chests/simple_dungeon");

        @Override
        public boolean dimensionKnown(ResourceLocation id) {
            return DIMS.contains(id.toString());
        }

        @Override
        public boolean biomeKnown(ResourceLocation id) {
            return BIOMES.contains(id.toString());
        }

        @Override
        public boolean biomeTagKnown(ResourceLocation id) {
            return BIOME_TAGS.contains(id.toString());
        }

        @Override
        public int biomeMatchCount(StructureEntry.Where where) {
            return where.biomes().contains("#minecraft:is_end") ? 0 : -1;
        }

        @Override
        public boolean structureSetKnown(ResourceLocation id) {
            return SETS.contains(id.toString());
        }

        @Override
        public boolean lootTableKnown(ResourceLocation id) {
            return LOOT.contains(id.toString());
        }

        @Override
        public boolean blockKnown(ResourceLocation id) {
            return BuiltInRegistries.BLOCK.containsKey(id);
        }

        @Override
        public boolean blockTagKnown(ResourceLocation id) {
            return id.toString().equals("minecraft:logs");
        }

        @Override
        public List<StructureEntry> others() {
            return others;
        }

        @Override
        public Limits limits() {
            return Limits.DEFAULT;
        }

        @Override
        public int dimensionMinY(ResourceLocation id) {
            return id.toString().equals("minecraft:the_nether") ? 0 : -64;
        }

        @Override
        public int dimensionMaxY(ResourceLocation id) {
            return id.toString().equals("minecraft:the_nether") ? 255 : 319;
        }

        @Override
        public boolean dimensionHasCeiling(ResourceLocation id) {
            return id.toString().equals("minecraft:the_nether");
        }
    }

    private static boolean has(List<FieldError> errs, String key, Severity sev) {
        for (FieldError f : errs) {
            if (f.key().equals(key) && f.severity() == sev) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasKey(List<FieldError> errs, String key) {
        for (FieldError f : errs) {
            if (f.key().equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** 底子上没有这条，改出来之后有，并且级别对；警告不能让条目变成「不准保存」。 */
    private static void rule(StructureEntry base, TestCtx ctx, String key, Severity sev, String... change)
            throws Exception {
        check(!hasKey(EntryValidator.validate(base, ctx), key), key + "：底子上不该有这条");
        StructureEntry bad = mut(base, change);
        List<FieldError> errs = EntryValidator.validate(bad, ctx);
        check(has(errs, key, sev), key + "：改成 " + Arrays.toString(change) + " 后应出 " + sev + "，实际 " + errs);
        if (sev == Severity.ERROR) {
            check(EntryValidator.hasErrors(errs), key + "：应算有错误");
        } else {
            check(!EntryValidator.hasErrors(errs), key + "：只是警告，不该有错误：" + errs);
        }
        for (FieldError f : errs) {
            check(f.args().size() <= FieldError.MAX_ARGS, key + "：参数太多");
        }
    }

    /** 校验器会产出的全部语言键（语言文件覆盖测试也用这张表）。 */
    private static final List<String> VALID_KEYS = List.of("valid.range", "valid.spacing_gt_separation",
            "valid.min_le_max", "valid.not_empty", "valid.bad_id", "valid.unknown_block", "valid.unknown_biome",
            "valid.unknown_dimension", "valid.unknown_loot", "valid.unknown_set", "valid.default_used",
            "valid.range_outside_dim", "valid.surface_in_ceiling", "valid.required", "valid.too_long",
            "valid.too_many", "valid.bad_resource", "valid.max_distance_lt_min", "valid.fixed_empty",
            "valid.stale_loot_pos", "valid.dup_loot_pos", "valid.bad_loot_item", "valid.no_biome_match",
            "valid.too_big_natural", "valid.same_grid",
            "valid.clear_with_normal_stage", "valid.fit_in_air", "valid.spacing_lt_size", "valid.place_duplicate",
            "valid.bad_category");

    @GameTest(template = EMPTY)
    public static void validatorErrors(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = sampleEntry();
            TestCtx ctx = new TestCtx();
            List<FieldError> clean = EntryValidator.validate(base, ctx);
            check(clean.isEmpty(), "例子条目应完全通过校验，实际 " + clean);
            check(!EntryValidator.hasErrors(clean), "空列表不该算有错误");

            rule(base, ctx, "valid.range", Severity.ERROR, "placement.spacing", "5000");
            rule(base, ctx, "valid.range", Severity.ERROR, "placement.chance", "1.5");
            rule(base, ctx, "valid.range", Severity.ERROR, "position.sink", "-2");
            rule(base, ctx, "valid.range", Severity.ERROR, "placement.avoid", "[{\"set\": \"minecraft:villages\", \"chunks\": 17}]");
            rule(base, ctx, "valid.spacing_gt_separation", Severity.ERROR, "placement.spacing", "8");
            rule(base, ctx, "valid.min_le_max", Severity.ERROR, "position.minY", "10", "position.maxY", "5");
            rule(base, ctx, "valid.min_le_max", Severity.ERROR, "position.minWaterDepth", "10",
                    "position.maxWaterDepth", "5");
            rule(base, ctx, "valid.not_empty", Severity.ERROR, "transform.rotations", "[]");
            rule(base, ctx, "valid.not_empty", Severity.ERROR, "transform.mirrors", "[]");
            rule(base, ctx, "valid.bad_id", Severity.ERROR, "id", "\"Bad ID\"");
            rule(base, ctx, "valid.bad_id", Severity.ERROR, "id", "\"" + "a".repeat(65) + "\"");
            rule(base, ctx, "valid.unknown_block", Severity.ERROR, "terrain.foundation.mode", "\"block\"",
                    "terrain.foundation.block", "\"othermod:brick\"");
            rule(base, ctx, "valid.unknown_block", Severity.ERROR, "blocks.replace",
                    "[{\"from\": \"minecraft:stone\", \"to\": \"othermod:brick\", \"chance\": 1.0}]");
            rule(base, ctx, "valid.fixed_empty", Severity.ERROR, "placement.mode", "\"fixed\"");
            rule(base, ctx, "valid.max_distance_lt_min", Severity.ERROR, "placement.minSpawnDistance", "500",
                    "placement.maxSpawnDistance", "100");
            rule(base, ctx, "valid.required", Severity.ERROR, "meta.name", "\"  \"");
            rule(base, ctx, "valid.too_long", Severity.ERROR, "meta.description", "\"" + "长".repeat(257) + "\"");
            // 旧版本写下的分类名：带首尾空格、带英文双引号、以 @ 开头又不是自带分类的写法，都只是警告
            rule(base, ctx, "valid.bad_category", Severity.WARNING, "meta.category", "\"村落 \"");
            rule(base, ctx, "valid.bad_category", Severity.WARNING, "meta.category", "\"a\\\"b\"");
            rule(base, ctx, "valid.bad_category", Severity.WARNING, "meta.category", "\"@Home\"");
            rule(base, ctx, "valid.too_many", Severity.ERROR, "meta.tags",
                    "[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\",\"8\",\"9\"]");
            rule(base, ctx, "valid.bad_resource", Severity.ERROR, "where.biomes", "[\"Not Valid!\"]");

            // 正例的边界：刚好在范围两端不报
            check(EntryValidator.validate(mut(base, "placement.spacing", "4096", "placement.separation", "4095",
                    "placement.chance", "0.0", "position.sink", "64"), ctx).isEmpty(), "范围端点不该报错");
            check(EntryValidator.validate(mut(base, "placement.maxSpawnDistance", "0",
                    "placement.minSpawnDistance", "1000000"), ctx).isEmpty(), "maxSpawnDistance = 0 表示不限");
            check(EntryValidator.validate(mut(base, "placement.mode", "\"fixed\"", "placement.fixed",
                    "[{\"dim\": \"minecraft:overworld\", \"x\": 0, \"z\": 0}]"), ctx).isEmpty(), "填了坐标的 fixed 不该报");
            check(EntryValidator.validate(mut(base, "blocks.integrityOnly", "[\"#minecraft:logs\"]"), ctx).isEmpty(),
                    "认识的方块标签不该报");
        });
    }

    @GameTest(template = EMPTY)
    public static void validatorWarnings(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = sampleEntry();
            TestCtx ctx = new TestCtx();
            rule(base, ctx, "valid.unknown_biome", Severity.WARNING, "where.biomes", "[\"othermod:biome\"]");
            rule(base, ctx, "valid.unknown_biome", Severity.WARNING, "where.excludeBiomes", "[\"#othermod:tag\"]");
            rule(base, ctx, "valid.unknown_dimension", Severity.WARNING, "where.dimensions", "[\"othermod:dim\"]");
            rule(base, ctx, "valid.unknown_loot", Severity.WARNING, "loot.table", "\"othermod:loot\"");
            // 坐标不是容器、同一坐标两条：旧版本写得出来，只给警告（设计 15.3）
            rule(base, ctx, "valid.stale_loot_pos", Severity.WARNING, "loot.overrides",
                    "[{\"pos\": [0, 0, 0], \"table\": \"minecraft:chests/simple_dungeon\"}]");
            rule(base, ctx, "valid.dup_loot_pos", Severity.WARNING, "loot.overrides",
                    "[{\"pos\": [3, 1, 5], \"mode\": \"keep\"}, {\"pos\": [3, 1, 5], \"mode\": \"empty\"}]");
            rule(base, ctx, "valid.unknown_set", Severity.WARNING, "placement.avoid",
                    "[{\"set\": \"othermod:set\", \"chunks\": 4}]");
            rule(base, ctx, "valid.unknown_block", Severity.WARNING, "terrain.foundation.block", "\"othermod:brick\"");
            rule(base, ctx, "valid.unknown_block", Severity.WARNING, "blocks.ignore", "[\"othermod:brick\"]");
            rule(base, ctx, "valid.no_biome_match", Severity.WARNING, "where.biomes", "[\"#minecraft:is_end\"]");
            rule(base, ctx, "valid.too_big_natural", Severity.WARNING, "template.size", "[1000001, 8, 10]");
            rule(base, ctx, "valid.clear_with_normal_stage", Severity.WARNING, "terrain.stage", "\"normal\"");
            rule(base, ctx, "valid.fit_in_air", Severity.WARNING, "position.heightMode", "\"underground\"");
            rule(base, ctx, "valid.fit_in_air", Severity.WARNING, "position.heightMode", "\"surface_offset\"",
                    "position.minY", "20", "position.maxY", "60");
            rule(base, ctx, "valid.spacing_lt_size", Severity.WARNING, "placement.spacing", "2",
                    "placement.separation", "1", "template.size", "[40, 8, 40]");
            rule(base, ctx, "valid.range_outside_dim", Severity.WARNING, "where.dimensions",
                    "[\"minecraft:the_nether\"]", "position.heightMode", "\"underground\"", "position.autoRange",
                    "false", "position.minY", "-48", "position.maxY", "0", "terrain.adapt", "\"none\"");
            rule(base, ctx, "valid.surface_in_ceiling", Severity.WARNING, "where.dimensions",
                    "[\"minecraft:the_nether\"]");

            // 同网格：别的已启用条目三个数全一样才报，停用的、自己不算
            check(!hasKey(EntryValidator.validate(base, ctx), "valid.same_grid"), "没有别的条目时不该报同网格");
            ctx.others.add(base);
            check(!hasKey(EntryValidator.validate(base, ctx), "valid.same_grid"), "和自己比不该报");
            ctx.others.add(mut(base, "id", "\"other_hut\"", "enabled", "false"));
            check(!hasKey(EntryValidator.validate(base, ctx), "valid.same_grid"), "停用的条目不该算");
            ctx.others.add(mut(base, "id", "\"third_hut\"", "placement.salt", "5"));
            check(!hasKey(EntryValidator.validate(base, ctx), "valid.same_grid"), "salt 不同不该报");
            ctx.others.add(mut(base, "id", "\"fourth_hut\""));
            List<FieldError> same = EntryValidator.validate(base, ctx);
            check(has(same, "valid.same_grid", Severity.WARNING) && !EntryValidator.hasErrors(same),
                    "三个数全一样应报同网格警告：" + same);

            // 自动区间、相对海平面时不按维度高度比手填区间
            check(!hasKey(EntryValidator.validate(mut(base, "where.dimensions", "[\"minecraft:the_nether\"]",
                    "position.heightMode", "\"underground\"", "position.autoRange", "true", "position.minY", "-48",
                    "terrain.adapt", "\"none\""), new TestCtx()), "valid.range_outside_dim"), "自动区间不该报");

            // 很长的 ID 进了参数也会被截到网络上限，详情回包照样编得出来
            StructureEntry longDim = mut(base, "where.dimensions", "[\"othermod:" + "d".repeat(400) + "\"]");
            for (FieldError f : EntryValidator.validate(longDim, new TestCtx())) {
                for (String a : f.args()) {
                    check(a.length() <= FieldError.MAX_ARG_CHARS, "参数没截到上限：" + a.length());
                }
                f.write(buf());
            }
        });
    }

    // ------------------------------------------------------------------
    // 测试：SimpleMappings（设计 3.2）
    // ------------------------------------------------------------------

    @GameTest(template = EMPTY)
    public static void simpleMappingsRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = sampleEntry();

            for (Rarity r : Rarity.values()) {
                StructureEntry e = SimpleMappings.withRarity(base, r);
                check(SimpleMappings.rarityOf(e).orElse(null) == r, "稀有度 " + r + " 读不回来");
                check(e.placement().spacing() == r.spacing() && e.placement().separation() == r.separation(),
                        "稀有度 " + r + " 的间距不对");
                check(e.placement().chance() == base.placement().chance(), "改稀有度不该动 chance");
                check(SimpleMappings.rarityOf(mut(e, "placement.chance", "0.37")).orElse(null) == r,
                        "改 chance 不该影响稀有度档位");
            }
            check(SimpleMappings.rarityOf(mut(base, "placement.spacing", "33")).isEmpty(), "自定义间距应是自定义");
            check(SimpleMappings.rarityOf(mut(base, "placement.mode", "\"rings\"")).isEmpty(), "非网格应是自定义");
            check(SimpleMappings.rarityOf(SimpleMappings.withRarity(mut(base, "placement.mode", "\"fixed\""),
                    Rarity.RARE)).orElse(null) == Rarity.RARE, "选稀有度应切回网格");

            for (SimplePlace p : SimplePlace.values()) {
                StructureEntry e = SimpleMappings.withPlace(base, p);
                check(SimpleMappings.placeOf(e).orElse(null) == p, "放在 " + p + " 读不回来");
                StructureEntry tweaked = mut(e, "position.minY", "-30", "position.maxY", "90",
                        "position.minWaterDepth", "7", "position.maxWaterDepth", "40", "terrain.clear.height", "5",
                        "position.autoRange", "false");
                check(SimpleMappings.placeOf(tweaked).orElse(null) == p, "改区间 / 水深 / 清理高度不该影响「放在」：" + p);
                for (SimplePlace q : SimplePlace.values()) {
                    check(SimpleMappings.placeOf(SimpleMappings.withPlace(e, q)).orElse(null) == q,
                            "从 " + p + " 切到 " + q + " 读不回来");
                }
                switch (p) {
                    case UNDERGROUND, CAVE -> check(e.position().autoRange(), p + " 应打开自动区间");
                    case SKY -> check(e.position().minY() == 20 && e.position().maxY() == 60, "空中区间应是 20..60");
                    case SEABED -> check(e.position().minWaterDepth() == 3, "水底最浅水深应是 3");
                    default -> {
                    }
                }
            }
            check(SimpleMappings.placeOf(mut(base, "blocks.air", "\"keep\"")).isEmpty(), "空气 keep 应是自定义");
            check(SimpleMappings.placeOf(mut(base, "position.heightMode", "\"absolute\"")).isEmpty(),
                    "absolute 应是自定义");
            check(SimpleMappings.placeOf(mut(base, "position.water", "\"any\"")).isEmpty(), "地表 + 水 any 应是自定义");

            for (SimpleFit f : SimpleFit.values()) {
                check(SimpleMappings.fitOf(SimpleMappings.withFit(base, f)).orElse(null) == f, "贴合地形 " + f + " 读不回来");
            }
            check(SimpleMappings.fitOf(mut(base, "terrain.adapt", "\"beard_box\"")).isEmpty(), "beard_box 应是自定义");
            StructureEntry bury = SimpleMappings.withFit(base, SimpleFit.BURY);
            check(SimpleMappings.fitOf(SimpleMappings.withPlace(bury, SimplePlace.SEABED)).orElse(null)
                    == SimpleFit.BURY, "地表切水底应保留贴合地形");
            check(SimpleMappings.fitOf(SimpleMappings.withPlace(SimpleMappings.withPlace(bury, SimplePlace.SKY),
                    SimplePlace.SURFACE)).orElse(null) == SimpleFit.AUTO, "从空中切回地表应取默认的自动垫平");

            for (GroundReq g : GroundReq.values()) {
                check(SimpleMappings.groundOf(SimpleMappings.withGround(base, g)).orElse(null) == g,
                        "地面要求 " + g + " 读不回来");
            }
            check(SimpleMappings.groundOf(mut(base, "position.maxSlope", "5")).isEmpty(), "起伏 5 应是自定义");

            for (IntegrityTier t : IntegrityTier.values()) {
                check(SimpleMappings.integrityOf(SimpleMappings.withIntegrity(base, t)).orElse(null) == t,
                        "完整度 " + t + " 读不回来");
            }
            check(SimpleMappings.integrityOf(mut(base, "blocks.integrity", "0.5")).isEmpty(), "完整度 0.5 应是自定义");

            StructureEntry fixedRot = SimpleMappings.withRandomRotation(base, false);
            check(!SimpleMappings.randomRotation(fixedRot)
                    && fixedRot.transform().rotations().equals(List.of(Rotation.NONE)), "关随机朝向应只剩 none");
            check(SimpleMappings.randomRotation(SimpleMappings.withRandomRotation(fixedRot, true)), "开随机朝向读不回来");
            check(fixedRot.transform().mirrors().equals(base.transform().mirrors()), "改朝向不该动镜像");

            // 默认条目：停用、普通、地表、自动垫平、一般、完好、随机朝向，只在保存时的维度
            Instant now = Instant.parse("2026-10-31T12:00:00Z");
            StructureEntry d = StructureEntry.defaults("hut", TemplateInfo.DEFAULT, Level.OVERWORLD, "Roinflam", now);
            check(!d.enabled() && d.revision() == 1 && d.format() == SwIds.ENTRY_FORMAT, "默认条目头部不对");
            check(SimpleMappings.rarityOf(d).orElse(null) == Rarity.NORMAL
                    && SimpleMappings.placeOf(d).orElse(null) == SimplePlace.SURFACE
                    && SimpleMappings.fitOf(d).orElse(null) == SimpleFit.AUTO
                    && SimpleMappings.groundOf(d).orElse(null) == GroundReq.NORMAL
                    && SimpleMappings.integrityOf(d).orElse(null) == IntegrityTier.INTACT
                    && SimpleMappings.randomRotation(d), "默认条目的简易控件应全是默认档");
            check(d.where().dimensions().equals(List.of(Level.OVERWORLD.location())), "默认只在保存时的维度");
            check(d.placement().salt() == StructureEntry.saltFor("hut") && d.placement().salt() >= 0, "salt 应由 ID 算出");
            check(EntryValidator.validate(d, ValidationContext.LENIENT).isEmpty(), "默认条目在宽松上下文里应通过");

            SaveForm form = new SaveForm("hut", "小屋", "描述", "村落", List.of("木屋"), CaptureAir.SMART,
                    EntityFilter.NONE, List.of(), true, 2, ConflictPolicy.ASK, true, Rarity.RARE,
                    SimplePlace.UNDERGROUND, List.of(Level.NETHER.location()), List.of("#minecraft:is_forest"));
            StructureEntry s = SimpleMappings.applySaveForm(d, form);
            check(s.enabled() && s.meta().name().equals("小屋") && s.meta().category().equals("村落")
                    && s.meta().tags().equals(List.of("木屋")), "保存表单的名称 / 分类 / 标签 / 启用没套上");
            check(SimpleMappings.rarityOf(s).orElse(null) == Rarity.RARE
                    && SimpleMappings.placeOf(s).orElse(null) == SimplePlace.UNDERGROUND, "保存表单的稀有度 / 放在没套上");
            check(s.position().sink() == 2 && s.where().dimensions().equals(List.of(Level.NETHER.location()))
                    && s.where().biomes().equals(List.of("#minecraft:is_forest")), "保存表单的嵌入 / 维度 / 群系没套上");
            check(s.id().equals("hut") && s.placement().salt() == d.placement().salt(), "保存表单不该改 ID 和 salt");
            StructureEntry noDims = SimpleMappings.applySaveForm(d, new SaveForm("hut", "", "", "", List.of(),
                    CaptureAir.SMART, EntityFilter.NONE, List.of(), false, -1, ConflictPolicy.ASK, false,
                    Rarity.NORMAL, SimplePlace.SURFACE, List.of(), List.of()));
            check(noDims.where().dimensions().equals(d.where().dimensions()) && noDims.meta().name().equals("hut")
                    && !noDims.enabled(), "表单维度为空时保留默认维度，名称为空时保留默认名称");

            Set<String> cards = new LinkedHashSet<>();
            for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
                check(cards.add(c.key()), "群系卡片 key 重复：" + c.key());
                check(c.tag().startsWith("#") && ResourceLocation.tryParse(c.tag().substring(1)) != null,
                        "群系卡片标签写法不对：" + c.tag());
            }
            check(cards.size() == 19, "群系卡片应有 19 张，实际 " + cards.size());
        });
    }

    // ------------------------------------------------------------------
    // 测试：SwTemplateIO（设计 4.3）
    // ------------------------------------------------------------------

    private static final String MISSING_BLOCK = "othermod:fancy_block";

    /** 3×2×4 的小模板：几种方块、存下来的空气、一个带物品的箱子、一个认不出的方块、一个实体。 */
    private static SwTemplate sampleTemplate() {
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        ListTag items = new ListTag();
        CompoundTag diamond = new CompoundTag();
        diamond.putByte("Slot", (byte) 0);
        diamond.putString("id", "minecraft:diamond");
        diamond.putInt("count", 3);
        items.add(diamond);
        chest.put("Items", items);

        CompoundTag missing = new CompoundTag();
        missing.putString("Name", MISSING_BLOCK);
        CompoundTag props = new CompoundTag();
        props.putString("facing", "north");
        missing.put("Properties", props);

        CompoundTag stand = new CompoundTag();
        stand.putString("id", "minecraft:armor_stand");
        stand.putBoolean("Invisible", true);

        return SwTemplate.builder(new Vec3i(3, 2, 4))
                .set(0, 0, 0, Blocks.STONE.defaultBlockState())
                .set(1, 0, 0, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST))
                .set(2, 0, 0, Blocks.STONE.defaultBlockState())
                .set(0, 1, 0, Blocks.AIR.defaultBlockState())
                .set(2, 0, 3, Blocks.CHEST.defaultBlockState())
                .blockEntity(2, 0, 3, chest)
                .setMissing(1, 1, 1, missing)
                .set(2, 1, 2, Blocks.OAK_PLANKS.defaultBlockState())
                .entity(new SwTemplate.EntityInfo(new Vec3(1.5, 0.0, 2.5), new BlockPos(1, 0, 2), stand))
                .meta(new TemplateMeta("Roinflam", Instant.parse("2026-10-31T14:30:00Z"), Level.OVERWORLD.location(),
                        new BlockPos(100, 64, -20), List.of()))
                .build();
    }

    private static void sameCells(SwTemplate a, SwTemplate b, String what) {
        check(a.size().equals(b.size()), what + "：尺寸不同");
        for (int y = 0; y < a.sizeY(); y++) {
            for (int z = 0; z < a.sizeZ(); z++) {
                for (int x = 0; x < a.sizeX(); x++) {
                    int ia = a.indexAt(x, y, z), ib = b.indexAt(x, y, z);
                    String at = what + "：(" + x + "," + y + "," + z + ")";
                    check((ia == SwTemplate.VOID) == (ib == SwTemplate.VOID), at + " 空位不一致");
                    check(a.stateAt(x, y, z) == b.stateAt(x, y, z), at + " 方块不同");
                    check(a.rawName(ia).equals(b.rawName(ib)) && a.missing(ia) == b.missing(ib), at + " 原名不同");
                    CompoundTag ba = a.blockEntityAt(a.linear(x, y, z)), bb = b.blockEntityAt(b.linear(x, y, z));
                    check(ba == null ? bb == null : ba.equals(bb), at + " 方块实体不同");
                }
            }
            for (int z = 0; z < a.sizeZ(); z++) {
                for (int x = 0; x < a.sizeX(); x++) {
                    check(a.colMin(x, z) == b.colMin(x, z) && a.colMax(x, z) == b.colMax(x, z),
                            what + "：列 (" + x + "," + z + ") 的高低不同");
                }
            }
        }
        check(a.entities().size() == b.entities().size(), what + "：实体数不同");
        for (int i = 0; i < a.entities().size(); i++) {
            SwTemplate.EntityInfo x = a.entities().get(i), y = b.entities().get(i);
            check(x.pos().equals(y.pos()) && x.blockPos().equals(y.blockPos()) && x.nbt().equals(y.nbt()),
                    what + "：第 " + i + " 个实体不同");
        }
        check(a.nonVoidCount() == b.nonVoidCount() && a.nonAirCount() == b.nonAirCount(), what + "：方块计数不同");
    }

    private static CompoundTag unzip(byte[] gzip) throws Exception {
        return NbtIo.readCompressed(new ByteArrayInputStream(gzip), NbtAccounter.unlimitedHeap());
    }

    private static byte[] zip(CompoundTag tag) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void templateLargeRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            // 几十 MB 的模板：读回不能被 NBT 计量器的默认上限卡住（解压后大小另有上限把关）
            int sx = 300, sy = 100, sz = 300;
            List<BlockState> pool = new ArrayList<>();
            for (net.minecraft.world.level.block.Block b : BuiltInRegistries.BLOCK) {
                for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                    if (!s.isAir() && pool.size() < 1500) {
                        pool.add(s);
                    }
                }
            }
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(sx, sy, sz));
            int k = 0;
            for (int y = 0; y < sy; y += 2) {
                for (int z = 0; z < sz; z++) {
                    for (int x = 0; x < sx; x += 3) {
                        b.set(x, y, z, pool.get(k++ % pool.size()));
                    }
                }
            }
            for (int i = 0; i < 2000; i++) {
                int x = (i * 37) % sx, y = (i * 11) % sy, z = (i * 53) % sz;
                b.set(x, y, z, Blocks.CHEST.defaultBlockState());
                CompoundTag be = new CompoundTag();
                be.putString("id", "minecraft:chest");
                ListTag items = new ListTag();
                for (int s = 0; s < 27; s++) {
                    CompoundTag it = new CompoundTag();
                    it.putByte("Slot", (byte) s);
                    it.putString("id", "minecraft:written_book");
                    it.putByte("Count", (byte) 1);
                    CompoundTag tag = new CompoundTag();
                    tag.putString("title", "t" + i);
                    ListTag pages = new ListTag();
                    pages.add(net.minecraft.nbt.StringTag.valueOf("x".repeat(200)));
                    tag.put("pages", pages);
                    it.put("tag", tag);
                    items.add(it);
                }
                be.put("Items", items);
                b.blockEntity(x, y, z, be);
            }
            b.meta(new pers.roinflam.structworkshop.template.TemplateMeta("Roinflam", Instant.now(),
                    ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), BlockPos.ZERO, List.of()));
            SwTemplate t = b.build();
            SwTemplateIO.Written w = SwTemplateIO.write(t);
            SwTemplate back = SwTemplateIO.read(w.gzip());
            check(back.hash().equals(w.hash()), "大模板读回哈希不对");
            check(back.blockEntities().size() == t.blockEntities().size(), "方块实体数不对");
            boolean capped = false;
            try {
                SwTemplateIO.accounter(1000).accountBytes(1001);
            } catch (RuntimeException e) {
                capped = true;
            }
            check(capped, "计量器超过上限应抛错");
        });
    }

    @GameTest(template = EMPTY)
    public static void templateWriteRead(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate t = sampleTemplate();
            check(t.hash().isEmpty(), "还没写出的模板哈希应为空");
            check(t.nonVoidCount() == 7 && t.nonAirCount() == 6, "计数不对：nonVoid " + t.nonVoidCount() + " nonAir "
                    + t.nonAirCount());
            check(t.colMin(0, 0) == 0 && t.colMax(0, 0) == 1 && t.colMin(1, 1) == 1 && t.colMin(1, 2) == -1,
                    "列高低不对");
            check(t.meta().missingBlocks().equals(List.of(MISSING_BLOCK)), "认不出的方块应记进 meta");

            SwTemplateIO.Written w1 = SwTemplateIO.write(t);
            SwTemplateIO.Written w2 = SwTemplateIO.write(t);
            check(w1.hash().matches("[0-9a-f]{16}"), "哈希应是 16 位小写十六进制：" + w1.hash());
            check(w1.hash().equals(w2.hash()), "同一模板两次写出哈希不同");
            check(SwTemplateIO.hashOf(w1.gzip()).equals(w1.hash()), "hashOf 和写出时的哈希不同");

            SwTemplate back = SwTemplateIO.read(w1.gzip());
            check(back.hash().equals(w1.hash()), "读回的模板哈希不对");
            sameCells(t, back, "写 → 读");
            check(back.meta().author().equals("Roinflam") && back.meta().sourceMin().equals(new BlockPos(100, 64, -20))
                    && back.meta().created().equals(t.meta().created()), "元数据没读回来");

            boolean sawMissing = false;
            for (int i = 0; i < back.paletteSize(); i++) {
                if (back.rawName(i).equals(MISSING_BLOCK)) {
                    sawMissing = true;
                    check(back.missing(i) && back.state(i).is(Blocks.STRUCTURE_VOID), "认不出的方块应标 missing、当空位");
                }
            }
            check(sawMissing, "调色板里没有认不出的那个方块");
            check(back.state(SwTemplate.VOID).is(Blocks.STRUCTURE_VOID) && !back.missing(SwTemplate.VOID),
                    "调色板 0 号应是 structure_void");
            // 认不出的方块重写时原样带回：哈希不变
            check(SwTemplateIO.write(back).hash().equals(w1.hash()), "读回后再写，哈希变了");

            BlockState[] cw = back.palette(Rotation.CLOCKWISE_90, Mirror.NONE);
            check(cw == back.palette(Rotation.CLOCKWISE_90, Mirror.NONE), "变换后的调色板应缓存");
            int stairs = back.indexAt(1, 0, 0);
            check(cw[stairs].getValue(StairBlock.FACING) == Direction.SOUTH, "楼梯顺时针转 90 度应朝南");
            check(back.palette(Rotation.NONE, Mirror.FRONT_BACK)[stairs].getValue(StairBlock.FACING)
                    == Direction.WEST, "前后镜像后朝东的楼梯应朝西");
        });
    }

    @GameTest(template = EMPTY)
    public static void templateUpgradeAndReject(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplateIO.Written w = SwTemplateIO.write(sampleTemplate());
            int current = SharedConstants.getCurrentVersion().getDataVersion().getVersion();

            // 1.19.4（3337）写的模板：调色板走 DataFixer，旧告示牌的方块实体升级成 1.20 的双面格式
            CompoundTag old = unzip(w.gzip());
            old.putInt("DataVersion", 3337);
            CompoundTag sign = new CompoundTag();
            sign.putString("id", "minecraft:sign");
            sign.putString("Text1", "{\"text\":\"hi\"}");
            sign.putString("Text2", "\"\"");
            sign.putString("Text3", "\"\"");
            sign.putString("Text4", "\"\"");
            CompoundTag be = new CompoundTag();
            be.putIntArray("Pos", new int[]{0, 0, 1});
            be.put("Nbt", sign);
            old.getList("BlockEntities", Tag.TAG_COMPOUND).add(be);
            SwTemplate upgraded = SwTemplateIO.read(zip(old));
            check(upgraded.stateAt(1, 0, 0).getValue(StairBlock.FACING) == Direction.EAST, "升级后方块状态不对");
            check(upgraded.stateAt(0, 0, 0).is(Blocks.STONE), "升级后石头没了");
            CompoundTag fixed = upgraded.blockEntityAt(upgraded.linear(0, 0, 1));
            check(fixed != null && fixed.contains("front_text"), "旧告示牌应升级成带 front_text 的格式：" + fixed);
            check(upgraded.missing(upgraded.indexAt(1, 1, 1)), "升级后认不出的方块仍应标 missing");

            // 更新版本写的拒绝
            CompoundTag newer = unzip(w.gzip());
            newer.putInt("DataVersion", current + 1);
            boolean threw = false;
            try {
                SwTemplateIO.read(zip(newer));
            } catch (java.io.IOException expected) {
                threw = true;
            }
            check(threw, "DataVersion 比当前新的模板应拒绝");

            // 格式号更新、尺寸坏、方块实体出界、不是 gzip 的都抛 IOException
            CompoundTag badFormat = unzip(w.gzip());
            badFormat.putInt("SwFormat", SwIds.TEMPLATE_FORMAT + 1);
            CompoundTag badSize = unzip(w.gzip());
            badSize.putIntArray("Size", new int[]{0, 2, 4});
            CompoundTag badBe = unzip(w.gzip());
            CompoundTag outside = new CompoundTag();
            outside.putIntArray("Pos", new int[]{3, 0, 0});
            outside.put("Nbt", new CompoundTag());
            badBe.getList("BlockEntities", Tag.TAG_COMPOUND).add(outside);
            for (CompoundTag bad : List.of(badFormat, badSize, badBe)) {
                boolean failed = false;
                try {
                    SwTemplateIO.read(zip(bad));
                } catch (java.io.IOException expected) {
                    failed = true;
                }
                check(failed, "坏模板应抛 IOException");
            }
            boolean notGzip = false;
            try {
                SwTemplateIO.read(new byte[]{1, 2, 3, 4});
            } catch (java.io.IOException expected) {
                notGzip = true;
            }
            check(notGzip, "不是 gzip 的数据应抛 IOException");
        });
    }

    // ------------------------------------------------------------------
    // 测试：容器单设的读写和校验（设计 15.3）
    // ------------------------------------------------------------------

    private static final String KEEP_WITH_TABLE = """
            [{ "pos": [3, 1, 5], "mode": "keep", "table": "minecraft:chests/shipwreck_treasure" }]""";

    @GameTest(template = EMPTY)
    public static void lootOverrideCodec(GameTestHelper helper) {
        run(helper, () -> {
            // 旧写法 {pos, table} 读成 mode = table，写出时补上 mode，再读相等
            check(EXAMPLE.contains(OVERRIDES_LINE), "例子里的 overrides 写法变了，测试要跟着改");
            EntryCodecs.ReadResult oldRead = EntryCodecs.readJson(EXAMPLE.replace(OVERRIDES_LINE, OVERRIDES_LINE_OLD));
            StructureEntry base = oldRead.entry();
            check(oldRead.warnings().isEmpty() && base.equals(sampleEntry()), "旧写法应读成和新写法一样、没有警告");
            StructureEntry.LootOverride old = base.loot().overrides().get(0);
            check(old.mode() == pers.roinflam.structworkshop.data.LootMode.TABLE
                    && "minecraft:chests/shipwreck_treasure".equals(String.valueOf(old.table())),
                    "旧写法应读成 table 模式并带表：" + old);
            String written = EntryCodecs.writeJson(base, new JsonObject());
            JsonObject first = JsonParser.parseString(written).getAsJsonObject().getAsJsonObject("loot")
                    .getAsJsonArray("overrides").get(0).getAsJsonObject();
            check(first.has("mode") && first.get("mode").getAsString().equals("table"), "写出时应补上 mode：" + first);
            EntryCodecs.ReadResult again = EntryCodecs.readJson(written);
            check(again.entry().equals(base) && again.warnings().isEmpty(), "写出再读应相等、没有警告");

            // {pos, mode: keep, table}：table 留着，带这种项的补丁能应用
            StructureEntry kept = mut(base, "loot.overrides", KEEP_WITH_TABLE);
            StructureEntry.LootOverride k = kept.loot().overrides().get(0);
            check(k.mode() == pers.roinflam.structworkshop.data.LootMode.KEEP && k.table() != null,
                    "keep 模式也应留着表：" + k);
            check(EntryCodecs.readJson(EntryCodecs.writeJson(kept, new JsonObject())).entry().equals(kept),
                    "keep 带表的项往返后应相等");
            StructureEntry noTable = mut(base, "loot.overrides", "[{\"pos\": [3, 1, 5], \"mode\": \"table\"}]");
            check(noTable.loot().overrides().get(0).table() == null, "不写 table 应读成空");

            // 五项里第三项 mode 写错：其余四项留着，记一条带序号的警告
            String five = """
                    [{ "pos": [1, 0, 0], "mode": "keep" },
                     { "pos": [2, 0, 0], "mode": "empty" },
                     { "pos": [3, 0, 0], "mode": "Keep" },
                     { "pos": [4, 0, 0], "mode": "table", "table": "minecraft:chests/simple_dungeon" },
                     { "pos": [5, 0, 0] }]""";
            EntryCodecs.ReadResult r = EntryCodecs.readJson(EXAMPLE.replace(OVERRIDES_LINE, "\"overrides\": " + five));
            List<StructureEntry.LootOverride> got = r.entry().loot().overrides();
            check(got.size() == 4 && got.get(2).pos().equals(new BlockPos(4, 0, 0)), "坏的那项应丢掉、其余留着：" + got);
            check(r.warnings().size() == 1 && r.warnings().get(0).key().equals("valid.bad_loot_item")
                    && r.warnings().get(0).args().equals(List.of("3")), "应只有一条第 3 项的警告：" + r.warnings());
            check(got.get(3).mode() == pers.roinflam.structworkshop.data.LootMode.TABLE && got.get(3).table() == null,
                    "只写 pos 的项应是 table 模式、不带表");

            // piece NBT：带单设往返；没有 mode 的旧 piece 读成 table
            StructureEntry.LootRules rules = new StructureEntry.LootRules(pers.roinflam.structworkshop.data.LootMode.EMPTY,
                    base.loot().table(), got);
            PieceData pd = new PieceData(SwIds.PIECE_VERSION, "seaside_hut", "3f1c9a0d6b2e4f77", new Vec3i(12, 8, 15),
                    new BlockPos(0, 63, 0), Rotation.NONE, Mirror.NONE, 1L, 0, base.terrain(), base.blocks(),
                    base.entities(), rules);
            check(PieceData.load(pd.save()).equals(pd), "带单设的 piece 存读后不同");
            CompoundTag tag = pd.save();
            ListTag ovs = tag.getCompound("Loot").getList("overrides", Tag.TAG_COMPOUND);
            check(ovs.size() == 4, "piece 里应有 4 条单设：" + tag);
            for (int i = 0; i < ovs.size(); i++) {
                ovs.getCompound(i).remove("mode");
            }
            PieceData oldPiece = PieceData.load(tag);
            check(oldPiece.valid() && oldPiece.loot().overrides().stream()
                    .allMatch(o -> o.mode() == pers.roinflam.structworkshop.data.LootMode.TABLE),
                    "没有 mode 的旧 piece 应读成 table：" + oldPiece.loot());
        });
    }

    @GameTest(template = EMPTY)
    public static void lootOverrideLimits(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = sampleEntry();
            TestCtx ctx = new TestCtx();
            ResourceLocation longTable = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/village/village_weaponsmith");
            List<StructureEntry.LootOverride> many = new ArrayList<>();
            for (int i = 0; i < StructureEntry.LootRules.MAX_OVERRIDES; i++) {
                many.add(new StructureEntry.LootOverride(new BlockPos(999 - i, 319, 999),
                        pers.roinflam.structworkshop.data.LootMode.TABLE, longTable));
            }
            StructureEntry full = base.withLoot(new StructureEntry.LootRules(base.loot().mode(), base.loot().table(),
                    many));
            List<FieldError> errs = EntryValidator.validate(full, ctx);
            check(!hasKey(errs, "valid.too_many"), "256 条不该超限");
            check(!EntryValidator.hasErrors(errs), "坐标不是容器只是警告，256 条仍该能用：" + errs);
            check(hasKey(errs, "valid.stale_loot_pos"), "坐标不是容器应有警告");
            // 256 条单设（三位数坐标、44 字符的表 ID）的修改补丁装得进一个 C2SEntryEdit；更长的走分片上传
            JsonElement arr = EntryPaths.get(EntryCodecs.toTree(full), "loot.overrides");
            String patch = pers.roinflam.structworkshop.client.ui.screen.logic.Draft.toJson(
                    Map.of("loot.overrides", arr));
            check(pers.roinflam.structworkshop.client.ui.screen.logic.Draft.utf8Bytes(patch)
                    <= C2SEntryEdit.MAX_JSON_BYTES, "256 条的补丁超过单包上限：" + patch.length());

            List<StructureEntry.LootOverride> over = new ArrayList<>(many);
            over.add(many.get(0));
            StructureEntry tooMany = base.withLoot(new StructureEntry.LootRules(base.loot().mode(),
                    base.loot().table(), over));
            List<FieldError> e2 = EntryValidator.validate(tooMany, ctx);
            check(has(e2, "valid.too_many", Severity.ERROR) && EntryValidator.hasErrors(e2), "257 条应是错误");
            check(has(e2, "valid.dup_loot_pos", Severity.WARNING), "重复坐标应有警告");

            // pruned：只留还是容器的坐标，顺序不变；一条都没去掉时返回原对象
            StructureEntry.LootRules l = new StructureEntry.LootRules(base.loot().mode(), base.loot().table(), List.of(
                    new StructureEntry.LootOverride(new BlockPos(1, 0, 0), pers.roinflam.structworkshop.data.LootMode.KEEP, null),
                    new StructureEntry.LootOverride(new BlockPos(2, 0, 0), pers.roinflam.structworkshop.data.LootMode.EMPTY, null),
                    new StructureEntry.LootOverride(new BlockPos(3, 0, 0), pers.roinflam.structworkshop.data.LootMode.TABLE, null)));
            StructureEntry.LootRules p = l.pruned(List.of(new BlockPos(3, 0, 0), new BlockPos(1, 0, 0)));
            check(p.overrides().size() == 2 && p.overrides().get(0).pos().getX() == 1
                    && p.overrides().get(1).pos().getX() == 3, "pruned 结果不对：" + p.overrides());
            check(l.pruned(List.of(new BlockPos(1, 0, 0), new BlockPos(2, 0, 0), new BlockPos(3, 0, 0))) == l,
                    "没去掉的时候应返回原对象");
        });
    }

    // ------------------------------------------------------------------
    // 测试：PieceData（设计 5.7）
    // ------------------------------------------------------------------

    private static PieceData samplePiece(Rotation r, Mirror m) throws EntryFormatException {
        StructureEntry e = sampleEntry();
        return new PieceData(SwIds.PIECE_VERSION, "seaside_hut", "3f1c9a0d6b2e4f77", new Vec3i(12, 8, 15),
                new BlockPos(-100, 63, 250), r, m, 0x1234_5678_9abc_def0L, -3, e.terrain(), e.blocks(),
                e.entities(), e.loot());
    }

    @GameTest(template = EMPTY)
    public static void pieceDataSaveLoad(GameTestHelper helper) {
        run(helper, () -> {
            PieceData d = samplePiece(Rotation.CLOCKWISE_90, Mirror.LEFT_RIGHT);
            check(d.valid() && !PieceData.INVALID.valid(), "valid() 不对");
            check(d.rotatedSize().equals(new Vec3i(15, 8, 12)), "转 90 度后 x、z 应互换");
            check(samplePiece(Rotation.CLOCKWISE_180, Mirror.NONE).rotatedSize().equals(new Vec3i(12, 8, 15)),
                    "转 180 度尺寸不变");
            BoundingBox box = d.box();
            check(box.minX() == -100 && box.minY() == 63 && box.minZ() == 250 && box.maxX() == -100 + 15 - 1
                    && box.maxY() == 63 + 8 - 1 && box.maxZ() == 250 + 12 - 1, "包围盒不对：" + box);

            CompoundTag tag = d.save();
            List<String> keys = List.of("Ver", "Sid", "Hash", "Size", "Org", "Rot", "Mir", "Seed", "Ground",
                    "Terrain", "Blocks", "Entities", "Loot");
            for (String k : keys) {
                check(tag.contains(k), "piece NBT 缺键 " + k);
            }
            check(PieceData.load(tag).equals(d), "存读往返后不同");
            for (Rotation r : Rotation.values()) {
                for (Mirror m : Mirror.values()) {
                    PieceData p = samplePiece(r, m);
                    check(PieceData.load(p.save()).equals(p), "旋转 " + r + " 镜像 " + m + " 存读不同");
                }
            }

            for (String k : keys) {
                CompoundTag missing = tag.copy();
                missing.remove(k);
                check(!PieceData.load(missing).valid(), "缺 " + k + " 应返回 INVALID");
            }
            CompoundTag wrongType = tag.copy();
            wrongType.putString("Size", "12,8,15");
            check(!PieceData.load(wrongType).valid(), "Size 类型错应返回 INVALID");
            CompoundTag badRot = tag.copy();
            badRot.putString("Rot", "sideways");
            check(!PieceData.load(badRot).valid(), "不认识的旋转应返回 INVALID");
            CompoundTag newer = tag.copy();
            newer.putInt("Ver", SwIds.PIECE_VERSION + 1);
            check(!PieceData.load(newer).valid(), "版本比当前新应返回 INVALID");
            CompoundTag badTerrain = tag.copy();
            badTerrain.putString("Terrain", "x");
            check(!PieceData.load(badTerrain).valid(), "参数段不是复合标签应返回 INVALID");
            check(!PieceData.load(new CompoundTag()).valid(), "空标签应返回 INVALID");

            // 承载 piece：读坏数据不抛异常；好数据经父类的存档格式往返
            StructurePieceSerializationContext ctx = StructurePieceSerializationContext.fromLevel(helper.getLevel());
            WorkshopPiece good = new WorkshopPiece(d);
            check(good.getBoundingBox().equals(box) && good.getGroundLevelDelta() == -3
                    && good.getTerrainAdjustment() == d.terrain().adapt(), "piece 的包围盒 / 嵌入 / 融合不对");
            WorkshopPiece reloaded = new WorkshopPiece(ctx, good.createTag(ctx));
            check(reloaded.data().equals(d) && reloaded.getBoundingBox().equals(box), "piece 存档往返后不同");
            CompoundTag broken = good.createTag(ctx);
            broken.getCompound("SW").putString("Hash", "x");
            broken.getCompound("SW").remove("Seed");
            WorkshopPiece bad = new WorkshopPiece(ctx, broken);
            check(!bad.data().valid() && bad.getTerrainAdjustment() == TerrainAdjustment.NONE,
                    "坏 piece 应标 INVALID 且不融合地形");
            WorkshopPiece empty = new WorkshopPiece(ctx, new CompoundTag());
            check(!empty.data().valid(), "空 NBT 的 piece 应标 INVALID");
        });
    }

    // ------------------------------------------------------------------
    // 测试：阶段 0 的语言键（11.2、12.7）
    // ------------------------------------------------------------------

    private static JsonObject langFile(String locale) throws Exception {
        String path = "/assets/" + SwIds.MODID + "/lang/" + locale + ".json";
        try (java.io.InputStream in = CoreCodecTests.class.getResourceAsStream(path)) {
            check(in != null, "找不到语言文件 " + path);
            return JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
    }

    private static int placeholders(String s) {
        int n = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("%(\\d+\\$)?s").matcher(s);
        while (m.find()) {
            n++;
        }
        return n;
    }

    /** 校验键、失败原因、状态、稀有度、权限、物品这些阶段 0 的键，中英文都在，占位符个数一致。 */
    @GameTest(template = EMPTY)
    public static void langFilesCoverStageZeroKeys(GameTestHelper helper) {
        run(helper, () -> {
            JsonObject zh = langFile("zh_cn");
            JsonObject en = langFile("en_us");
            List<String> need = new ArrayList<>(List.of("item.structworkshop.selection_wand",
                    "itemGroup.structworkshop", "key.categories.structworkshop", "structworkshop.check.slope_detail",
                    "structworkshop.rarity.custom", "structworkshop.rarity.estimate"));
            for (String k : VALID_KEYS) {
                need.add("structworkshop." + k);
            }
            for (RejectReason r : RejectReason.values()) {
                need.add(r.langKey());
                need.add(r.checkKey());
            }
            for (Rarity r : Rarity.values()) {
                need.add(r.langKey());
            }
            for (String s : List.of("template_missing", "template_broken", "json_broken", "no_biome_match",
                    "newer_format", "new_import", "too_big_natural")) {
                need.add("structworkshop.status." + s);
            }
            for (String p : List.of("view", "edit", "place", "admin")) {
                need.add("structworkshop.perm." + p);
                need.add("structworkshop.perm." + p + ".desc");
            }
            for (String k : need) {
                check(zh.has(k), "zh_cn 缺 " + k);
                check(en.has(k), "en_us 缺 " + k);
            }
            check(zh.keySet().equals(en.keySet()), "中英文的键不一致");
            for (String k : zh.keySet()) {
                check(placeholders(zh.get(k).getAsString()) == placeholders(en.get(k).getAsString()),
                        k + " 中英文的占位符个数不同");
            }
            // FieldError.langKey 补前缀后正好是语言文件里的键
            check(zh.has(FieldError.error("x", "valid.range", "x", "1", "2").langKey()), "langKey 应补上模组前缀");
        });
    }

    /** 缺失方块规则 JSON（设计 15.4「映射怎么表示」）：三种值、写出时 null 不丢、读不懂的几种。 */
    @GameTest(template = EMPTY)
    public static void remapRuleJson(GameTestHelper helper) {
        run(helper, () -> {
            String text = """
                    {"somemod:fancy_stairs": "minecraft:oak_stairs", "somemod:lamp": "", "othermod:pipe": null,
                     "Bad Name!": "minecraft:stone"}""";
            Map<String, RemapRule> m = RemapRule.parse(text);
            check(m.size() == 4, "应读出 4 条：" + m);
            check(m.get("somemod:fancy_stairs").equals(RemapRule.replace(ResourceLocation.fromNamespaceAndPath("minecraft", "oak_stairs"))),
                    "字符串应是换成");
            check(m.get("somemod:lamp").equals(RemapRule.VOID), "空串应是清空");
            check(m.get("othermod:pipe").equals(RemapRule.KEEP), "null 应是保留");
            check(m.get("Bad Name!").action() == RemapAction.REPLACE, "键按原样收，不要求是合法的资源路径");
            check(new ArrayList<>(m.keySet()).equals(List.of("somemod:fancy_stairs", "somemod:lamp", "othermod:pipe",
                    "Bad Name!")), "顺序应和文本一样");
            String out = RemapRule.toJson(m);
            JsonObject back = JsonParser.parseString(out).getAsJsonObject();
            check(back.has("othermod:pipe") && back.get("othermod:pipe").isJsonNull(), "写出时 null 不能丢：" + out);
            check(RemapRule.parse(out).equals(m), "写出再读回应相同");
            check(RemapRule.parse("{}").isEmpty(), "空对象是空表");

            String[][] bad = {{"[]", "msg.remap_bad_json"}, {"{", "msg.remap_bad_json"},
                    {"{\"a\": 3}", "msg.remap_bad_value"}, {"{\"a\": \"Bad Target\"}", "msg.remap_bad_value"},
                    {"{\"a\": {}}", "msg.remap_bad_value"}, {"{\"\": \"\"}", "msg.remap_bad_name"},
                    {"{\"" + "x".repeat(RemapRule.MAX_NAME + 1) + "\": \"\"}", "msg.remap_bad_name"}};
            for (String[] c : bad) {
                try {
                    RemapRule.parse(c[0]);
                    check(false, c[0] + " 应读不出来");
                } catch (RemapRule.BadRules e) {
                    check(e.key.equals(c[1]), c[0] + " 的原因应是 " + c[1] + "，实际 " + e.key);
                }
            }
            JsonObject many = new JsonObject();
            for (int i = 0; i <= RemapRule.MAX_RULES; i++) {
                many.addProperty("m:b" + i, "");
            }
            try {
                RemapRule.parse(many);
                check(false, "超过上限应读不出来");
            } catch (RemapRule.BadRules e) {
                check(e.key.equals("msg.remap_too_many"), "超过上限的原因不对：" + e.key);
            }
            many.remove("m:b0");
            check(RemapRule.parse(many).size() == RemapRule.MAX_RULES, "正好上限条应能读");
            expectThrows(IllegalArgumentException.class, "换成不带目标",
                    () -> new RemapRule(RemapAction.REPLACE, null));
            expectThrows(IllegalArgumentException.class, "清空带目标",
                    () -> new RemapRule(RemapAction.VOID, ResourceLocation.fromNamespaceAndPath("minecraft", "stone")));
        });
    }
}
