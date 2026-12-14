package pers.roinflam.structworkshop.platform;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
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

/** 只在客户端取用。 */
public interface ClientPlatform {
    static ClientPlatform get() {
        return Services.ClientHolder.INSTANCE;
    }

    /** 按键只在游戏里（没开界面时）生效。 */
    KeyMapping newKeyMapping(String name, InputConstants.Type type, int keyCode, String category);

    void registerKeyMapping(KeyMapping key);

    /** onLoad 在每次资源重载、着色器建好后回调。 */
    void registerCoreShader(ResourceLocation id, VertexFormat format, Consumer<ShaderInstance> onLoad);

    void registerReloadListener(ResourceLocation id, PreparableReloadListener listener);

    /** 要在物品注册完之后调。 */
    void registerItemProperty(Item item, ResourceLocation id, ClampedItemPropertyFunction function);

    /** compositeState 是 RenderType.CompositeState：原版里它受保护，签名里写不出来，调用方在 RenderType 子类里建好传进来。 */
    RenderType createRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                                boolean affectsCrumbling, boolean sortOnUpload, Object compositeState);

    // 位置由调用方在 pose 里平移好；ambientOcclusion 为假时不做平滑光照。
    void tesselateBlock(BlockState state, BlockPos pos, BlockAndTintGetter level, BakedModel model, PoseStack pose,
                        RandomSource random, boolean ambientOcclusion, Function<RenderType, VertexConsumer> layer);

    /** side 为 null 取不朝向的面。没有世界时取，带不了方块的模型数据。 */
    List<BakedQuad> modelQuads(BakedModel model, BlockState state, @Nullable Direction side, RandomSource random);

    TextureAtlasSprite[] fluidSprites(BlockAndTintGetter level, BlockPos pos, FluidState fluid);

    /** 装了 Sodium 一类「只动画可见贴图」的渲染模组：预览用到的流动贴图要每帧标记成可见。 */
    boolean sodiumPresent();

    void markSpriteActive(TextureAtlasSprite sprite);
}
