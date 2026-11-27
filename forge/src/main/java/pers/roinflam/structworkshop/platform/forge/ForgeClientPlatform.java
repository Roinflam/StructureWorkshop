package pers.roinflam.structworkshop.platform.forge;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 登记类的方法先攒着，客户端入口在对应的模组总线事件里调 on… 交出去。
 * 着色器每次资源重载都会重新登记，所以攒下的列表不清空。
 */
public final class ForgeClientPlatform implements ClientPlatform {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<KeyMapping> KEYS = new ArrayList<>();
    private static final List<Shader> SHADERS = new ArrayList<>();
    private static final List<PreparableReloadListener> RELOADERS = new ArrayList<>();
    private static volatile boolean spriteHandleChecked;
    @Nullable
    private static volatile MethodHandle markSpriteActive;

    private record Shader(ResourceLocation id, VertexFormat format, Consumer<ShaderInstance> onLoad) {
    }

    public static synchronized void onRegisterKeys(RegisterKeyMappingsEvent e) {
        KEYS.forEach(e::register);
    }

    public static synchronized void onRegisterShaders(RegisterShadersEvent e) {
        for (Shader s : SHADERS) {
            try {
                e.registerShader(new ShaderInstance(e.getResourceProvider(), s.id(), s.format()), s.onLoad());
            } catch (IOException ex) {
                LOGGER.error("could not load shader {}", s.id(), ex);
            }
        }
    }

    public static synchronized void onRegisterReloadListeners(RegisterClientReloadListenersEvent e) {
        RELOADERS.forEach(e::registerReloadListener);
    }

    @Override
    public KeyMapping newKeyMapping(String name, InputConstants.Type type, int keyCode, String category) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, type, keyCode, category);
    }

    @Override
    public void registerKeyMapping(KeyMapping key) {
        synchronized (ForgeClientPlatform.class) {
            KEYS.add(key);
        }
    }

    @Override
    public void registerCoreShader(ResourceLocation id, VertexFormat format, Consumer<ShaderInstance> onLoad) {
        synchronized (ForgeClientPlatform.class) {
            SHADERS.add(new Shader(id, format, onLoad));
        }
    }

    @Override
    public void registerReloadListener(ResourceLocation id, PreparableReloadListener listener) {
        synchronized (ForgeClientPlatform.class) {
            RELOADERS.add(listener);
        }
    }

    @Override
    public void registerItemProperty(Item item, ResourceLocation id, ClampedItemPropertyFunction function) {
        ItemProperties.register(item, id, function);
    }

    @Override
    public RenderType createRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                                       boolean affectsCrumbling, boolean sortOnUpload, Object compositeState) {
        return RenderType.create(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload,
                (RenderType.CompositeState) compositeState);
    }

    @Override
    public void tesselateBlock(BlockState state, BlockPos pos, BlockAndTintGetter level, BakedModel model,
                               PoseStack pose, RandomSource random, boolean ambientOcclusion,
                               Function<RenderType, VertexConsumer> layer) {
        BlockRenderDispatcher brd = Minecraft.getInstance().getBlockRenderer();
        ModelData data = model.getModelData(level, pos, state, ModelData.EMPTY);
        random.setSeed(state.getSeed(pos));
        for (RenderType rt : model.getRenderTypes(state, random, data)) {
            VertexConsumer consumer = layer.apply(rt);
            if (ambientOcclusion) {
                brd.renderBatched(state, pos, level, pose, consumer, true, random, data, rt);
            } else {
                brd.getModelRenderer().tesselateWithoutAO(level, model, state, pos, pose, consumer, true, random,
                        state.getSeed(pos), OverlayTexture.NO_OVERLAY, data, rt);
            }
        }
    }

    @Override
    public List<BakedQuad> modelQuads(BakedModel model, BlockState state, @Nullable Direction side,
                                      RandomSource random) {
        return model.getQuads(state, side, random, ModelData.EMPTY, null);
    }

    @Override
    public TextureAtlasSprite[] fluidSprites(BlockAndTintGetter level, BlockPos pos, FluidState fluid) {
        return ForgeHooksClient.getFluidSprites(level, pos, fluid);
    }

    @Override
    public boolean sodiumPresent() {
        return ModList.get().isLoaded("embeddium");
    }

    // Embeddium 用的还是 Sodium 0.5 的包名；反射失败就不标，最多是预览里的水不动
    @Override
    public void markSpriteActive(TextureAtlasSprite sprite) {
        if (!spriteHandleChecked) {
            spriteHandleChecked = true;
            if (sodiumPresent()) {
                try {
                    Class<?> c = Class.forName("me.jellysquid.mods.sodium.client.render.texture.SpriteUtil");
                    markSpriteActive = MethodHandles.publicLookup().findStatic(c, "markSpriteActive",
                            MethodType.methodType(void.class, TextureAtlasSprite.class));
                } catch (ReflectiveOperationException | RuntimeException e) {
                    markSpriteActive = null;
                }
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
}
