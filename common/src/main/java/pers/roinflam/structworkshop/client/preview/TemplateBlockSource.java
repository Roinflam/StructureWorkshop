package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 模板当烘焙来源：调色板先换成「要画的样子」——空位、空气、structure_void、拼图方块都不画，
 * 认不出的方块换成品红混凝土当占位，这样外表面照常剔除、缺了什么一眼能看出来。
 */
public final class TemplateBlockSource implements BlockSource {
    /** 认不出的方块画成这个。 */
    public static final BlockState MISSING_PLACEHOLDER = Blocks.MAGENTA_CONCRETE.defaultBlockState();

    private final SwTemplate template;
    private final BlockState[] render;
    private final int missingKinds;

    public TemplateBlockSource(SwTemplate template) {
        this.template = template;
        int n = template.paletteSize();
        this.render = new BlockState[n];
        int missing = 0;
        for (int i = 0; i < n; i++) {
            if (i == SwTemplate.VOID) {
                continue;
            }
            if (template.missing(i)) {
                render[i] = MISSING_PLACEHOLDER;
                missing++;
                continue;
            }
            BlockState s = template.state(i);
            if (s.isAir() || s.is(Blocks.STRUCTURE_VOID) || s.is(Blocks.JIGSAW)) {
                continue;
            }
            render[i] = s;
        }
        this.missingKinds = template.meta().missingBlocks().isEmpty() ? missing
                : Math.max(missing, template.meta().missingBlocks().size());
    }

    public SwTemplate template() {
        return template;
    }

    @Override
    public int sizeX() {
        return template.sizeX();
    }

    @Override
    public int sizeY() {
        return template.sizeY();
    }

    @Override
    public int sizeZ() {
        return template.sizeZ();
    }

    @Nullable
    @Override
    public BlockState stateAt(int x, int y, int z) {
        return render[template.indexAt(x, y, z)];
    }

    /** 按线性索引取（遍历整个模板时省掉一次乘法）。 */
    @Nullable
    public BlockState stateAtLinear(int linear) {
        return render[template.indexAt(linear)];
    }

    @Nullable
    @Override
    public CompoundTag blockEntityAt(int x, int y, int z) {
        return template.blockEntityAt(template.linear(x, y, z));
    }

    @Override
    public int missingKinds() {
        return missingKinds;
    }

    @Override
    public long nonEmptyEstimate() {
        return template.nonAirCount();
    }

    @Override
    public int entityCount() {
        return template.entities().size();
    }
}
