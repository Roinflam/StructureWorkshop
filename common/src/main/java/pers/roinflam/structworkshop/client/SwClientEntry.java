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

/**
 * 客户端的事件入口，只在客户端加载。用法和 {@link pers.roinflam.structworkshop.SwEntry} 一样：
 * 平台入口取出原版对象调这里，列表里的先后照 1.20.1 Forge 版各监听的登记先后；能拦的时机，前一项拦下后面的就不调。
 */
public final class SwClientEntry {
    /** 攻击 / 使用键的处理结果：不管、拦下不挥手、拦下并挥手。 */
    public enum Intercept {
        PASS, CANCEL, CANCEL_AND_SWING
    }

    public static final List<Runnable> CONFIG_LOADED = List.of(
            UiKitModule::onClientConfigLoaded);
    /** 在配置监视线程上调，各项自己转回渲染线程。 */
    public static final List<Runnable> CONFIG_RELOADED = List.of(
            UiKitModule::onClientConfigReloaded);

    /** 进服，还不知道服务端有没有装本模组。 */
    public static final List<Runnable> JOIN = List.of(
            RemoteMod::onJoin);
    public static final List<Runnable> LOGOUT = List.of(
            ClientModules::onLogout,
            RemoteMod::onLogout,
            PreviewModule::onLogout,
            SelectionClientModule::onLogout,
            ScreensModule::onLogout);

    /** 每 tick 开头，在原版处理按键之前。 */
    public static final List<Runnable> TICK_START = List.of(
            SelectionClientModule::onClientTickStart);
    public static final List<Runnable> TICK_END = List.of(
            PreviewModule::onClientTickEnd,
            SelectionClientModule::onClientTickEnd);

    /** 开着界面时每帧画界面之前（还没开任何裁剪）。 */
    public static final List<Runnable> BEFORE_SCREEN_RENDER = List.of(
            PreviewModule::onScreenRenderPre);

    /** 画完天空时的相机姿态（视图矩阵和法线矩阵），世界里的东西拿它当视图矩阵；每帧在 {@link #AFTER_LEVEL} 之前给。 */
    public static final List<BiConsumer<Matrix4f, Matrix3f>> AFTER_SKY = List.of(
            (pose, normal) -> GhostPlacement.onAfterSky(pose),
            SelectionClientModule::onAfterSky);
    /** 世界画完（含半透明和天气）之后，参数是相机和这一帧的投影矩阵。 */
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

    /** 模组构造时调一次：各模块登记服务、着色器和资源重载监听。 */
    public static void init() {
        ClientModules.init();
    }

    /**
     * 平台收按键登记的那一刻调。别提前到模组构造：这一步会初始化 SwKeys、新建 KeyMapping，
     * 原版的按键表不是线程安全的，Forge 的模组构造是并行的。
     */
    public static void registerKeyMappings() {
        SelectionClientModule.registerKeyMappings();
    }

    /** 注册都完成之后，在渲染线程上调一次。 */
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

    /** 确认服务端装了本模组；同一次连接重复调只认第一次。 */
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

    /**
     * 世界画完之后，一次给齐相机、视图矩阵、法线矩阵（可空，从视图矩阵取）和投影矩阵。
     * 能直接拿到视图矩阵的平台用这个；Forge 照旧走 {@link #AFTER_SKY} 拷姿态、{@link #AFTER_LEVEL} 画。
     */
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

    /** 世界里的鼠标键（GLFW 的键号和动作）；返回 true 表示拦下。 */
    public static boolean mouseButton(int button, int action) {
        return GhostPlacement.onMouse(button, action);
    }

    /** 键盘按键（GLFW 的键码和动作），原版处理完之后调，不能拦。 */
    public static void key(int key, int action) {
        GhostPlacement.onKey(key, action);
    }

    /** 要打开新界面（next 为 null 是关界面）；返回 true 表示不开。 */
    public static boolean screenOpening(@Nullable Screen current, @Nullable Screen next) {
        return GhostPlacement.onScreenOpening(current, next);
    }

    /** 攻击 / 使用 / 选取方块键触发时；attack、useItem 都为假的是选取方块键。 */
    public static Intercept interactionKey(boolean attack, boolean useItem, InteractionHand hand) {
        return SelectionClientModule.onInteraction(attack, useItem, hand);
    }

    /** 选区 HUD，画在调试文字（F3）下面一层。 */
    public static void renderSelectionHud(GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        SelectionClientModule.renderHud(g, partialTick, screenWidth, screenHeight);
    }

    /** 整个 HUD 画完之后。 */
    public static void renderHudPost(GuiGraphics g, float partialTick) {
        GhostPlacement.onRenderGui(g);
    }

    public static void registerClientCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        for (Consumer<CommandDispatcher<CommandSourceStack>> step : CLIENT_COMMANDS) {
            step.accept(dispatcher);
        }
    }
}
