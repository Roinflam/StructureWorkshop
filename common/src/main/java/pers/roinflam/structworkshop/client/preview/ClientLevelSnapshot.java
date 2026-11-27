package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import pers.roinflam.structworkshop.data.SelectionBox;

/**
 * 保存框预览用的客户端世界快照（设计 10.6「数据」）。后台线程不能直接读 ClientLevel：区块卸载、方块更新包都在主线程改区块段，
 * 原版区块重建也是先在主线程拷一份 RenderChunkRegion。所以这里在主线程把选区覆盖到的每个区块段拷一份
 * （PalettedContainer.copy 只复制调色板和位数组，很快），之后烘焙和计数只读这份拷贝；
 * 没加载的区块按空气算并记下来，界面据此提示。
 */
public final class ClientLevelSnapshot implements BlockSource {
    private final int minX, minY, minZ;
    private final int sx, sy, sz;
    private final int secX0, secY0, secZ0, secNX, secNY, secNZ;
    /** 按 (secY, secZ, secX) 排的区块段拷贝；全空气或没加载的是 null。 */
    private final PalettedContainer<BlockState>[] sections;
    private final boolean unloaded;
    private final int entities;

    @SuppressWarnings("unchecked")
    private ClientLevelSnapshot(BoundingBox b, @Nullable ClientLevel level) {
        this.minX = b.minX();
        this.minY = b.minY();
        this.minZ = b.minZ();
        this.sx = b.getXSpan();
        this.sy = b.getYSpan();
        this.sz = b.getZSpan();
        this.secX0 = SectionPos.blockToSectionCoord(b.minX());
        this.secY0 = SectionPos.blockToSectionCoord(b.minY());
        this.secZ0 = SectionPos.blockToSectionCoord(b.minZ());
        this.secNX = SectionPos.blockToSectionCoord(b.maxX()) - secX0 + 1;
        this.secNY = SectionPos.blockToSectionCoord(b.maxY()) - secY0 + 1;
        this.secNZ = SectionPos.blockToSectionCoord(b.maxZ()) - secZ0 + 1;
        this.sections = new PalettedContainer[secNX * secNY * secNZ];
        boolean missing = level == null;
        int ents = 0;
        if (level != null) {
            for (int cz = 0; cz < secNZ; cz++) {
                for (int cx = 0; cx < secNX; cx++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(secX0 + cx, secZ0 + cz, ChunkStatus.FULL, false);
                    if (chunk == null) {
                        missing = true;
                        continue;
                    }
                    for (int cy = 0; cy < secNY; cy++) {
                        int idx = level.getSectionIndexFromSectionY(secY0 + cy);
                        if (idx < 0 || idx >= chunk.getSections().length) {
                            continue;
                        }
                        LevelChunkSection sec = chunk.getSection(idx);
                        if (sec == null || sec.hasOnlyAir()) {
                            continue;
                        }
                        sections[(cy * secNZ + cz) * secNX + cx] = sec.getStates().copy();
                    }
                }
            }
            ents = level.getEntities((Entity) null, AABB.of(b), e -> !(e instanceof Player)).size();
        }
        this.unloaded = missing;
        this.entities = ents;
    }

    /** 必须在客户端主线程调：当场拷下选区覆盖的区块段。选区不在当前维度时整个按没加载算。 */
    public static ClientLevelSnapshot capture(SelectionBox box) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != null && !level.dimension().equals(box.dim())) {
            level = null;
        }
        return new ClientLevelSnapshot(box.box(), level);
    }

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
        int wx = minX + x, wy = minY + y, wz = minZ + z;
        int cx = SectionPos.blockToSectionCoord(wx) - secX0;
        int cy = SectionPos.blockToSectionCoord(wy) - secY0;
        int cz = SectionPos.blockToSectionCoord(wz) - secZ0;
        PalettedContainer<BlockState> c = sections[(cy * secNZ + cz) * secNX + cx];
        if (c == null) {
            return null;
        }
        BlockState s = c.get(wx & 15, wy & 15, wz & 15);
        // 和模板预览一样：structure_void、拼图方块不画
        return s.isAir() || s.is(Blocks.STRUCTURE_VOID) || s.is(Blocks.JIGSAW) ? null : s;
    }

    @Override
    public boolean partiallyUnloaded() {
        return unloaded;
    }

    @Override
    public int entityCount() {
        return entities;
    }
}
