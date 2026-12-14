package pers.roinflam.structworkshop.library;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CTransferAbort;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;

// 每人同时一个传输，其余排队；每 tick 先看连接可不可写，不可写这一 tick 就不发：网络慢时数据堆在服务端的 Netty 缓冲里，排在后面的 keepalive 15 秒内到不了客户端就会被踢「连接超时」。可写时按 network.previewBytesPerTick 发。
// 收：大补丁超出单包上限时客户端分片上传，序号必须连续、总量不超过声明，传完核 SHA-1，之后 C2SEntryEdit 用 uploadId 取。
public final class Transfers {
    public static final int MAX_UPLOADS = 4;
    // 还没发出去的字节另外不许超过 network.maxPreviewBytes 的两倍
    public static final int MAX_QUEUED = 4;

    private static final class Outgoing {
        final int transferId;
        final int reqId;
        final String hash;
        final TransferKind kind;
        final String fileName;
        final byte[] bytes;
        final int partSize;
        final int parts;
        final Vec3i size;
        int next;
        boolean begun;

        Outgoing(int transferId, int reqId, String hash, TransferKind kind, String fileName, byte[] bytes,
                 int partSize, Vec3i size) {
            this.transferId = transferId;
            this.reqId = reqId;
            this.hash = hash;
            this.kind = kind;
            this.fileName = fileName;
            this.bytes = bytes;
            this.partSize = partSize;
            this.parts = bytes.length == 0 ? 0 : (bytes.length + partSize - 1) / partSize;
            this.size = size;
        }
    }

    private static final class Upload {
        final int reqId;
        final UploadKind kind;
        final int total;
        final String sha1;
        final byte[] data;
        int received;
        int nextIndex;

        Upload(int reqId, UploadKind kind, int total, String sha1) {
            this.reqId = reqId;
            this.kind = kind;
            this.total = total;
            this.sha1 = sha1;
            this.data = new byte[total];
        }
    }

    private final Library lib;
    private final Map<UUID, Deque<Outgoing>> queues = new HashMap<>();
    private final Map<UUID, Map<Integer, Upload>> uploads = new HashMap<>();
    private final Map<UUID, Map<Integer, byte[]>> finished = new HashMap<>();
    private int nextId = 1;
    private Predicate<ServerPlayer> writable = Transfers::channelWritable;

    Transfers(Library lib) {
        this.lib = lib;
    }

    public void setWritable(Predicate<ServerPlayer> p) {
        this.writable = p;
    }

    static boolean channelWritable(ServerPlayer p) {
        Connection conn = Platform.get().connection(p);
        if (conn == null) {
            return false;
        }
        Channel c = Platform.get().channel(conn);
        return c != null && c.isWritable();
    }

    // 空队列总能排一个（大的导出文件也要发得出去）；否则条数和还没发出去的字节都有上限，免得连发请求把整份模板一份份堆在服务端内存里
    private boolean accepts(UUID player, long extra) {
        Deque<Outgoing> q = queues.get(player);
        if (q == null || q.isEmpty()) {
            return true;
        }
        if (q.size() >= MAX_QUEUED) {
            return false;
        }
        long pending = extra;
        for (Outgoing o : q) {
            pending += o.bytes.length - Math.min(o.bytes.length, (long) o.next * o.partSize);
        }
        return pending <= 2L * SwConfig.NETWORK_MAX_PREVIEW_BYTES.get();
    }

    public boolean full(UUID player) {
        return !accepts(player, 0);
    }

    // 模板压缩后超过 network.maxPreviewBytes 的只发轮廓（OUTLINE_ONLY，parts = 0），客户端画个框
    public boolean enqueue(ServerPlayer player, int reqId, String hash, TransferKind kind, String fileName, byte[] bytes,
                        Vec3i size) {
        int budget = SwConfig.NETWORK_PREVIEW_BYTES_PER_TICK.get();
        int partSize = Math.max(16384, Math.min(S2CTransferPart.MAX_DATA, budget));
        TransferKind k = kind;
        byte[] data = bytes;
        if (kind == TransferKind.TEMPLATE && bytes.length > SwConfig.NETWORK_MAX_PREVIEW_BYTES.get()) {
            k = TransferKind.OUTLINE_ONLY;
            data = new byte[0];
        }
        if (!accepts(player.getUUID(), data.length)) {
            return false;
        }
        String name = fileName.length() > S2CTransferBegin.MAX_FILE_NAME
                ? fileName.substring(0, S2CTransferBegin.MAX_FILE_NAME) : fileName;
        queues.computeIfAbsent(player.getUUID(), u -> new ArrayDeque<>())
                .add(new Outgoing(nextId++, reqId, hash, k, name, data, partSize, size));
        return true;
    }

    void tick() {
        if (queues.isEmpty()) {
            return;
        }
        int budget = SwConfig.NETWORK_PREVIEW_BYTES_PER_TICK.get();
        Iterator<Map.Entry<UUID, Deque<Outgoing>>> it = queues.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Deque<Outgoing>> e = it.next();
            Deque<Outgoing> q = e.getValue();
            ServerPlayer p = lib.player(e.getKey());
            if (p == null) {
                it.remove();
                continue;
            }
            pump(p, q, budget);
            if (q.isEmpty()) {
                it.remove();
            }
        }
    }

    private void pump(ServerPlayer p, Deque<Outgoing> q, int budget) {
        if (!writable.test(p)) {
            return;
        }
        int used = 0;
        while (!q.isEmpty() && used < budget) {
            Outgoing o = q.peekFirst();
            if (!o.begun) {
                o.begun = true;
                lib.out.send(p, new S2CTransferBegin(o.transferId, o.reqId, o.hash, o.kind, o.fileName,
                        o.bytes.length, o.parts, o.size.getX(), o.size.getY(), o.size.getZ()));
            }
            while (o.next < o.parts && used < budget) {
                int from = o.next * o.partSize;
                int to = Math.min(o.bytes.length, from + o.partSize);
                lib.out.send(p, new S2CTransferPart(o.transferId, o.next, Arrays.copyOfRange(o.bytes, from, to)));
                used += to - from;
                o.next++;
            }
            if (o.next >= o.parts) {
                q.pollFirst();
            } else {
                return;
            }
        }
    }

    public void pump(ServerPlayer p) {
        Deque<Outgoing> q = queues.get(p.getUUID());
        if (q != null) {
            pump(p, q, SwConfig.NETWORK_PREVIEW_BYTES_PER_TICK.get());
            if (q.isEmpty()) {
                queues.remove(p.getUUID());
            }
        }
    }

    public int queued(UUID player) {
        Deque<Outgoing> q = queues.get(player);
        return q == null ? 0 : q.size();
    }

    public boolean cancel(ServerPlayer player, int reqId) {
        Deque<Outgoing> q = queues.get(player.getUUID());
        if (q == null) {
            return false;
        }
        boolean hit = false;
        for (Iterator<Outgoing> it = q.iterator(); it.hasNext(); ) {
            Outgoing o = it.next();
            if (o.reqId == reqId) {
                it.remove();
                hit = true;
                if (o.begun) {
                    lib.out.send(player, new S2CTransferAbort(o.transferId,
                            Component.translatable("structworkshop.msg.cancelled")));
                }
            }
        }
        return hit;
    }

    public void forget(UUID player) {
        queues.remove(player);
        uploads.remove(player);
        finished.remove(player);
    }

    public void clear() {
        queues.clear();
        uploads.clear();
        finished.clear();
    }

    public boolean begin(ServerPlayer player, C2SUploadBegin msg) {
        int max = SwConfig.NETWORK_UPLOAD_MAX_BYTES.get();
        if (msg.kind() == UploadKind.TEMPLATE_FILE) {
            // 从本机上传模板暂不支持，一律回绝
            fail(player, msg.reqId(), ReqError.DENIED, "msg.not_available");
            return false;
        }
        if (msg.totalBytes() <= 0 || msg.totalBytes() > max) {
            fail(player, msg.reqId(), ReqError.ERROR, "msg.upload_too_big");
            return false;
        }
        Map<Integer, Upload> mine = uploads.computeIfAbsent(player.getUUID(), u -> new HashMap<>());
        if (mine.size() >= MAX_UPLOADS && !mine.containsKey(msg.uploadId())) {
            fail(player, msg.reqId(), ReqError.BUSY, "msg.busy");
            return false;
        }
        mine.put(msg.uploadId(), new Upload(msg.reqId(), msg.kind(), msg.totalBytes(),
                msg.sha1().toLowerCase(java.util.Locale.ROOT)));
        return true;
    }

    public void part(ServerPlayer player, C2SUploadPart msg) {
        Map<Integer, Upload> mine = uploads.get(player.getUUID());
        Upload u = mine == null ? null : mine.get(msg.uploadId());
        if (u == null) {
            return;
        }
        if (msg.index() != u.nextIndex || u.received + msg.data().length > u.total) {
            mine.remove(msg.uploadId());
            fail(player, u.reqId, ReqError.ERROR, "msg.upload_broken");
            return;
        }
        System.arraycopy(msg.data(), 0, u.data, u.received, msg.data().length);
        u.received += msg.data().length;
        u.nextIndex++;
        if (u.received == u.total) {
            mine.remove(msg.uploadId());
            if (!sha1(u.data).equals(u.sha1)) {
                fail(player, u.reqId, ReqError.ERROR, "msg.upload_broken");
                return;
            }
            Map<Integer, byte[]> done = finished.computeIfAbsent(player.getUUID(), x -> new HashMap<>());
            if (done.size() >= MAX_UPLOADS) {
                done.clear();
            }
            done.put(msg.uploadId(), u.data);
        }
    }

    public @Nullable String takeText(UUID player, int uploadId) {
        Map<Integer, byte[]> done = finished.get(player);
        byte[] b = done == null ? null : done.remove(uploadId);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    private void fail(ServerPlayer player, int reqId, ReqError err, String key) {
        lib.out.send(player, new S2CRequestFailed(reqId, err, Component.translatable("structworkshop." + key)));
    }

    public static String sha1(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Set<UUID> pending() {
        return new HashSet<>(queues.keySet());
    }
}
