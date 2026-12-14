package pers.roinflam.structworkshop.core;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.net.s2c.S2CHello;

// 只在客户端主线程读写，不引用 net.minecraft.client.*，专用服加载到这个类也没事。
// 没收到 S2CHello 之前上限取配置默认值，权限一律为假。
public final class ClientSession {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile boolean connected;
    private static volatile Limits limits = Limits.DEFAULT;
    private static volatile int permBits;
    private static volatile boolean dedicated;
    private static volatile String serverProtocol = "";

    // 0 留作「没有请求」，到头了绕回 1
    private static final AtomicInteger REQ_ID = new AtomicInteger();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private ClientSession() {
    }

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

    public static boolean connected() {
        return connected;
    }

    public static Limits limits() {
        return limits;
    }

    public static boolean can(Perm p) {
        return (permBits & p.bit()) != 0;
    }

    public static int permBits() {
        return permBits;
    }

    public static boolean dedicated() {
        return dedicated;
    }

    public static String serverProtocol() {
        return serverProtocol;
    }

    public static int nextReqId() {
        return REQ_ID.updateAndGet(v -> v >= Integer.MAX_VALUE ? 1 : v + 1);
    }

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
