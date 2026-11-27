package pers.roinflam.structworkshop.item;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.data.PickMode;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.library.SelectionManager;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 发放和识别选区杖。启动开关 registerWandItem 为 false 时没有杖物品，换成带 {structworkshop_wand:1b} 的烈焰棒，
 * 所以别处判断「手里是不是杖」一律走 isWand。
 */
public final class Wands {
    public static final String TAG = "structworkshop_wand";
    private static final String NAME_KEY = "item.structworkshop.selection_wand";
    private static final CompoundTag MARK = Util.make(new CompoundTag(), t -> t.putBoolean(TAG, true));
    /**
     * 原版客户端按住右键每 4 tick 重发一次，按住左键挖瞬破的方块、创造模式每 5 tick 重新起一次挖掘。
     * 同一格、同一键、间隔不到 1 秒的算按住不放，每次都顺延，松手再点才算新的一下。
     */
    private static final int REPEAT_TICKS = 20;

    private static final Map<UUID, LastClick> LAST = new ConcurrentHashMap<>();

    private record LastClick(int which, long pos, long tick) {
    }

    private Wands() {
    }

    public static ItemStack give(ServerPlayer p) {
        ItemStack stack = newStack();
        if (!p.getInventory().add(stack)) {
            p.drop(stack, false);
        }
        return stack;
    }

    public static ItemStack newStack() {
        if (SwRegistries.WAND.isPresent()) {
            return new ItemStack(SwRegistries.WAND.get());
        }
        ItemStack stack = new ItemStack(Items.BLAZE_ROD);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, t -> t.putBoolean(TAG, true));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stack.set(DataComponents.ITEM_NAME, Component.literal(Replies.plain(NAME_KEY, "选区杖")));
        return stack;
    }

    public static boolean isWand(ItemStack s) {
        if (s.isEmpty()) {
            return false;
        }
        if (SwRegistries.WAND.isPresent() && s.is(SwRegistries.WAND.get())) {
            return true;
        }
        return isMarkedRod(s);
    }

    public static boolean isMarkedRod(ItemStack s) {
        // 1.20.1 存档里的旧杖升级时 tag 整个搬进 custom_data，照样认得
        return s.is(Items.BLAZE_ROD) && s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).matchedBy(MARK);
    }

    /** 给 HUD 当图标用的那一根，不放进背包。 */
    public static ItemStack displayStack() {
        return newStack();
    }

    // ---- 服务端的方块点击 ----

    /**
     * 杖在两端都什么方块都不挖、不开（创造模式秒破、开箱子都拦下）。装了本模组的客户端在自己那边就把点击拦了、改发包，
     * 走到服务端这里的只有没装的客户端：在这里替它选点。
     */
    /**
     * 两端都会调到（客户端那次只拦不选点）。返回 true 表示拦下这次点击；start 为假的是按住、松开、中断这几种，
     * 一样拦，只是不选点。
     */
    public static boolean onLeftClick(Player player, InteractionHand hand, BlockPos pos, boolean start) {
        if (!isWand(player.getItemInHand(hand))) {
            return false;
        }
        ServerPlayer p = withoutMod(player);
        if (p == null) {
            return true;
        }
        // 原版客户端在自己那边已经把方块预测成挖掉了，补发一次真实状态
        resync(p, pos);
        if (!start || hand != InteractionHand.MAIN_HAND) {
            return true;
        }
        if (p.isShiftKeyDown()) {
            if (!repeated(p, 2, pos) && canEdit(p)) {
                SelectionManager sel = selections();
                if (sel != null && sel.get(p.getUUID()) != null) {
                    sel.op(p, SelOp.CLEAR, Direction.UP, 0);
                }
            }
            return true;
        }
        setPoint(p, 0, pos);
        return true;
    }

    /**
     * 返回 null 表示不管；不为 null 表示拦下，返回值是拦下后交给原版的结果
     * （客户端那次和装了本模组的玩家是 PASS，替没装的玩家选了点是 SUCCESS）。
     */
    @Nullable
    public static InteractionResult onRightClick(Player player, InteractionHand hand, BlockPos pos) {
        if (!isWand(player.getItemInHand(hand))) {
            return null;
        }
        ServerPlayer p = withoutMod(player);
        if (p == null) {
            return InteractionResult.PASS;
        }
        resync(p, pos);
        if (hand != InteractionHand.MAIN_HAND || p.isShiftKeyDown()) {
            return InteractionResult.SUCCESS;
        }
        setPoint(p, 1, pos);
        return InteractionResult.SUCCESS;
    }

    public static void onLogout(ServerPlayer player) {
        LAST.remove(player.getUUID());
    }

    private static void setPoint(ServerPlayer p, int which, BlockPos pos) {
        if (repeated(p, which, pos) || !canEdit(p)) {
            return;
        }
        SelectionManager sel = selections();
        if (sel == null) {
            return;
        }
        SelectionManager.Result r = sel.setPoint(p, which, pos, PickMode.CLICK);
        if (!r.ok() && r.error() != null) {
            Replies.toPlayer(p, Component.translatable("structworkshop." + r.error(), r.args()), true);
        }
    }

    private static boolean canEdit(ServerPlayer p) {
        if (SwPermissions.has(p, Perm.EDIT)) {
            return true;
        }
        Replies.toPlayer(p, Component.translatable("structworkshop.msg.no_permission"), true);
        return false;
    }

    private static boolean repeated(ServerPlayer p, int which, BlockPos pos) {
        long now = p.serverLevel().getGameTime();
        LastClick prev = LAST.get(p.getUUID());
        LAST.put(p.getUUID(), new LastClick(which, pos.asLong(), now));
        return prev != null && prev.which() == which && prev.pos() == pos.asLong() && now - prev.tick() <= REPEAT_TICKS;
    }

    @Nullable
    private static ServerPlayer withoutMod(Player player) {
        if (player.level().isClientSide() || !(player instanceof ServerPlayer p) || Platform.get().isFakePlayer(p)) {
            return null;
        }
        return SwNetwork.remotePresent(p) ? null : p;
    }

    private static void resync(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        if (!level.isLoaded(pos)) {
            return;
        }
        p.connection.send(new ClientboundBlockUpdatePacket(level, pos));
        BlockEntity be = level.getBlockEntity(pos);
        Packet<?> bePacket = be == null ? null : be.getUpdatePacket();
        if (bePacket != null) {
            p.connection.send(bePacket);
        }
    }

    @Nullable
    private static SelectionManager selections() {
        Library lib = LibraryModule.current();
        return lib == null ? null : lib.selections();
    }
}
