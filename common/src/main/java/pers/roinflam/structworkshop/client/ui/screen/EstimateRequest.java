package pers.roinflam.structworkshop.client.ui.screen;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SEstimate;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;

/** 「在当前世界估算」的一次请求：以玩家为中心 {@link #WINDOW} 格，带上未应用的修改；卡片只管怎么画。 */
final class EstimateRequest {
    static final int WINDOW = 2048;

    private final EditHost host;
    private final Runnable changed;
    private int req;
    @Nullable
    private EstimateResult result;
    private boolean fromDraft;
    @Nullable
    private ChunkPos center;

    EstimateRequest(EditHost host, Runnable changed) {
        this.host = host;
        this.changed = changed;
    }

    boolean running() {
        return req != 0;
    }

    boolean canStart() {
        return host.working() != null && Minecraft.getInstance().player != null;
    }

    @Nullable
    EstimateResult result() {
        return result;
    }

    boolean fromDraft() {
        return fromDraft;
    }

    ChunkPos center() {
        return center == null ? new ChunkPos(0, 0) : center;
    }

    void start() {
        StructureEntry e = host.working();
        Minecraft mc = Minecraft.getInstance();
        if (e == null || mc.player == null || req != 0) {
            return;
        }
        String id = e.id();
        Draft d = LibraryClientState.get().draft(id);
        int base = d != null ? d.baseRevision() : e.revision();
        String json = d != null && d.dirty() ? Draft.toJson(d.changes()) : null;
        fromDraft = json != null;
        center = mc.player.chunkPosition();
        result = null;
        req = ClientRequests.send(r -> new C2SEstimate(r, id, base, json, WINDOW, true), this::onReply);
        changed.run();
    }

    private void onReply(Object reply) {
        if (reply instanceof S2CEstimateResult r) {
            result = r.result();
            if (r.result().done()) {
                req = 0;
            }
        } else if (reply instanceof S2CRequestFailed f) {
            req = 0;
            host.screen().toasts().show(ToastKind.ERROR, f.message());
        }
        changed.run();
    }

    void stop() {
        if (req != 0) {
            int r = req;
            req = 0;
            ClientRequests.cancel(r);
            SwNetwork.toServer(new C2SCancel(r));
        }
        changed.run();
    }
}
