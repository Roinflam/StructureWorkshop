package pers.roinflam.structworkshop.client;

import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.client.preview.GhostPlacement;
import pers.roinflam.structworkshop.client.preview.PreviewModule;
import pers.roinflam.structworkshop.client.selection.SelectionClientModule;
import pers.roinflam.structworkshop.client.ui.kit.UiKitModule;
import pers.roinflam.structworkshop.client.ui.screen.ScreensModule;
import pers.roinflam.structworkshop.core.ClientMigrations;

// 平台入口取出原版对象调这里；能拦的时机，前一项拦下后面的就不调
public final class SwClientEntry {
    public enum Intercept {
        PASS, CANCEL, CANCEL_AND_SWING
    }

    public static final List<Runnable> CONFIG_LOADED = List.of(
            ClientMigrations::run,
            UiKitModule::onClientConfigLoaded);
    /** 在配置监视线程上调，各项自己转回渲染线程。 */
    public static final List<Runnable> CONFIG_RELOADED = List.of(
            UiKitModule::onClientConfigReloaded);

    public static final List<Runnable> JOIN = List.of(
            RemoteMod::onJoin);
    public static final List<Runnable> LOGOUT = List.of(
            ClientModules::onLogout,
            RemoteMod::onLogout,
            PreviewModule::onLogout,
            SelectionClientModule::onLogout,
            ScreensModule::onLogout);

    // 在原版处理按键之前
    public static final List<Runnable> TICK_START = List.of(
            SelectionClientModule::onClientTickStart);
    public static final List<Runnable> TICK_END = List.of(
            PreviewModule::onClientTickEnd,
            SelectionClientModule::onClientTickEnd);

    // 每帧画界面之前，这时还没开任何裁剪
    public static final List<Runnable> BEFORE_SCREEN_RENDER = List.of(
            PreviewModule::onScreenRenderPre);

    // 世界里的东西拿它当视图矩阵；每帧在 AFTER_LEVEL 之前给
    public static final List<BiConsumer<Matrix4f, Matrix3f>> AFTER_SKY = List.of(
            (pose, normal) -> GhostPlacement.onAfterSky(pose),
            SelectionClientModule::onAfterSky);
    public static final List<BiConsumer<Camera, Matrix4f>> AFTER_LEVEL = List.of(
            GhostPlacement::onAfterLevel,
            SelectionClientModule::onAfterLevel);

    /** 世界里（没开界面）的滚轮；返回 true 的那一项拦下，原版不再切快捷栏。 */
    public static final List<DoublePredicate> SCROLL = List.of(
            GhostPlacement::onScroll,
            SelectionClientModule::onScroll);

    public static final List<Consumer<CommandDispatcher<CommandSourceStack>>> CLIENT_COMMANDS = List.of(
            UiKitModule::registerClientCommands,
            PreviewModule::registerClientCommands);

    private SwClientEntry() {
    }

    public static void init() {
        ClientModules.init();
    }

    // 别提前到模组构造：这一步会初始化 SwKeys、新建 KeyMapping，
    // 原版的按键表不是线程安全的，Forge 的模组构造是并行的
    public static void registerKeyMappings() {
        SelectionClientModule.registerKeyMappings();
    }

    public static void clientSetup() {
        SelectionClientModule.registerItemProperties();
    }

    public static void configLoaded() {
        CONFIG_LOADED.forEach(Runnable::run);
    }

    public static void configReloaded() {
        CONFIG_RELOADED.forEach(Runnable::run);
    }

    public static void join() {
        JOIN.forEach(Runnable::run);
    }

    public static void peerReady() {
        RemoteMod.onPeerReady();
    }

    public static void logout() {
        LOGOUT.forEach(Runnable::run);
    }

    public static void tickStart() {
        TICK_START.forEach(Runnable::run);
    }

    public static void tickEnd() {
        TICK_END.forEach(Runnable::run);
    }

    public static void beforeScreenRender() {
        BEFORE_SCREEN_RENDER.forEach(Runnable::run);
    }

    public static void afterSky(Matrix4f pose, Matrix3f normal) {
        for (BiConsumer<Matrix4f, Matrix3f> step : AFTER_SKY) {
            step.accept(pose, normal);
        }
    }

    public static void afterLevel(Camera camera, Matrix4f projection) {
        for (BiConsumer<Camera, Matrix4f> step : AFTER_LEVEL) {
            step.accept(camera, projection);
        }
    }

    // 能直接拿到视图矩阵的平台用这个；Forge 照旧走 AFTER_SKY 拷姿态、AFTER_LEVEL 画
    public static void renderLevel(Camera camera, Matrix4f view, @Nullable Matrix3f normal, Matrix4f projection) {
        GhostPlacement.onRenderLevel(camera, view, projection);
        SelectionClientModule.onRenderLevel(camera, view, normal, projection);
    }

    public static boolean scroll(double delta) {
        for (DoublePredicate step : SCROLL) {
            if (step.test(delta)) {
                return true;
            }
        }
        return false;
    }

    public static boolean mouseButton(int button, int action) {
        return GhostPlacement.onMouse(button, action);
    }

    // 原版处理完之后调，不能拦
    public static void key(int key, int action) {
        GhostPlacement.onKey(key, action);
    }

    // next 为 null 是关界面；返回 true 表示不开
    public static boolean screenOpening(@Nullable Screen current, @Nullable Screen next) {
        return GhostPlacement.onScreenOpening(current, next);
    }

    // attack、useItem 都为假的是选取方块键
    public static Intercept interactionKey(boolean attack, boolean useItem, InteractionHand hand) {
        return SelectionClientModule.onInteraction(attack, useItem, hand);
    }

    /** 选区 HUD，画在调试文字（F3）下面一层。 */
    public static void renderSelectionHud(GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        SelectionClientModule.renderHud(g, partialTick, screenWidth, screenHeight);
    }

    public static void renderHudPost(GuiGraphics g, float partialTick) {
        GhostPlacement.onRenderGui(g);
    }

    public static void registerClientCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        for (Consumer<CommandDispatcher<CommandSourceStack>> step : CLIENT_COMMANDS) {
            step.accept(dispatcher);
        }
    }
}
