package pers.roinflam.structworkshop.client.selection;

import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.PickMode;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.item.Wands;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;
import pers.roinflam.structworkshop.net.c2s.C2SSetPoint;

/**
 * 选区杖的操作（设计 10.8 的操作表），全部在客户端拦下原版的攻击 / 使用 / 滚轮，自己发包，服务端校验后回 S2CSelection。
 *
 * <p>攻击 / 使用键的交互事件不只在按下时发：对着方块按住左键时 continueAttack 每 tick 都发一次（取消时若要挥手还会加敲方块的粒子），
 * 按住右键时 startUseItem 每 4 tick 重发一次。所以自己做按下沿：每 tick 开头采样按键，只有松开后第一次事件才真正处理并挥手，
 * 其余的只取消、不挥手、不发包。滚轮在一个 tick 里攒起来，tick 末尾合成一个包发。
 */
final class WandInput {
    private static final SelectionMath.PressGate ATTACK = new SelectionMath.PressGate();
    private static final SelectionMath.PressGate USE = new SelectionMath.PressGate();
    private static final SelectionMath.RepeatFilter REPEAT = new SelectionMath.RepeatFilter();
    private static final SelectionMath.OpCoalescer OPS = new SelectionMath.OpCoalescer();
    /** 没权限 / 选区不完整这类提示，滚轮连续滚时别刷屏。 */
    private static final long HINT_COOLDOWN_MS = 1500L;
    private static long lastHintMs = Long.MIN_VALUE;

    private WandInput() {
    }

    static boolean holdsWand(Player p, InteractionHand hand) {
        return Wands.isWand(p.getItemInHand(hand));
    }

    static boolean holdsWandAnyHand(Player p) {
        return holdsWand(p, InteractionHand.MAIN_HAND) || holdsWand(p, InteractionHand.OFF_HAND);
    }

    // ---- tick ----

    // 在 handleKeybinds 之前采样：按键松开才让下一次按下生效
    static void onClientTickStart() {
        Minecraft mc = Minecraft.getInstance();
        ATTACK.sample(mc.options.keyAttack.isDown());
        USE.sample(mc.options.keyUse.isDown());
    }

    static void onClientTickEnd() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            OPS.clear();
            ClientSelection.INSTANCE.setGhostTarget(null);
            return;
        }
        SwKeys.handleClicks();
        if (!RemoteMod.present()) {
            OPS.clear();
            ClientSelection.INSTANCE.setGhostTarget(null);
            return;
        }
        for (C2SSelectionOp op : OPS.drain()) {
            SwNetwork.toServer(op);
        }
        updateGhost(mc, player);
    }

    /** 只设了一个点、手里拿着杖时，每 tick 找一次准星指着的方块，给渲染画「右键之后会是什么样」的虚影盒。 */
    private static void updateGhost(Minecraft mc, LocalPlayer player) {
        SelectionBox sel = ClientSelection.INSTANCE.current();
        BlockPos target = null;
        if (sel != null && !sel.complete() && holdsWand(player, InteractionHand.MAIN_HAND)
                && sel.dim().equals(mc.level.dimension())) {
            Pick pick = pick(mc, player);
            target = pick == null ? null : pick.pos();
        }
        ClientSelection.INSTANCE.setGhostTarget(target);
    }

    // ---- 攻击 / 使用 ----

    static SwClientEntry.Intercept onInteraction(boolean attack, boolean useItem, InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !RemoteMod.present()) {
            return SwClientEntry.Intercept.PASS;
        }
        if (!attack && !useItem) {
            return SwClientEntry.Intercept.PASS;
        }
        // 只认主手拿杖；副手拿杖时右键先轮到主手的东西，照原版走
        if (hand != InteractionHand.MAIN_HAND || !holdsWand(player, InteractionHand.MAIN_HAND)) {
            return SwClientEntry.Intercept.PASS;
        }
        SelectionMath.PressGate gate = attack ? ATTACK : USE;
        if (!gate.onEvent()) {
            // 按住期间的重复事件：不挥手（挥手会带出敲方块的粒子，看着像在挖）、不发包
            return SwClientEntry.Intercept.CANCEL;
        }
        return act(mc, player, attack) ? SwClientEntry.Intercept.CANCEL_AND_SWING : SwClientEntry.Intercept.CANCEL;
    }

    /** 处理一次按下；返回要不要挥手（被当成重复点击吞掉的不挥）。 */
    private static boolean act(Minecraft mc, LocalPlayer player, boolean attack) {
        boolean sneak = player.isShiftKeyDown();
        if (!attack && sneak) {
            SelectionBox sel = ClientSelection.INSTANCE.current();
            if (sel != null && sel.complete() && ClientSession.can(Perm.EDIT)) {
                SwClientServices.screens().openSave();
            } else {
                SwClientServices.screens().openLibrary(null);
            }
            return true;
        }
        if (!ClientSession.can(Perm.EDIT)) {
            hint(ToastKind.WARN, Component.translatable("structworkshop.msg.no_permission"), true);
            return true;
        }
        if (attack && sneak) {
            if (ClientSelection.INSTANCE.current() != null) {
                SwNetwork.toServer(new C2SSelectionOp(SelOp.CLEAR, Direction.UP, 0));
            }
            return true;
        }
        Pick pick = pick(mc, player);
        if (pick == null) {
            hint(ToastKind.WARN, Component.translatable("structworkshop.hud.no_block_ahead", farRange()), true);
            return true;
        }
        int which = attack ? 0 : 1;
        if (!REPEAT.accept(which, pick.pos().asLong(), Util.getMillis())) {
            return false;
        }
        SwNetwork.toServer(new C2SSetPoint(which, pick.pos(), pick.mode()));
        return true;
    }

    record Pick(BlockPos pos, PickMode mode) {
    }

    /**
     * 选点：准星在交互距离内对着方块就是 CLICK；否则沿视线找 farPickRange（不超过服务端的 maxPickDistance）内第一个非空气方块，
     * 是 FAR。实体挡着也不算，直接看后面的方块。
     */
    @Nullable
    static Pick pick(Minecraft mc, LocalPlayer player) {
        ClientLevel level = mc.level;
        if (level == null) {
            return null;
        }
        HitResult hr = mc.hitResult;
        if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK
                && !level.isEmptyBlock(bhr.getBlockPos())) {
            return new Pick(bhr.getBlockPos(), PickMode.CLICK);
        }
        HitResult far = player.pick(farRange(), 1.0f, false);
        if (far instanceof BlockHitResult fb && far.getType() == HitResult.Type.BLOCK
                && !level.isEmptyBlock(fb.getBlockPos())) {
            return new Pick(fb.getBlockPos(), PickMode.FAR);
        }
        return null;
    }

    static int farRange() {
        int range = 128;
        try {
            range = SwClientConfig.SELECTION_FAR_PICK_RANGE.get();
        } catch (IllegalStateException notLoaded) {
            // 配置还没加载（极早期）就用默认值
        }
        return Math.max(1, Math.min(range, ClientSession.limits().maxPickDistance()));
    }

    // ---- 滚轮 ----

    /** 返回 true 表示这次滚轮归选区。 */
    static boolean onScroll(double delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null || !RemoteMod.present()) {
            return false;
        }
        if (!player.isShiftKeyDown() || !holdsWand(player, InteractionHand.MAIN_HAND)) {
            return false;
        }
        // 潜行拿杖时滚轮一律归选区，不切快捷栏
        if (delta == 0) {
            return true;
        }
        boolean alt = net.minecraft.client.gui.screens.Screen.hasAltDown();
        if (alt) {
            queueLookOp(SelOp.SHIFT, delta < 0);
        } else {
            queueLookOp(delta > 0 ? SelOp.EXPAND : SelOp.CONTRACT, false);
        }
        return true;
    }

    /**
     * 朝视线方向（reverse 为真时朝反方向）排一格选区操作，tick 末尾合并发出。
     * 没权限、选区不完整时只提示；收缩到这个方向只剩一格厚时不再发。
     */
    static void queueLookOp(SelOp op, boolean reverse) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (!ClientSession.can(Perm.EDIT)) {
            hint(ToastKind.WARN, Component.translatable("structworkshop.msg.no_permission"), false);
            return;
        }
        SelectionBox sel = ClientSelection.INSTANCE.current();
        if (op == SelOp.CLEAR) {
            if (sel != null) {
                OPS.add(SelOp.CLEAR, Direction.UP, 0);
            }
            return;
        }
        if (sel == null || !sel.complete()) {
            hint(ToastKind.INFO, Component.translatable("structworkshop.msg.sel_incomplete"), false);
            return;
        }
        Vec3 look = player.getLookAngle();
        Direction dir = Direction.getNearest(look.x, look.y, look.z);
        if (reverse) {
            dir = dir.getOpposite();
        }
        if (op == SelOp.CONTRACT && dir.getAxis().choose(sel.size().getX(), sel.size().getY(), sel.size().getZ()) <= 1) {
            return;
        }
        OPS.add(op, dir, 1);
    }

    /** 弹一条提示；force 为假时同类提示 1.5 秒内只弹一次（滚轮、按键连按别刷屏）。 */
    private static void hint(ToastKind kind, Component msg, boolean force) {
        long now = Util.getMillis();
        if (!force && lastHintMs != Long.MIN_VALUE && now - lastHintMs < HINT_COOLDOWN_MS) {
            return;
        }
        lastHintMs = now;
        SwClientServices.toasts().show(kind, msg, true);
    }

    /** 断开连接时清掉攒着的状态。 */
    static void reset() {
        ATTACK.reset();
        USE.reset();
        REPEAT.reset();
        OPS.clear();
        lastHintMs = Long.MIN_VALUE;
    }
}
