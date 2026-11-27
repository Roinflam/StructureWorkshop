package pers.roinflam.structworkshop.library;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.data.PickMode;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.net.s2c.S2CSelection;

/**
 * 每个玩家的选区，以服务端为准（设计 6.1）：只同步给本人；换维度不清空；退出时清掉，重启不保留。
 * 权限在调用方查过，这里只管距离、加载、尺寸这些。
 */
public final class SelectionManager {
    /** 设点 / 改选区的结果：ok 时 box 是新选区；失败时 error 是不带前缀的语言键。 */
    public record Result(boolean ok, @Nullable SelectionBox box, @Nullable String error, Object... args) {
        static Result ok(SelectionBox box) {
            return new Result(true, box, null);
        }

        static Result fail(String error, Object... args) {
            return new Result(false, null, error, args);
        }
    }

    private final Map<UUID, SelectionBox> boxes = new HashMap<>();
    private final Outbox out;

    public SelectionManager(Outbox out) {
        this.out = out;
    }

    public @Nullable SelectionBox get(UUID player) {
        return boxes.get(player);
    }

    public void forget(UUID player) {
        boxes.remove(player);
    }

    public void clearAll() {
        boxes.clear();
    }

    /**
     * 客户端选区杖设点。CLICK 距离 ≤ 交互距离 + 1；FAR ≤ selection.maxPickDistance；FEET 必须是脚下方块；
     * 区块要已加载。两点不在同一维度时，后设的点把另一个点清掉。
     */
    public Result setPoint(ServerPlayer player, int which, BlockPos pos, PickMode mode) {
        if (which != 0 && which != 1) {
            return Result.fail("msg.bad_request");
        }
        Level level = player.level();
        if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) {
            return Result.fail("msg.unloaded");
        }
        Vec3 eye = player.getEyePosition();
        double dist = Math.sqrt(eye.distanceToSqr(Vec3.atCenterOf(pos)));
        switch (mode) {
            case CLICK -> {
                if (dist > Platform.get().blockReach(player) + 1.0 + 0.866) {
                    return Result.fail("msg.too_far", (int) Math.ceil(dist));
                }
            }
            case FAR -> {
                if (dist > SwConfig.SELECTION_MAX_PICK_DISTANCE.get() + 1.0) {
                    return Result.fail("msg.too_far", (int) Math.ceil(dist));
                }
            }
            case FEET -> {
                if (!pos.equals(player.blockPosition()) && !pos.equals(player.getOnPos())) {
                    return Result.fail("msg.bad_request");
                }
            }
        }
        return apply(player, which, pos);
    }

    /** 命令设点（/sw pos1 [pos]）：坐标由命令参数保证已加载，不查距离。 */
    public Result setPointCommand(ServerPlayer player, int which, BlockPos pos) {
        if (!player.level().isInWorldBounds(pos)) {
            return Result.fail("msg.unloaded");
        }
        return apply(player, which, pos);
    }

    private Result apply(ServerPlayer player, int which, BlockPos pos) {
        ResourceKey<Level> dim = player.level().dimension();
        SelectionBox cur = boxes.get(player.getUUID());
        if (cur == null || !cur.dim().equals(dim)) {
            cur = new SelectionBox(dim, null, null);
        }
        SelectionBox next = cur.withPoint(which, pos.immutable());
        boxes.put(player.getUUID(), next);
        sync(player);
        player.sendSystemMessage(Component.translatable(which == 0 ? "structworkshop.msg.point1"
                : "structworkshop.msg.point2", pos.toShortString()));
        return Result.ok(next);
    }

    /** 伸缩 / 平移 / 清除。结果任何一轴超出 selection.maxAxis 就拒绝。 */
    public Result op(ServerPlayer player, SelOp op, Direction dir, int amount) {
        SelectionBox cur = boxes.get(player.getUUID());
        if (op == SelOp.CLEAR) {
            boxes.remove(player.getUUID());
            sync(player);
            player.sendSystemMessage(Component.translatable("structworkshop.msg.sel_cleared"));
            return Result.ok(new SelectionBox(player.level().dimension(), null, null));
        }
        if (amount < 1 || amount > 64) {
            return Result.fail("msg.bad_request");
        }
        if (cur == null || !cur.complete()) {
            return Result.fail("msg.sel_incomplete");
        }
        SelectionBox next = switch (op) {
            case EXPAND -> cur.expand(dir, amount);
            case CONTRACT -> cur.contract(dir, amount);
            case SHIFT -> cur.shift(dir, amount);
            default -> cur;
        };
        return commit(player, next);
    }

    /** 竖直方向直接扩到世界上下界（/sw sel expand vert）。 */
    public Result expandVertical(ServerPlayer player) {
        SelectionBox cur = boxes.get(player.getUUID());
        if (cur == null || !cur.complete()) {
            return Result.fail("msg.sel_incomplete");
        }
        Level level = player.server.getLevel(cur.dim());
        if (level == null) {
            level = player.level();
        }
        return commit(player, cur.expandVertical(level.getMinBuildHeight(), level.getMaxBuildHeight() - 1));
    }

    private Result commit(ServerPlayer player, SelectionBox next) {
        int max = SwConfig.SELECTION_MAX_AXIS.get();
        Vec3i s = next.size();
        if (s.getX() > max || s.getY() > max || s.getZ() > max) {
            return Result.fail("msg.sel_too_big", s.getX() + "×" + s.getY() + "×" + s.getZ(), max);
        }
        boxes.put(player.getUUID(), next);
        sync(player);
        return Result.ok(next);
    }

    /** 把当前选区发给本人（登录、换维度、每次变化）。没有选区时发一个空的，维度取玩家所在维度。 */
    public void sync(ServerPlayer player) {
        SelectionBox b = boxes.get(player.getUUID());
        if (b == null) {
            out.send(player, new S2CSelection(player.level().dimension(), null, null));
        } else {
            out.send(player, new S2CSelection(b.dim(), b.p1(), b.p2()));
        }
    }

    /** 测试用：直接放一个选区进去。 */
    public void put(UUID player, SelectionBox box) {
        boxes.put(player, box);
    }
}
