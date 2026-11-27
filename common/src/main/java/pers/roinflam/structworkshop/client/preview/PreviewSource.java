package pers.roinflam.structworkshop.client.preview;

import com.google.common.collect.MapMaker;
import java.util.concurrent.ConcurrentMap;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 预览要画什么：结构库里的某个条目（经客户端缓存取模板）、一个已有的模板，或者客户端世界里的一个选区（保存框用）。
 *
 * <p>选区来源在 {@link #ofClientLevel} 里当场拷下区块段。拷贝挂在这个对象上（按对象身份的弱引用表，
 * 记录本身的字段不变）；同一个选区想刷新，就再调一次 ofClientLevel 拿个新对象交给预览。
 */
public record PreviewSource(Kind kind, @Nullable String entryId, @Nullable String hash,
                            @Nullable SwTemplate template, @Nullable SelectionBox box) {
    public enum Kind { ENTRY, TEMPLATE, CLIENT_LEVEL, NATIVE }

    /** 记录是按值比较的，两次 ofClientLevel 同一个选区会相等，所以快照按对象身份挂（weakKeys 用 == 比较）。 */
    private static final ConcurrentMap<PreviewSource, ClientLevelSnapshot> SNAPSHOTS = new MapMaker().weakKeys()
            .makeMap();

    /** 走客户端模板缓存：内存 → 磁盘 → 向服务端请求。 */
    public static PreviewSource ofEntry(String entryId, String hash) {
        return new PreviewSource(Kind.ENTRY, entryId, hash, null, null);
    }

    /**
     * 游戏内结构，由服务端现算（设计 17.19）：template 不为空时只看那一个模板，否则看整座的第 variant 种。
     * hash 字段放的是客户端缓存用的键，revision 是改动表版本，改过以后键就变了、会重新要。
     */
    public static PreviewSource ofNative(net.minecraft.resources.ResourceLocation structure,
                                         @Nullable net.minecraft.resources.ResourceLocation template, int variant,
                                         long revision) {
        String key = "nat|" + structure + "|" + (template == null ? "-" : template) + "|" + variant + "|" + revision;
        return new PreviewSource(Kind.NATIVE, structure.toString(), key, null, null);
    }

    /** NATIVE 来源的模板 ID；看整座时为 null。 */
    @Nullable
    public net.minecraft.resources.ResourceLocation nativeTemplate() {
        String t = nativePart(2);
        return t == null || t.equals("-") ? null : net.minecraft.resources.ResourceLocation.tryParse(t);
    }

    public int nativeVariant() {
        String v = nativePart(3);
        try {
            return v == null ? 0 : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Nullable
    private String nativePart(int i) {
        if (kind != Kind.NATIVE || hash == null) {
            return null;
        }
        String[] parts = hash.split("\\|");
        return i < parts.length ? parts[i] : null;
    }

    /** 已经有模板对象。 */
    public static PreviewSource ofTemplate(SwTemplate template) {
        return new PreviewSource(Kind.TEMPLATE, null, template.hash(), template, null);
    }

    /** 保存框用：必须在客户端主线程调，当场拷下选区覆盖的区块段，之后只读拷贝（设计 10.6）。选区不完整时抛异常。 */
    public static PreviewSource ofClientLevel(SelectionBox box) {
        PreviewSource s = new PreviewSource(Kind.CLIENT_LEVEL, null, null, null, box);
        SNAPSHOTS.put(s, ClientLevelSnapshot.capture(box));
        return s;
    }

    /** ofClientLevel 拷下的快照；别的来源为 null。 */
    @Nullable
    public ClientLevelSnapshot snapshot() {
        return kind == Kind.CLIENT_LEVEL ? SNAPSHOTS.get(this) : null;
    }
}
