package pers.roinflam.structworkshop.service;

import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import pers.roinflam.structworkshop.template.SwTemplate;

/** 结构库（存储、模板读取）提供给别的模块的接口。实现是 library 模块。 */
public interface LibraryService {
    /** 任意线程可调，返回不可变快照；变更通知走 SwServices.addLibraryListener。 */
    LibrarySnapshot snapshot();

    /** 任意线程可调，可能同步读盘；世界缓存排在 config 前面，找不到返回 null。 */
    @Nullable SwTemplate resolveTemplate(String hash, String sid, @Nullable MinecraftServer server);

    /** 任意线程可调，异步把模板复制进世界缓存。 */
    void pinTemplate(MinecraftServer server, String hash);

    /**
     * 删除结构时选了「撤销本世界中还没放完的」：sid 是 piece 记下的结构 ID。库里还有同 ID、同模板的条目
     * （从回收站恢复了、重新保存或导入了）就不算撤销；复制出来的同模板结构 ID 不同，也不受影响。
     */
    boolean isRevoked(MinecraftServer server, String hash, String sid);

    LibraryService NOOP = new LibraryService() {
        @Override
        public LibrarySnapshot snapshot() {
            return LibrarySnapshot.EMPTY;
        }

        @Override
        public @Nullable SwTemplate resolveTemplate(String hash, String sid, @Nullable MinecraftServer server) {
            return null;
        }

        @Override
        public void pinTemplate(MinecraftServer server, String hash) {
        }

        @Override
        public boolean isRevoked(MinecraftServer server, String hash, String sid) {
            return false;
        }
    };
}
