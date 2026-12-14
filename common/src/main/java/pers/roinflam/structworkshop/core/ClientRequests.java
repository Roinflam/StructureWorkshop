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

// 带 reqId 的 S2C 包先问这里，没人登记才交给 SwClientServices 的接收接口；试放虚影这类不经过结构库界面的请求靠它收回包。
// S2CTransferBegin 不经这里，交给 TemplateClient，它后面的分片、中止也没有 reqId。只在客户端主线程用，不引用 net.minecraft.client.*。
public final class ClientRequests {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<Integer, Consumer<Object>> PENDING = new ConcurrentHashMap<>();
    // 只留最近这么多个，服务端始终不回的也不会越攒越多
    private static final int MAX_CANCELLED = 256;
    private static final Set<Integer> CANCELLED = new LinkedHashSet<>();

    private ClientRequests() {
    }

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

    public static void listen(int reqId, Consumer<Object> onReply) {
        PENDING.put(reqId, onReply);
    }

    // S2CProgress 和 done = false 的 S2CEstimateResult 之后还会有后续，回调保留；其余回包（含 S2CRequestFailed）交完就移除。
    // 被 cancel 过的请求，回包在这里直接丢掉，也返回 true。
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

    // 之后迟到的回包由 dispatch 直接丢掉，不会落到接收接口那边，免得一个界面关掉前发的请求，结果被另一个界面当成自己的。
    // 只是本地不再等，要让服务端停下长任务（定位、估算、传输）还得另发 C2SCancel。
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

    public static int pendingCount() {
        return PENDING.size();
    }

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
