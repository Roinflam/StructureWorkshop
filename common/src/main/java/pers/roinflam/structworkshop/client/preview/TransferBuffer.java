package pers.roinflam.structworkshop.client.preview;

/**
 * 一次分片传输的拼装：分片必须按序号 0、1、2… 依次到，总字节不能超过开头声明的大小，
 * 收齐后长度必须正好等于声明值。任何一条不满足都抛 IllegalStateException，调用方按出错丢弃整个传输。
 * 纯数据，不碰客户端类。
 */
public final class TransferBuffer {
    /** 单个传输最多收这么多字节（模板文件压缩后不会到这个量，防坏包把内存吃光）。 */
    public static final int MAX_BYTES = 64 << 20;

    private final int totalBytes;
    private final int parts;
    private final byte[] data;
    private int received;
    private int nextIndex;

    public TransferBuffer(int totalBytes, int parts) {
        if (totalBytes < 0 || totalBytes > MAX_BYTES) {
            throw new IllegalStateException("bad transfer size " + totalBytes);
        }
        if (parts < 0 || (parts == 0) != (totalBytes == 0)) {
            throw new IllegalStateException("bad part count " + parts + " for " + totalBytes + " bytes");
        }
        this.totalBytes = totalBytes;
        this.parts = parts;
        this.data = new byte[totalBytes];
    }

    /** 收一片；返回是否已经收齐。 */
    public boolean accept(int index, byte[] chunk) {
        if (index != nextIndex) {
            throw new IllegalStateException("part " + index + " out of order, expected " + nextIndex);
        }
        if (index >= parts) {
            throw new IllegalStateException("more parts than announced");
        }
        if (chunk.length > totalBytes - received) {
            throw new IllegalStateException("transfer larger than announced");
        }
        System.arraycopy(chunk, 0, data, received, chunk.length);
        received += chunk.length;
        nextIndex++;
        if (nextIndex == parts) {
            if (received != totalBytes) {
                throw new IllegalStateException("transfer ended at " + received + " of " + totalBytes + " bytes");
            }
            return true;
        }
        return false;
    }

    public float progress() {
        return totalBytes == 0 ? 1f : received / (float) totalBytes;
    }

    public int received() {
        return received;
    }

    public int totalBytes() {
        return totalBytes;
    }

    public boolean complete() {
        return nextIndex == parts && received == totalBytes;
    }

    /** 收齐后的字节（内部数组本身，不再改动）。 */
    public byte[] bytes() {
        if (!complete()) {
            throw new IllegalStateException("transfer not complete");
        }
        return data;
    }
}
