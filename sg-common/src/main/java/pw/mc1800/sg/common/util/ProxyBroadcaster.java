package pw.mc1800.sg.common.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * 全服广播：通过 BungeeCord 插件消息通道的 MessageRaw 发给代理上的所有玩家（Velocity 需要开
 * {@code bungee-plugin-message-channel = true}）。本服没有在线玩家（发不出插件消息）或关闭跨服时，只在本服广播。
 */
public final class ProxyBroadcaster {

    private static final String CHANNEL = "BungeeCord";

    private final Plugin plugin;
    private final boolean enabled;

    public ProxyBroadcaster(Plugin plugin, boolean crossServer) {
        this.plugin = plugin;
        this.enabled = crossServer;
        if (crossServer) {
            plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        }
    }

    public void broadcast(Component message) {
        Player carrier = enabled ? Bukkit.getOnlinePlayers().stream().findFirst().orElse(null) : null;
        if (carrier == null) {
            Bukkit.broadcast(message);
            return;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeUTF("MessageRaw");
            out.writeUTF("ALL");
            out.writeUTF(GsonComponentSerializer.gson().serialize(message));
            carrier.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("跨服广播失败，改为本服广播：" + e);
            Bukkit.broadcast(message);
        }
    }

    public void close() {
        if (enabled) {
            plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        }
    }
}
