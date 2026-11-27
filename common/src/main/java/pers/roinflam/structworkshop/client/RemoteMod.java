package pers.roinflam.structworkshop.client;


/**
 * 当前连着的服务端装没装本模组。没装时注册表同步会把选区杖摘掉，选区、预览、按键这些客户端功能都得先看这里再动。
 *
 * <p>进服分两步：{@link #onJoin()} 先当对方没装，确认对方装了再 {@link #onPeerReady()}。Forge 在登录时就能判，
 * 两步连着走；有的平台要等对方登记了频道才知道，没装的服永远停在第一步。
 */
public final class RemoteMod {
    private static volatile boolean present;

    private RemoteMod() {
    }

    public static void onJoin() {
        present = false;
    }

    /** 确认服务端装了本模组；同一次连接里只有第一次返回真。 */
    public static boolean onPeerReady() {
        if (present) {
            return false;
        }
        present = true;
        return true;
    }

    public static void onLogout() {
        present = false;
    }

    public static boolean present() {
        return present;
    }
}
