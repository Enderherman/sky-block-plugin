package pw.mc1800.sg.title;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * 聊天里鼠标放到称号上显示获得方式（用户 12-20 要求）。
 * 聊天文字由 SG-Hub 在 HIGH 设 renderer 拼好；本插件 softdepend SG-Hub、晚于它注册，同样在 HIGH 时
 * 包一层 renderer，把渲染结果里的称号文字换成带悬停的版本。SG-Chat 在 HIGHEST 用 renderer 的结果转系统消息，悬停会保留。
 */
final class ChatHover implements Listener {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private final TitlePlugin plugin;

    ChatHover(TitlePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        if (!plugin.getConfig().getBoolean("chat-hover", true)) {
            return;
        }
        TitlePlugin.Def d = plugin.current(e.getPlayer().getUniqueId());
        if (d == null) {
            return;
        }
        String plain = PlainTextComponentSerializer.plainText().serialize(LEGACY.deserialize(d.display()));
        if (plain.isBlank()) {
            return;
        }
        Component hover = LEGACY.deserialize(d.display())
                .append(Component.newline())
                .append(LEGACY.deserialize("&f获得方式：&e" + d.how()))
                .append(LEGACY.deserialize(d.effectText().isEmpty() ? "" : "\n&f佩戴效果：&b" + d.effectText()));
        TextReplacementConfig cfg = TextReplacementConfig.builder()
                .matchLiteral(plain)
                .once()
                .replacement(b -> b.hoverEvent(HoverEvent.showText(hover)))
                .build();
        ChatRenderer inner = e.renderer();
        e.renderer((source, displayName, message, viewer) ->
                inner.render(source, displayName, message, viewer).replaceText(cfg));
    }
}
