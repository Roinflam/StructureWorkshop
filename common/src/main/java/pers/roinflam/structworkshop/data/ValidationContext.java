package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * 校验时对「当前游戏里有什么」的查询。服务端用注册表实现，客户端用自己能看到的数据实现，
 * 不确定的一律回答「有 / 不知道」，免得把别的整合包里的内容误报成错。
 */
public interface ValidationContext {
    boolean dimensionKnown(ResourceLocation id);

    boolean biomeKnown(ResourceLocation id);

    boolean biomeTagKnown(ResourceLocation id);

    /** 群系条件在当前世界里匹配到几个群系；-1 表示不知道。 */
    int biomeMatchCount(StructureEntry.Where where);

    boolean structureSetKnown(ResourceLocation id);

    boolean lootTableKnown(ResourceLocation id);

    boolean blockKnown(ResourceLocation id);

    boolean blockTagKnown(ResourceLocation id);

    /** 库里别的条目（用来查「间距 / 位置种子全一样」）。 */
    List<StructureEntry> others();

    Limits limits();

    /** 维度的最低建造高度；不知道时返回 {@link Integer#MIN_VALUE}。 */
    default int dimensionMinY(ResourceLocation id) {
        return Integer.MIN_VALUE;
    }

    /** 维度的最高建造高度（含）；不知道时返回 {@link Integer#MAX_VALUE}。 */
    default int dimensionMaxY(ResourceLocation id) {
        return Integer.MAX_VALUE;
    }

    /** 维度有没有顶棚（下界这类）；不知道时当没有。 */
    default boolean dimensionHasCeiling(ResourceLocation id) {
        return false;
    }

    /** 不许当替换目标的方块（服务端：剥离命令方块开着时的命令方块）；客户端不知道配置，一律不拦。 */
    default boolean blockForbidden(ResourceLocation id) {
        return false;
    }

    /** 什么都认、什么都不报：用于只想检查数值范围的场合。 */
    ValidationContext LENIENT = new ValidationContext() {
        @Override
        public boolean dimensionKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public boolean biomeKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public boolean biomeTagKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public int biomeMatchCount(StructureEntry.Where where) {
            return -1;
        }

        @Override
        public boolean structureSetKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public boolean lootTableKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public boolean blockKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public boolean blockTagKnown(ResourceLocation id) {
            return true;
        }

        @Override
        public List<StructureEntry> others() {
            return List.of();
        }

        @Override
        public Limits limits() {
            return Limits.DEFAULT;
        }
    };
}
