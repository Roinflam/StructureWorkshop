package pers.roinflam.structworkshop.platform.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/** Fabric 上登记都能在客户端初始化时直接交给 Fabric API，不用像 Forge 那样攒到注册事件里。 */
public final class FabricClientPlatform implements ClientPlatform {
    private static final TextureAtlasSprite[] NO_SPRITES = new TextureAtlasSprite[0];
    private static volatile boolean spriteHandleChecked;
    @Nullable
    private static volatile MethodHandle markSpriteActive;

    @Override
    public KeyMapping newKeyMapping(String name, InputConstants.Type type, int keyCode, String category) {
        return new KeyMapping(name, type, keyCode, category);
    }

    @Override
    public void registerKeyMapping(KeyMapping key) {
        KeyBindingHelper.registerKeyBinding(key);
    }

    @Override
    public void registerCoreShader(ResourceLocation id, VertexFormat format, Consumer<ShaderInstance> onLoad) {
        CoreShaderRegistrationCallback.EVENT.register(context -> context.register(id, format, onLoad));
    }

    @Override
    public void registerReloadListener(ResourceLocation id, PreparableReloadListener listener) {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new Identified(id, listener));
    }

    @Override
    public void registerItemProperty(Item item, ResourceLocation id, ClampedItemPropertyFunction function) {
        ItemProperties.register(item, id, function);
    }

    @Override
    public RenderType createRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                                       boolean affectsCrumbling, boolean sortOnUpload, Object compositeState) {
        return RenderTypeAccess.create(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload,
                compositeState);
    }

    @Override
    public void tesselateBlock(BlockState state, BlockPos pos, BlockAndTintGetter level, BakedModel model,
                               PoseStack pose, RandomSource random, boolean ambientOcclusion,
                               Function<RenderType, VertexConsumer> layer) {
        BlockRenderDispatcher brd = Minecraft.getInstance().getBlockRenderer();
        VertexConsumer consumer = layer.apply(ItemBlockRenderTypes.getChunkRenderType(state));
        long seed = state.getSeed(pos);
        random.setSeed(seed);
        if (ambientOcclusion) {
            brd.renderBatched(state, pos, level, pose, consumer, true, random);
        } else if (!model.isVanillaAdapter()) {
            // 渲染 API 的模型（连接纹理之类）只有走 tesselateBlock 才会被渲染器接管，tesselateWithoutAO 只出原版那份面；
            // 代价是这类方块的平滑光照跟着全局设置走
            brd.getModelRenderer().tesselateBlock(level, model, state, pos, pose, consumer, true, random, seed,
                    OverlayTexture.NO_OVERLAY);
        } else {
            brd.getModelRenderer().tesselateWithoutAO(level, model, state, pos, pose, consumer, true, random, seed,
                    OverlayTexture.NO_OVERLAY);
        }
    }

    @Override
    public List<BakedQuad> modelQuads(BakedModel model, BlockState state, @Nullable Direction side,
                                      RandomSource random) {
        return model.getQuads(state, side, random);
    }

    @Override
    public TextureAtlasSprite[] fluidSprites(BlockAndTintGetter level, BlockPos pos, FluidState fluid) {
        FluidRenderHandler handler = FluidRenderHandlerRegistry.INSTANCE.get(fluid.getType());
        return handler == null ? NO_SPRITES : handler.getFluidSprites(level, pos, fluid);
    }

    @Override
    public boolean sodiumPresent() {
        return FabricLoader.getInstance().isModLoaded("sodium");
    }

    // 反射失败就不标，最多是预览里的水不动。Sodium 0.6 起包名换成 net.caffeinemc，公开接口是带 INSTANCE 的
    // api.texture.SpriteUtil；内部类和旧包名留作后备
    @Override
    public void markSpriteActive(TextureAtlasSprite sprite) {
        if (!spriteHandleChecked) {
            spriteHandleChecked = true;
            if (sodiumPresent()) {
                markSpriteActive = findSpriteHandle();
            }
        }
        MethodHandle h = markSpriteActive;
        if (h == null) {
            return;
        }
        try {
            h.invoke(sprite);
        } catch (Throwable t) {
            markSpriteActive = null;
        }
    }

    @Nullable
    private static MethodHandle findSpriteHandle() {
        MethodType type = MethodType.methodType(void.class, TextureAtlasSprite.class);
        try {
            Class<?> api = Class.forName("net.caffeinemc.mods.sodium.api.texture.SpriteUtil");
            Object instance = api.getField("INSTANCE").get(null);
            return MethodHandles.publicLookup().findVirtual(api, "markSpriteActive", type).bindTo(instance);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // 换下一个
        }
        for (String name : new String[]{"net.caffeinemc.mods.sodium.client.render.texture.SpriteUtil",
                "me.jellysquid.mods.sodium.client.render.texture.SpriteUtil"}) {
            try {
                return MethodHandles.publicLookup().findStatic(Class.forName(name), "markSpriteActive", type);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // 换下一个
            }
        }
        return null;
    }

    private record Identified(ResourceLocation id, PreparableReloadListener delegate)
            implements IdentifiableResourceReloadListener {
        @Override
        public ResourceLocation getFabricId() {
            return id;
        }

        @Override
        public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager manager,
                                              ProfilerFiller prepareProfiler, ProfilerFiller applyProfiler,
                                              Executor background, Executor game) {
            return delegate.reload(barrier, manager, prepareProfiler, applyProfiler, background, game);
        }

        @Override
        public String getName() {
            return delegate.getName();
        }
    }

    // CompositeState 在原版里受保护，只有 RenderType 的子类里能写出这个类型；构造器从不调用
    private static final class RenderTypeAccess extends RenderType {
        private RenderTypeAccess() {
            super("", null, VertexFormat.Mode.QUADS, 0, false, false, () -> {
            }, () -> {
            });
            throw new UnsupportedOperationException();
        }

        static RenderType create(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                                 boolean affectsCrumbling, boolean sortOnUpload, Object compositeState) {
            return RenderType.create(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload,
                    (CompositeState) compositeState);
        }
    }
}
