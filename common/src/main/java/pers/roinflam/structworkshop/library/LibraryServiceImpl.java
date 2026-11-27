package pers.roinflam.structworkshop.library;

import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import pers.roinflam.structworkshop.service.LibraryService;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 给世界生成等模块用的结构库接口。服务器没起来（或已经关了）时快照是空的、取不到模板；
 * 起来之后转给当前的 {@link Library}。任何线程都可以调。
 */
public final class LibraryServiceImpl implements LibraryService {
    @Override
    public LibrarySnapshot snapshot() {
        Library lib = LibraryModule.current();
        return lib == null ? LibrarySnapshot.EMPTY : lib.store().snapshot();
    }

    @Override
    public @Nullable SwTemplate resolveTemplate(String hash, String sid, @Nullable MinecraftServer server) {
        Library lib = LibraryModule.current();
        return lib == null ? null : lib.templates().resolve(hash, sid, server != null);
    }

    @Override
    public void pinTemplate(MinecraftServer server, String hash) {
        Library lib = LibraryModule.current();
        if (lib != null) {
            lib.templates().pin(hash);
        }
    }

    @Override
    public boolean isRevoked(MinecraftServer server, String hash, String sid) {
        Library lib = LibraryModule.current();
        return lib != null && lib.isRevoked(hash, sid);
    }
}
