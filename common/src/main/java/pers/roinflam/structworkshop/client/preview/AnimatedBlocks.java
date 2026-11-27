package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.SkullModelBase;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.WallSkullBlock;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import org.slf4j.Logger;

/**
 * 区块网格里画不出来的方块（RenderShape.ENTITYBLOCK_ANIMATED：箱子、床、旗帜、潜影盒、头颅……），每帧单独画（设计 10.6「动画方块」）。
 *
 * <p>当物品画（renderSingleBlock 的那条分支是 new ItemStack 再 renderByItem）不需要世界，但物品渲染只认默认朝向，
 * 所以按方块属性自己摆。床、箱子、旗帜、头颅这几种用原版渲染器同一套模型自己画：
 * 床按 PART 各画自己那段（物品渲染在 level 为 null 时头脚两段都画，一格画一次就成了错开叠着的两张床）；
 * 箱子按 TYPE 画单箱或大箱子的左 / 右半（level 为 null 时箱子渲染器一律按单箱画，大箱子会变成两个小箱子）；
 * 旗帜、头颅站立的按 ROTATION_16 转，挂墙的按 FACING 转并贴墙。其余带水平 FACING 的当物品画再按朝向转。
 *
 * <p>都在渲染线程画，模型从 EntityModelSet 现烘一份留着，资源重载后清掉重烘。
 */
final class AnimatedBlocks {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 每帧最多画这么多个，再多的画成半透明灰块。 */
    static final int MAX_ANIMATED = 512;
    /** 实验性的方块实体渲染器最多画这么多个。 */
    static final int MAX_BLOCK_ENTITIES = 128;

    /** 一个要单独画的方块：局部坐标、状态、方块实体 NBT（只有模板有）。 */
    record Entry(BlockPos pos, BlockState state, @Nullable CompoundTag nbt) {
    }

    private static Models models;
    /** 方块实体渲染器第一次抛异常就拉黑这个类，之后不再试。 */
    private static final Set<Class<?>> BROKEN = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private AnimatedBlocks() {
    }

    /** 资源重载：模型要重烘，拉黑名单也清掉（可能是换了资源包才好的）。 */
    static void invalidate() {
        models = null;
        BROKEN.clear();
    }

    /** 判断方块在网格里画不出来、要单独画。 */
    static boolean isAnimated(BlockState state) {
        return state.getRenderShape() == net.minecraft.world.level.block.RenderShape.ENTITYBLOCK_ANIMATED;
    }

    private static final class Models {
        final ModelPart chestLid, chestBottom, chestLock;
        final ModelPart leftLid, leftBottom, leftLock;
        final ModelPart rightLid, rightBottom, rightLock;
        final ModelPart bedHead, bedFoot;
        final ModelPart bannerFlag, bannerPole, bannerBar;
        final Map<SkullBlock.Type, SkullModelBase> skulls;

        Models(EntityModelSet set) {
            ModelPart single = set.bakeLayer(ModelLayers.CHEST);
            chestBottom = single.getChild("bottom");
            chestLid = single.getChild("lid");
            chestLock = single.getChild("lock");
            ModelPart left = set.bakeLayer(ModelLayers.DOUBLE_CHEST_LEFT);
            leftBottom = left.getChild("bottom");
            leftLid = left.getChild("lid");
            leftLock = left.getChild("lock");
            ModelPart right = set.bakeLayer(ModelLayers.DOUBLE_CHEST_RIGHT);
            rightBottom = right.getChild("bottom");
            rightLid = right.getChild("lid");
            rightLock = right.getChild("lock");
            bedHead = set.bakeLayer(ModelLayers.BED_HEAD);
            bedFoot = set.bakeLayer(ModelLayers.BED_FOOT);
            ModelPart banner = set.bakeLayer(ModelLayers.BANNER);
            bannerFlag = banner.getChild("flag");
            bannerPole = banner.getChild("pole");
            bannerBar = banner.getChild("bar");
            skulls = SkullBlockRenderer.createSkullRenderers(set);
        }
    }

    private static Models models() {
        if (models == null) {
            models = new Models(Minecraft.getInstance().getEntityModels());
        }
        return models;
    }

    /**
     * 画一组动画方块。pose 是模型空间（模板局部坐标），调用方已经设好投影、视图和光照，画完自己 endBatch。
     *
     * @return 超出上限没画的那些（调用方画成灰块）
     */
    static List<Entry> render(List<Entry> list, PoseStack pose, MultiBufferSource buffers) {
        int n = Math.min(list.size(), MAX_ANIMATED);
        for (int i = 0; i < n; i++) {
            Entry e = list.get(i);
            pose.pushPose();
            pose.translate(e.pos().getX(), e.pos().getY(), e.pos().getZ());
            try {
                renderOne(e, pose, buffers);
            } catch (RuntimeException ex) {
                LOGGER.debug("preview could not draw {}", e.state(), ex);
            }
            pose.popPose();
        }
        return n < list.size() ? list.subList(n, list.size()) : List.of();
    }

    private static void renderOne(Entry e, PoseStack pose, MultiBufferSource buffers) {
        BlockState s = e.state();
        Block b = s.getBlock();
        int light = LightTexture.FULL_BRIGHT;
        int overlay = OverlayTexture.NO_OVERLAY;
        if (b instanceof BedBlock bed) {
            renderBed(s, bed.getColor(), pose, buffers, light, overlay);
        } else if (b instanceof ChestBlock && s.hasProperty(ChestBlock.TYPE)) {
            renderChest(s, b instanceof TrappedChestBlock, pose, buffers, light, overlay);
        } else if (b instanceof AbstractBannerBlock banner) {
            renderBanner(s, banner.getColor(), e.nbt(), pose, buffers, light, overlay);
        } else if (b instanceof AbstractSkullBlock skull) {
            renderSkull(s, skull, e.nbt(), pose, buffers, light);
        } else {
            if (s.hasProperty(HorizontalDirectionalBlock.FACING)) {
                // 物品渲染按朝南摆，转到方块自己的朝向
                float f = s.getValue(HorizontalDirectionalBlock.FACING).toYRot();
                pose.translate(0.5f, 0.5f, 0.5f);
                pose.mulPose(Axis.YP.rotationDegrees(-f));
                pose.translate(-0.5f, -0.5f, -0.5f);
            }
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buffers, light, overlay);
        }
    }

    /** 照 BedRenderer.renderPiece：每格画自己那段，头 / 脚由 PART 决定。 */
    private static void renderBed(BlockState s, DyeColor color, PoseStack pose, MultiBufferSource buffers, int light,
                                  int overlay) {
        Models m = models();
        Direction facing = s.getValue(BedBlock.FACING);
        ModelPart part = s.getValue(BedBlock.PART) == BedPart.HEAD ? m.bedHead : m.bedFoot;
        Material material = Sheets.BED_TEXTURES[color.getId()];
        pose.pushPose();
        pose.translate(0.0f, 0.5625f, 0.0f);
        pose.mulPose(Axis.XP.rotationDegrees(90.0f));
        pose.translate(0.5f, 0.5f, 0.5f);
        pose.mulPose(Axis.ZP.rotationDegrees(180.0f + facing.toYRot()));
        pose.translate(-0.5f, -0.5f, -0.5f);
        part.render(pose, material.buffer(buffers, RenderType::entitySolid), light, overlay);
        pose.popPose();
    }

    /** 照 ChestRenderer.render（盖子关着）：单箱、大箱子左半、右半各用自己的模型和贴图。 */
    private static void renderChest(BlockState s, boolean trapped, PoseStack pose, MultiBufferSource buffers,
                                    int light, int overlay) {
        Models m = models();
        ChestType type = s.getValue(ChestBlock.TYPE);
        float f = s.getValue(ChestBlock.FACING).toYRot();
        Material material = switch (type) {
            case LEFT -> trapped ? Sheets.CHEST_TRAP_LOCATION_LEFT : Sheets.CHEST_LOCATION_LEFT;
            case RIGHT -> trapped ? Sheets.CHEST_TRAP_LOCATION_RIGHT : Sheets.CHEST_LOCATION_RIGHT;
            default -> trapped ? Sheets.CHEST_TRAP_LOCATION : Sheets.CHEST_LOCATION;
        };
        ModelPart lid = type == ChestType.LEFT ? m.leftLid : type == ChestType.RIGHT ? m.rightLid : m.chestLid;
        ModelPart lock = type == ChestType.LEFT ? m.leftLock : type == ChestType.RIGHT ? m.rightLock : m.chestLock;
        ModelPart bottom = type == ChestType.LEFT ? m.leftBottom
                : type == ChestType.RIGHT ? m.rightBottom : m.chestBottom;
        pose.pushPose();
        pose.translate(0.5f, 0.5f, 0.5f);
        pose.mulPose(Axis.YP.rotationDegrees(-f));
        pose.translate(-0.5f, -0.5f, -0.5f);
        VertexConsumer vc = material.buffer(buffers, RenderType::entityCutout);
        lid.xRot = 0f;
        lock.xRot = 0f;
        lid.render(pose, vc, light, overlay);
        lock.render(pose, vc, light, overlay);
        bottom.render(pose, vc, light, overlay);
        pose.popPose();
    }

    /** 照 BannerRenderer.render：站立的按 ROTATION_16 转，挂墙的按 FACING 转并贴墙；图案取方块实体 NBT 里的 Patterns。 */
    private static void renderBanner(BlockState s, DyeColor base, @Nullable CompoundTag nbt, PoseStack pose,
                                     MultiBufferSource buffers, int light, int overlay) {
        Models m = models();
        pose.pushPose();
        if (s.getBlock() instanceof BannerBlock) {
            pose.translate(0.5f, 0.5f, 0.5f);
            pose.mulPose(Axis.YP.rotationDegrees(-RotationSegment.convertToDegrees(s.getValue(BannerBlock.ROTATION))));
            m.bannerPole.visible = true;
        } else {
            pose.translate(0.5f, -0.16666667f, 0.5f);
            pose.mulPose(Axis.YP.rotationDegrees(-s.getValue(HorizontalDirectionalBlock.FACING).toYRot()));
            pose.translate(0.0f, -0.3125f, -0.4375f);
            m.bannerPole.visible = false;
        }
        pose.pushPose();
        pose.scale(0.6666667f, -0.6666667f, -0.6666667f);
        VertexConsumer vc = ModelBakery.BANNER_BASE.buffer(buffers, RenderType::entitySolid);
        m.bannerPole.render(pose, vc, light, overlay);
        m.bannerBar.render(pose, vc, light, overlay);
        // 预览里旗子不飘，取原版动画里 t = 0 的那一帧
        m.bannerFlag.xRot = (-0.0125f + 0.01f) * (float) Math.PI;
        m.bannerFlag.y = -32.0f;
        BannerRenderer.renderPatterns(pose, buffers, light, overlay, m.bannerFlag, ModelBakery.BANNER_BASE, true, base,
                bannerPatterns(nbt));
        pose.popPose();
        pose.popPose();
        m.bannerPole.visible = true;
    }

    /**
     * 方块实体 NBT 里的 patterns（模板读进来时已经过 DataFixer，旧档的 Patterns 也换成了这个键）。
     * 图案是注册表引用，要带注册表解析；不在世界里、或者图案是没装的模组的，就当没有图案。
     */
    private static BannerPatternLayers bannerPatterns(@Nullable CompoundTag nbt) {
        Minecraft mc = Minecraft.getInstance();
        if (nbt == null || !nbt.contains("patterns") || mc.level == null) {
            return BannerPatternLayers.EMPTY;
        }
        return BannerPatternLayers.CODEC
                .parse(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), nbt.get("patterns"))
                .result().orElse(BannerPatternLayers.EMPTY);
    }

    /** 照 SkullBlockRenderer.render：站立的按 ROTATION_16，挂墙的按 FACING；玩家头有 profile 就用它的皮肤。 */
    private static void renderSkull(BlockState s, AbstractSkullBlock block, @Nullable CompoundTag nbt, PoseStack pose,
                                    MultiBufferSource buffers, int light) {
        Models m = models();
        boolean wall = block instanceof WallSkullBlock;
        Direction dir = wall ? s.getValue(WallSkullBlock.FACING) : null;
        int seg = wall ? RotationSegment.convertToSegment(dir.getOpposite())
                : s.getValue(BlockStateProperties.ROTATION_16);
        SkullBlock.Type type = block.getType();
        SkullModelBase model = m.skulls.get(type);
        if (model == null) {
            return;
        }
        ResolvableProfile profile = null;
        if (nbt != null && nbt.contains("profile")) {
            profile = ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, nbt.get("profile")).result().orElse(null);
        }
        RenderType rt = SkullBlockRenderer.getRenderType(type, profile);
        SkullBlockRenderer.renderSkull(dir, RotationSegment.convertToDegrees(seg), 0f, pose, buffers, light, model, rt);
    }

    /**
     * 实验性的方块实体渲染器（preview.blockEntities，默认关）：loadStatic 建出来、level 保持 null，每次 try/catch，
     * 某个渲染器类第一次抛异常就拉黑。床、箱子、旗帜、头颅不走这条路（上面按规则画）。
     */
    static void renderBlockEntities(List<Entry> list, PoseStack pose, MultiBufferSource buffers) {
        int n = Math.min(list.size(), MAX_BLOCK_ENTITIES);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        HolderLookup.Provider registries = mc.level.registryAccess();
        var dispatcher = mc.getBlockEntityRenderDispatcher();
        for (int i = 0; i < n; i++) {
            Entry e = list.get(i);
            if (e.nbt() == null) {
                continue;
            }
            BlockEntity be;
            try {
                be = BlockEntity.loadStatic(e.pos(), e.state(), e.nbt(), registries);
            } catch (RuntimeException ex) {
                continue;
            }
            if (be == null) {
                continue;
            }
            BlockEntityRenderer<BlockEntity> r = dispatcher.getRenderer(be);
            if (r == null || BROKEN.contains(r.getClass())) {
                continue;
            }
            pose.pushPose();
            pose.translate(e.pos().getX(), e.pos().getY(), e.pos().getZ());
            try {
                r.render(be, 0f, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            } catch (RuntimeException ex) {
                BROKEN.add(r.getClass());
                LOGGER.info("preview block entity renderer {} failed without a level, skipping it from now on",
                        r.getClass().getName(), ex);
            }
            pose.popPose();
        }
    }

    /** 方块实体渲染器那条路要排除的方块（它们有自己的画法）。 */
    static boolean handledSeparately(BlockState s) {
        Block b = s.getBlock();
        return b instanceof BedBlock || b instanceof ChestBlock || b instanceof AbstractBannerBlock
                || b instanceof AbstractSkullBlock;
    }
}
