package pw.mc1800.sg.hub;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

import java.time.Duration;

/** 各服通用：Shift+F 菜单、进服标题、进出服提示、聊天格式。 */
final class CommonListener implements Listener {

    private final HubPlugin plugin;

    CommonListener(HubPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        HubSettings s = plugin.settings();
        Player p = e.getPlayer();
        if (!s.shiftF() || !p.isSneaking() || s.shiftFCommand().isEmpty()) {
            return;
        }
        e.setCancelled(true);
        p.performCommand(s.shiftFCommand());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent e) {
        HubSettings s = plugin.settings();
        Player p = e.getPlayer();
        if (!"default".equalsIgnoreCase(s.joinMessage())) {
            e.joinMessage(s.joinMessage().isEmpty() ? null : Text.of(p, s.joinMessage()));
        }
        if (s.joinTitle().isEmpty() && s.joinSubtitle().isEmpty()) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) {
                return;
            }
            HubSettings now = plugin.settings();
            p.showTitle(Title.title(Text.of(p, now.joinTitle()), Text.of(p, now.joinSubtitle()),
                    Title.Times.times(ticks(now.fadeIn()), ticks(now.stay()), ticks(now.fadeOut()))));
        }, s.titleDelay());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent e) {
        HubSettings s = plugin.settings();
        if (!"default".equalsIgnoreCase(s.quitMessage())) {
            e.quitMessage(s.quitMessage().isEmpty() ? null : Text.of(e.getPlayer(), s.quitMessage()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent e) {
        HubSettings s = plugin.settings();
        if (!s.chat()) {
            return;
        }
        String fmt = s.chatFormat();
        int at = fmt.indexOf("{message}");
        String before = at < 0 ? fmt : fmt.substring(0, at);
        String after = at < 0 ? "" : fmt.substring(at + "{message}".length());
        Player p = e.getPlayer();
        // 变量在这里算一次；玩家说的话原样拼进去，不解析颜色码
        Component head = Text.of(p, before);
        Component tail = Text.of(p, after);
        e.renderer(ChatRenderer.viewerUnaware((source, displayName, message) ->
                Component.empty().append(head).append(message).append(tail)));
    }

    private static Duration ticks(int t) {
        return Duration.ofMillis(Math.max(0, t) * 50L);
    }
}
