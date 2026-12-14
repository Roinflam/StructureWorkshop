package pers.roinflam.structworkshop.client;


// 没装时注册表同步会把选区杖摘掉，选区、预览、按键这些客户端功能都得先看这里。
// Forge 在登录时就能判，两步连着走；有的平台要等对方登记了频道才知道，没装的服永远停在 onJoin
public final class RemoteMod {
    private static volatile boolean present;

    private RemoteMod() {
    }

    public static void onJoin() {
        present = false;
    }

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
