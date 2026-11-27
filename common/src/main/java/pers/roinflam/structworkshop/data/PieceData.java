package pers.roinflam.structworkshop.data;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * 一个已经定下的结构 piece 的全部放置参数（设计 5.7）。定下之后不再受配置改动影响，
 * 所以模板哈希、变换和各参数段都存在里面。存盘键见 {@link #save()}。
 */
public record PieceData(int version, String sid, String hash, Vec3i size, BlockPos origin, Rotation rotation,
                        Mirror mirror, long seed, int groundDelta, StructureEntry.TerrainRules terrain,
                        StructureEntry.BlockRules blocks, StructureEntry.EntityRules entities,
                        StructureEntry.LootRules loot) {
    /** 读不出来的数据：version 为 0，postProcess 看到它什么都不做。 */
    public static final PieceData INVALID = new PieceData(0, "", "", Vec3i.ZERO, BlockPos.ZERO, Rotation.NONE,
            Mirror.NONE, 0L, 0, StructureEntry.TerrainRules.DEFAULT, StructureEntry.BlockRules.DEFAULT,
            StructureEntry.EntityRules.DEFAULT, StructureEntry.LootRules.DEFAULT);

    public boolean valid() {
        return version > 0;
    }

    /** 变换后的尺寸：转 90 / 270 度时 x、z 互换。 */
    public Vec3i rotatedSize() {
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            return new Vec3i(size.getZ(), size.getY(), size.getX());
        }
        return size;
    }

    /** 从 origin（变换后包围盒的最小角）起、rotatedSize 大小的包围盒。 */
    public BoundingBox box() {
        Vec3i s = rotatedSize();
        return new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + Math.max(1, s.getX()) - 1,
                origin.getY() + Math.max(1, s.getY()) - 1,
                origin.getZ() + Math.max(1, s.getZ()) - 1);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("Ver", version);
        t.putString("Sid", sid);
        t.putString("Hash", hash);
        t.putIntArray("Size", new int[]{size.getX(), size.getY(), size.getZ()});
        t.putIntArray("Org", new int[]{origin.getX(), origin.getY(), origin.getZ()});
        t.putString("Rot", rotation.getSerializedName());
        t.putString("Mir", mirror.getSerializedName());
        t.putLong("Seed", seed);
        t.putInt("Ground", groundDelta);
        t.put("Terrain", EntryCodecs.toNbt(EntryCodecs.TERRAIN, terrain));
        t.put("Blocks", EntryCodecs.toNbt(EntryCodecs.BLOCKS, blocks));
        t.put("Entities", EntryCodecs.toNbt(EntryCodecs.ENTITIES, entities));
        t.put("Loot", EntryCodecs.toNbt(EntryCodecs.LOOT, loot));
        return t;
    }

    /** 读 piece 数据；缺键、类型错、版本比当前新都返回 {@link #INVALID}，不抛异常。 */
    public static PieceData load(CompoundTag t) {
        try {
            if (!t.contains("Ver", Tag.TAG_ANY_NUMERIC)) {
                return INVALID;
            }
            int ver = t.getInt("Ver");
            if (ver < 1 || ver > SwIds.PIECE_VERSION) {
                return INVALID;
            }
            if (!t.contains("Sid", Tag.TAG_STRING) || !t.contains("Hash", Tag.TAG_STRING)
                    || !t.contains("Size", Tag.TAG_INT_ARRAY) || !t.contains("Org", Tag.TAG_INT_ARRAY)
                    || !t.contains("Rot", Tag.TAG_STRING) || !t.contains("Mir", Tag.TAG_STRING)
                    || !t.contains("Seed", Tag.TAG_ANY_NUMERIC) || !t.contains("Ground", Tag.TAG_ANY_NUMERIC)
                    || !t.contains("Terrain", Tag.TAG_COMPOUND) || !t.contains("Blocks", Tag.TAG_COMPOUND)
                    || !t.contains("Entities", Tag.TAG_COMPOUND) || !t.contains("Loot", Tag.TAG_COMPOUND)) {
                return INVALID;
            }
            int[] size = t.getIntArray("Size");
            int[] org = t.getIntArray("Org");
            if (size.length != 3 || org.length != 3 || size[0] < 1 || size[1] < 1 || size[2] < 1) {
                return INVALID;
            }
            Rotation rot = Rotation.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf(t.getString("Rot"))).result()
                    .orElse(null);
            Mirror mir = Mirror.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf(t.getString("Mir"))).result()
                    .orElse(null);
            if (rot == null || mir == null) {
                return INVALID;
            }
            return new PieceData(ver, t.getString("Sid"), t.getString("Hash"),
                    new Vec3i(size[0], size[1], size[2]), new BlockPos(org[0], org[1], org[2]), rot, mir,
                    t.getLong("Seed"), t.getInt("Ground"),
                    EntryCodecs.fromNbt(EntryCodecs.TERRAIN, t.get("Terrain")),
                    EntryCodecs.fromNbt(EntryCodecs.BLOCKS, t.get("Blocks")),
                    EntryCodecs.fromNbt(EntryCodecs.ENTITIES, t.get("Entities")),
                    EntryCodecs.fromNbt(EntryCodecs.LOOT, t.get("Loot")));
        } catch (Exception e) {
            return INVALID;
        }
    }
}
