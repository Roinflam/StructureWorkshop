package pers.roinflam.structworkshop.core;

import com.mojang.logging.LogUtils;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;

/**
 * 客户端请求和回包的对应：发请求时登记回调，带 reqId 的 S2C 包到了先问这里，
 * 有人登记就交给他，没有才交给 {@link SwClientServices} 里的接收接口。
 * 这样试放虚影这类不经过结构库界面的请求，也能收到自己的回包。
 *
 * <p>只在客户端主线程使用（网络包的 handle 本来就在主线程），不引用任何 net.minecraft.client.*。
 *
 * <p>S2CTransferBegin 不经这里，一律交给 TemplateClient（见那个类的说明）；它后面的分片、中止也没有 reqId。
 * 用 send 发 C2STemplateRequest 的一方，在 TemplateClient 收到对应 reqId 的 Begin 后自己 cancel 掉回调。
 */
public final class ClientRequests {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<Integer, Consumer<Object>> PENDING = new ConcurrentHashMap<>();
    /** 取消过的请求：之后迟到的回包直接丢掉。只留最近这么多个，服务端始终不回的也不会越攒越多。 */
    private static final int MAX_CANCELLED = 256;
    private static final Set<Integer> CANCELLED = new LinkedHashSet<>();

    private ClientRequests() {
    }

    /**
     * 发一个请求：分配 reqId、登记回调、发给服务端，返回 reqId。
     *
     * @param message 用 reqId 造出要发的包
     * @param onReply 回包到了的回调，收到的是 S2C 包对象；失败也走这里（S2CRequestFailed）。
     *                进度和估算的中间结果会多次回调，最后一次之后自动移除
     */
    public static int send(IntFunction<Object> message, Consumer<Object> onReply) {
        int reqId = ClientSession.nextReqId();
        listen(reqId, onReply);
        try {
            SwNetwork.toServer(message.apply(reqId));
        } catch (RuntimeException e) {
            PENDING.remove(reqId);
            throw e;
        }
        return reqId;
    }

    /** 只登记回调，不发包（请求由调用方自己发；测试也用它）。 */
    public static void listen(int reqId, Consumer<Object> onReply) {
        PENDING.put(reqId, onReply);
    }

    /**
     * 带 reqId 的 S2C 包 handle 里先调这个。有人登记了回调就交给它并返回 true，否则返回 false 由调用方转交接收接口。
     * S2CProgress 和 done = false 的 S2CEstimateResult 之后还会有后续，回调保留；其余回包（含 S2CRequestFailed）交完就移除。
     * 被 {@link #cancel} 过的请求，回包在这里直接丢掉，也返回 true。
     */
    public static boolean dispatch(int reqId, Object reply) {
        boolean last = isFinal(reply);
        Consumer<Object> callback = last ? PENDING.remove(reqId) : PENDING.get(reqId);
        if (callback == null) {
            synchronized (CANCELLED) {
                if (CANCELLED.contains(reqId)) {
                    // 取消过的请求：发起方已经不关心了，别把它当成别人的回包转给接收接口
                    if (last) {
                        CANCELLED.remove(reqId);
                    }
                    return true;
                }
            }
            return false;
        }
        try {
            callback.accept(reply);
        } catch (RuntimeException e) {
            LOGGER.warn("request callback failed for {}", reply.getClass().getSimpleName(), e);
        }
        return true;
    }

    /**
     * 不再关心这个请求的回包（界面关了）。之后迟到的回包由 dispatch 直接丢掉（返回 true），
     * 不会落到接收接口那边，免得一个界面关掉前发的请求，结果被另一个界面当成自己的。
     * 只是本地不再等，要让服务端停下长任务（定位、估算、传输）还得另发 C2SCancel。
     */
    public static void cancel(int reqId) {
        if (PENDING.remove(reqId) == null) {
            return;
        }
        synchronized (CANCELLED) {
            CANCELLED.add(reqId);
            if (CANCELLED.size() > MAX_CANCELLED) {
                Iterator<Integer> it = CANCELLED.iterator();
                it.next();
                it.remove();
            }
        }
    }

    /** 还在等回包的请求数（调试和测试用）。 */
    public static int pendingCount() {
        return PENDING.size();
    }

    /** 登出时清空所有登记。 */
    public static void reset() {
        PENDING.clear();
        synchronized (CANCELLED) {
            CANCELLED.clear();
        }
    }

    private static boolean isFinal(Object reply) {
        if (reply instanceof S2CProgress) {
            return false;
        }
        if (reply instanceof S2CEstimateResult e) {
            return e.result().done();
        }
        return true;
    }
}
