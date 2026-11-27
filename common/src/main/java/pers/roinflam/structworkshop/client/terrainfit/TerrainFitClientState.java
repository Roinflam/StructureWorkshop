package pers.roinflam.structworkshop.client.terrainfit;

import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;

/** 客户端记着的地形贴合开关状态。 */
public final class TerrainFitClientState {
    /** 整个换掉而不是逐个字段写，包线程写、渲染线程读时不会读到半新半旧的。 */
    public record Snapshot(boolean known, boolean enabled, boolean available, int reasonCode, int version) {
    }

    private static volatile Snapshot current = new Snapshot(false, false, false, 0, 0);

    private TerrainFitClientState() {
    }

    public static void accept(S2CTerrainFitState msg) {
        Snapshot old = current;
        current = new Snapshot(true, msg.enabled(), msg.available(), msg.reasonCode(), old.version() + 1);
    }

    public static Snapshot get() {
        return current;
    }

    /** 收到过 58 号包没有；没收到说明结构库还没订阅上。 */
    public static boolean known() {
        return current.known();
    }

    public static boolean enabled() {
        return current.enabled();
    }

    public static boolean available() {
        return current.available();
    }

    public static int reasonCode() {
        return current.reasonCode();
    }

    /** 每收到一个 58 加一；界面拿它判断要不要按服务端的值重设开关。 */
    public static int version() {
        return current.version();
    }
}
