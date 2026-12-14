package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

// 不确定的一律答「有 / 不知道」：客户端看不全注册表，免得误报成错
public interface ValidationContext {
    boolean dimensionKnown(ResourceLocation id);

    boolean biomeKnown(ResourceLocation id);

    boolean biomeTagKnown(ResourceLocation id);

    // -1 表示不知道
    int biomeMatchCount(StructureEntry.Where where);

    boolean structureSetKnown(ResourceLocation id);

    boolean lootTableKnown(ResourceLocation id);

    boolean blockKnown(ResourceLocation id);

    boolean blockTagKnown(ResourceLocation id);

    List<StructureEntry> others();

    Limits limits();

    default int dimensionMinY(ResourceLocation id) {
        return Integer.MIN_VALUE;
    }

    default int dimensionMaxY(ResourceLocation id) {
        return Integer.MAX_VALUE;
    }

    default boolean dimensionHasCeiling(ResourceLocation id) {
        return false;
    }

    // 服务端是剥离命令方块开着时的命令方块；客户端不知道配置，一律不拦
    default boolean blockForbidden(ResourceLocation id) {
        return false;
    }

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
