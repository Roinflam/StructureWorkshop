package pers.roinflam.structworkshop.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 命令回复和发给玩家的文字的统一出口。没装本模组的客户端没有语言文件，翻译键会原样显示成键名，
 * 所以发给这种连接之前，把本模组的键换成「带回退文字的翻译」：回退文字取服务端 jar 里 natives.fallbackLanguage 那份语言表，
 * 客户端查不到键就显示回退文字，参数和样式照原版的规则排。装了的连接照旧发翻译键。
 *
 * <p>别的类里直接 sendSystemMessage 的地方不少（保存结果、设点提示），没装的连接上另挂一个出站处理器，
 * 把发出去的系统消息也过一遍，免得漏掉。
 */
public final class Replies {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String HANDLER = "structworkshop_lang";
    private static final String DEFAULT_LANG = "zh_cn";
    private static final Pattern LANG_CODE = Pattern.compile("[a-z0-9_]{2,16}");
    // 组件可以无限嵌套，限个深度防栈溢出；正常的回复不会超过十层
    private static final int MAX_DEPTH = 32;

    private static volatile String tableLang;
    private static volatile Map<String, String> table = Map.of();
    private static volatile boolean pipelineWarned;

    private Replies() {
    }

    public static void ok(CommandSourceStack src, Component c) {
        Component out = forSource(src, c);
        src.sendSuccess(() -> out, false);
    }

    public static void fail(CommandSourceStack src, Component c) {
        src.sendFailure(forSource(src, c));
    }

    public static void line(CommandSourceStack src, Component c) {
        src.sendSystemMessage(forSource(src, c));
    }

    public static void toPlayer(ServerPlayer p, Component c, boolean overlay) {
        p.displayClientMessage(needsLocal(p) ? localize(c) : c, overlay);
    }

    /** 服务端语言表里的一条文字；找不到给 def。物品名这类只能写字面文字的地方用。 */
    public static String plain(String key, String def) {
        return table().getOrDefault(key, def);
    }

    public static boolean needsLocal(ServerPlayer p) {
        return !Platform.get().isFakePlayer(p) && !SwNetwork.remotePresent(p);
    }

    private static Component forSource(CommandSourceStack src, Component c) {
        return src.getEntity() instanceof ServerPlayer p && needsLocal(p) ? localize(c) : c;
    }

    // ---- 换成带回退文字的翻译 ----

    /** 不含本模组的键就原样返回同一个对象。 */
    public static Component localize(Component c) {
        Map<String, String> t = table();
        if (t.isEmpty() || !mentions(c, t, 0)) {
            return c;
        }
        return convert(c, t, 0);
    }

    private static boolean mentions(Component c, Map<String, String> t, int depth) {
        if (depth > MAX_DEPTH) {
            return false;
        }
        if (c.getContents() instanceof TranslatableContents tc) {
            if (t.containsKey(tc.getKey())) {
                return true;
            }
            for (Object a : tc.getArgs()) {
                if (a instanceof Component ac && mentions(ac, t, depth + 1)) {
                    return true;
                }
            }
        }
        Component hover = hoverText(c.getStyle());
        if (hover != null && mentions(hover, t, depth + 1)) {
            return true;
        }
        for (Component s : c.getSiblings()) {
            if (mentions(s, t, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static Component convert(Component c, Map<String, String> t, int depth) {
        if (depth > MAX_DEPTH) {
            return c;
        }
        MutableComponent out;
        if (c.getContents() instanceof TranslatableContents tc) {
            Object[] args = tc.getArgs().clone();
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof Component ac) {
                    args[i] = convert(ac, t, depth + 1);
                }
            }
            String fallback = t.getOrDefault(tc.getKey(), tc.getFallback());
            out = Component.translatableWithFallback(tc.getKey(), fallback, args);
        } else {
            out = MutableComponent.create(c.getContents());
        }
        Style style = c.getStyle();
        Component hover = hoverText(style);
        if (hover != null) {
            style = style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, convert(hover, t, depth + 1)));
        }
        out.setStyle(style);
        for (Component s : c.getSiblings()) {
            out.append(convert(s, t, depth + 1));
        }
        return out;
    }

    @Nullable
    private static Component hoverText(Style s) {
        HoverEvent h = s.getHoverEvent();
        return h == null ? null : h.getValue(HoverEvent.Action.SHOW_TEXT);
    }

    // ---- 语言表 ----

    private static Map<String, String> table() {
        String lang = configuredLang();
        if (!lang.equals(tableLang)) {
            synchronized (Replies.class) {
                if (!lang.equals(tableLang)) {
                    table = loadTable(lang);
                    tableLang = lang;
                }
            }
        }
        return table;
    }

    private static String configuredLang() {
        try {
            String v = SwConfig.NATIVES_FALLBACK_LANGUAGE.get();
            return v == null ? DEFAULT_LANG : v.trim().toLowerCase(Locale.ROOT);
        } catch (IllegalStateException notLoaded) {
            return DEFAULT_LANG;
        }
    }

    /** en_us 打底，再用配置的语言盖上去：配置的那份缺的键至少有英文。 */
    private static Map<String, String> loadTable(String lang) {
        Map<String, String> out = new HashMap<>();
        readLang("en_us", out);
        if (!lang.equals("en_us")) {
            boolean found = LANG_CODE.matcher(lang).matches() && readLang(lang, out);
            if (!found) {
                LOGGER.warn("language {} not found in the jar, replies to players without the mod use {}", lang, DEFAULT_LANG);
                readLang(DEFAULT_LANG, out);
            }
        }
        return Map.copyOf(out);
    }

    private static boolean readLang(String code, Map<String, String> into) {
        try {
            Path path = Platform.get().findOwnResource("assets", SwIds.MODID, "lang", code + ".json").orElse(null);
            if (path == null) {
                return false;
            }
            try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    if (e.getValue().isJsonPrimitive()) {
                        into.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            }
            return true;
        } catch (Exception e) {
            LOGGER.warn("could not read language {}: {}", code, e.toString());
            return false;
        }
    }

    // ---- 没装的连接上的出站处理器 ----

    /** 进服第一步：这时还不一定知道对方装没装，没确认装了的连接先挂换字处理器。 */
    public static void onJoin(ServerPlayer p) {
        Connection conn = Platform.get().connection(p);
        if (!needsLocal(p) || conn == null) {
            return;
        }
        try {
            Channel ch = Platform.get().channel(conn);
            if (ch == null || ch.pipeline().get(HANDLER) != null) {
                return;
            }
            // 放在 packet_handler 跟前：出站从尾往头走，这样在编码器之前拿到的还是包对象
            ch.pipeline().addBefore("packet_handler", HANDLER, new Localizer());
        } catch (RuntimeException ex) {
            if (!pipelineWarned) {
                pipelineWarned = true;
                LOGGER.warn("could not hook chat localization for players without the mod; only command replies are translated: {}",
                        ex.toString());
            }
        }
    }

    /** 确认对方装了：进服时先挂上的换字处理器拔掉，之后照常发翻译键。 */
    public static void onPeerReady(ServerPlayer p) {
        Connection conn = Platform.get().connection(p);
        if (conn == null) {
            return;
        }
        try {
            Channel ch = Platform.get().channel(conn);
            if (ch != null && ch.pipeline().get(HANDLER) != null) {
                ch.pipeline().remove(HANDLER);
            }
        } catch (RuntimeException ex) {
            // 和别的线程同时拔掉了，或者连接已经关了
            LOGGER.debug("could not remove chat localization handler: {}", ex.toString());
        }
    }

    private static final class Localizer extends ChannelOutboundHandlerAdapter {
        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            Object out = msg;
            if (msg instanceof ClientboundSystemChatPacket p) {
                try {
                    Component c = localize(p.content());
                    if (c != p.content()) {
                        out = new ClientboundSystemChatPacket(c, p.overlay());
                    }
                } catch (RuntimeException ignored) {
                    // 翻不了就发原样，不能因为这个断线
                }
            }
            super.write(ctx, out, promise);
        }
    }
}
