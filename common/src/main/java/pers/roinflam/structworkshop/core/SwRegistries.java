package pers.roinflam.structworkshop.core;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import pers.roinflam.structworkshop.item.WandItem;
import pers.roinflam.structworkshop.platform.PlatformRegistry;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.platform.Registered;
import pers.roinflam.structworkshop.worldgen.WorkshopPlacement;
import pers.roinflam.structworkshop.worldgen.WorkshopStructure;

/**
 * 本模组的全部注册：物品、创造栏，以及自定义的结构类型、放置类型、piece 类型。类一加载就登记（Forge 系延到注册事件、
 * Fabric 当场注册），所以要在模组初始化阶段第一次碰它，入口调 {@link #register()} 就是为了这个。
 * 物品和创造栏受启动开关 registerWandItem 管：关掉时根本不登记，WAND 永远不 present。
 * 结构 / 放置 / piece 类型不进注册表同步，没装本模组的客户端不受影响，照常注册。
 */
public final class SwRegistries {
    private static final PlatformRegistry REG = PlatformRegistry.get();
    private static final boolean WAND_ITEM = StartupConfig.registerWandItem();

    public static final Registered<WandItem> WAND = WAND_ITEM
            ? REG.register(Registries.ITEM, "selection_wand", WandItem::new)
            : new Absent<>(ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "selection_wand"));

    /** 创造栏「结构工坊」：图标是选区杖，内容只有选区杖。 */
    public static final Registered<CreativeModeTab> TAB = WAND_ITEM
            ? REG.register(Registries.CREATIVE_MODE_TAB, "main", () -> REG.creativeTabBuilder()
                    .title(Component.translatable("itemGroup.structworkshop"))
                    // 连着没装本模组的服时注册表同步会把杖摘掉
                    .icon(() -> WAND.isPresent() ? new ItemStack(WAND.get()) : ItemStack.EMPTY)
                    .displayItems((params, output) -> {
                        if (WAND.isPresent()) {
                            output.accept(WAND.get());
                        }
                    })
                    .build())
            : new Absent<>(ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "main"));

    public static final Registered<StructureType<WorkshopStructure>> STRUCTURE = REG.register(Registries.STRUCTURE_TYPE,
            "workshop", () -> (StructureType<WorkshopStructure>) () -> WorkshopStructure.CODEC);
    public static final Registered<StructurePlacementType<WorkshopPlacement>> PLACEMENT = REG.register(
            Registries.STRUCTURE_PLACEMENT, "workshop",
            () -> (StructurePlacementType<WorkshopPlacement>) () -> WorkshopPlacement.CODEC);
    public static final Registered<StructurePieceType> PIECE = REG.register(Registries.STRUCTURE_PIECE, "piece",
            () -> (StructurePieceType) (ctx, tag) -> PlatformWorldgen.get().readPiece(ctx, tag));

    private SwRegistries() {
    }

    /** 模组初始化阶段调一次：触发上面的登记。 */
    public static void register() {
        // 字段在类初始化时就登记好了，这里只是确保类在这个时候被加载
    }

    private record Absent<T>(ResourceLocation id) implements Registered<T> {
        @Override
        public T get() {
            throw new IllegalStateException(id + " is not registered (registerWandItem = false)");
        }

        @Override
        public boolean isPresent() {
            return false;
        }
    }
}
