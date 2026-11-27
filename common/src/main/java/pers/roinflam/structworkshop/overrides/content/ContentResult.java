package pers.roinflam.structworkshop.overrides.content;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.net.s2c.S2CNativeActionResult;

/** 内容动作的结果，网络和命令共用。 */
public record ContentResult(NativeActionStatus status, String entryId, List<Component> lines, int done, int failed) {
    public ContentResult {
        lines = List.copyOf(lines);
    }

    public static ContentResult of(NativeActionStatus status, Component... lines) {
        return new ContentResult(status, "", List.of(lines), status == NativeActionStatus.OK ? 1 : 0,
                status == NativeActionStatus.OK ? 0 : 1);
    }

    public static ContentResult ok(String entryId, List<Component> lines) {
        return new ContentResult(NativeActionStatus.OK, entryId, lines, 1, 0);
    }

    public static ContentResult fail(NativeActionStatus status, String key, Object... args) {
        return of(status, tr(key, args));
    }

    public boolean ok() {
        return status == NativeActionStatus.OK;
    }

    public ContentResult withLine(Component c) {
        List<Component> l = new ArrayList<>(lines);
        l.add(0, c);
        return new ContentResult(status, entryId, l, done, failed);
    }

    public S2CNativeActionResult toPacket(int reqId) {
        String e = entryId.length() > S2CNativeActionResult.MAX_ENTRY ? "" : entryId;
        return new S2CNativeActionResult(reqId, status, e, lines, done, failed);
    }

    /** 几个结果合成一个（一次撤销几个模板这类）：状态取第一个不成功的，行按顺序接起来。 */
    public static ContentResult merge(List<ContentResult> all) {
        if (all.size() == 1) {
            return all.get(0);
        }
        NativeActionStatus st = NativeActionStatus.OK;
        List<Component> lines = new ArrayList<>();
        int done = 0, failed = 0;
        String entry = "";
        for (ContentResult r : all) {
            if (st == NativeActionStatus.OK && !r.ok()) {
                st = r.status();
            }
            if (entry.isEmpty()) {
                entry = r.entryId();
            }
            lines.addAll(r.lines());
            done += r.done();
            failed += r.failed();
        }
        return new ContentResult(done > 0 && failed == 0 ? NativeActionStatus.OK : st, entry, lines, done, failed);
    }

    public static Component tr(String key, Object... args) {
        return Component.translatable("structworkshop.content." + key, args);
    }
}
