package pers.roinflam.structworkshop.platform;

// 配置 spec 的登记和加载 / 热改回调在各平台入口里做（那里能直接写 spec 类），不经这个接口。
public interface PlatformConfig {
    static PlatformConfig get() {
        return Services.ConfigHolder.INSTANCE;
    }

    // 主线程上调。写坏了的文件先挡下、当前值不变；能读但不合 spec 的先备份再改正写回；换上后照常发一次热改回调。
    ConfigReloadResult reloadCommon();
}
