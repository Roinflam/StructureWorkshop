package pers.roinflam.structworkshop.core;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.net.s2c.S2CHello;

/**
 * 客户端这一次连接的登录信息：服务端下发的上限、权限位、是不是专用服，以及请求编号的分配。
 * 只在客户端主线程读写，不引用任何 net.minecraft.client.*，专用服加载到这个类也没事。
 *
 * <p>没收到 S2CHello 之前（{@link #connected()} 为假），上限取配置默认值，权限一律为假。
 */
public final class ClientSession {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile boolean connected;
    private static volatile Limits limits = Limits.DEFAULT;
    private static volatile int permBits;
    private static volatile boolean dedicated;
    private static volatile String serverProtocol = "";

    /** 请求编号从 1 起；到头了绕回 1。0 留作「没有请求」。 */
    private static final AtomicInteger REQ_ID = new AtomicInteger();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private ClientSession() {
    }

    /** S2CHello 到了：记下上限、权限位和专用服标记，通知监听者（权限变化时界面据此刷新）。 */
    public static void onHello(S2CHello msg) {
        limits = msg.limits();
        permBits = msg.permBits();
        dedicated = msg.dedicated();
        serverProtocol = msg.protocol();
        connected = true;
        if (!SwIds.PROTOCOL.equals(serverProtocol)) {
            // 通道握手本来就会拦住协议不同的两端，走到这里说明有人绕过了握手；只记一笔，不拦。
            LOGGER.warn("server protocol {} differs from ours {}", serverProtocol, SwIds.PROTOCOL);
        }
        fireChanged();
    }

    /** 断开连接时清空，回到「没连上」的状态。 */
    public static void reset() {
        boolean was = connected;
        connected = false;
        limits = Limits.DEFAULT;
        permBits = 0;
        dedicated = false;
        serverProtocol = "";
        if (was) {
            fireChanged();
        }
    }

    /** 收到过 S2CHello。 */
    public static boolean connected() {
        return connected;
    }

    /** 服务端下发的上限；没连上时是配置默认值。 */
    public static Limits limits() {
        return limits;
    }

    /** 当前玩家有没有这项权限；没连上一律为假。 */
    public static boolean can(Perm p) {
        return (permBits & p.bit()) != 0;
    }

    /** 权限位原值（按 {@link Perm#bit()} 打包）。 */
    public static int permBits() {
        return permBits;
    }

    /** 连的是不是专用服（单人 / 局域网为假）。 */
    public static boolean dedicated() {
        return dedicated;
    }

    /** 服务端报的协议版本。 */
    public static String serverProtocol() {
        return serverProtocol;
    }

    /** 分配下一个请求编号，回包靠它找回发起方。 */
    public static int nextReqId() {
        return REQ_ID.updateAndGet(v -> v >= Integer.MAX_VALUE ? 1 : v + 1);
    }

    /** 登记「登录信息变了」的监听（上限、权限位变化或断开时回调，在客户端主线程）。 */
    public static void addListener(Runnable onChange) {
        LISTENERS.add(onChange);
    }

    public static void removeListener(Runnable onChange) {
        LISTENERS.remove(onChange);
    }

    private static void fireChanged() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (RuntimeException e) {
                LOGGER.warn("session listener failed", e);
            }
        }
    }
}
