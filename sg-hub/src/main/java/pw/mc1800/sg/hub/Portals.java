package pw.mc1800.sg.hub;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitTask;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 传送门选区 + 跨服在线人数。
 * 走进配置的方块范围就通过代理（Velocity 的 BungeeCord 通道）把玩家送到对应区服；
 * 定时向代理查询各区在线人数，供 %sghub_online_<服名>% 使用。
 */
final class Portals implements Listener, PluginMessageListener {

    static final String CHANNEL = "BungeeCord";

    record Portal(String id, String server, String world, int x1, int y1, int z1, int x2, int y2, int z2,
                  String message) {
        boolean contains(String w, int x, int y, int z) {
            return world.equals(w) && x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }
    }

    private final HubPlugin plugin;
    private final Map<String, Integer> online = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private volatile List<Portal> portals = List.of();
    private volatile boolean enabled;
    private volatile long cooldownMillis = 3000;
    private volatile String needLogin = "";
    private volatile List<String> countServers = List.of();
    private BukkitTask countTask;

    Portals(HubPlugin plugin) {
        this.plugin = plugin;
    }

    void load(ConfigurationSection root) {
        ConfigurationSection c = root.getConfigurationSection("portals");
        List<Portal> list = new ArrayList<>();
        enabled = c != null && c.getBoolean("enabled", false);
        if (c != null) {
            // 0 = 秒传；内部仍留 0.5 秒防止一步踩两格时重复发送
            cooldownMillis = Math.max(500L, c.getInt("cooldown-seconds", 0) * 1000L);
            needLogin = c.getString("need-login-message", "&c请先登录：&a/l 密码");
            ConfigurationSection ls = c.getConfigurationSection("list");
            if (ls != null) {
                for (String id : ls.getKeys(false)) {
                    ConfigurationSection s = ls.getConfigurationSection(id);
                    if (s == null) {
                        continue;
                    }
                    int[] a = xyz(s.getString("from", ""));
                    int[] b = xyz(s.getString("to", s.getString("from", "")));
                    String server = s.getString("server", "");
                    if (a == null || b == null || server.isEmpty()) {
                        plugin.getLogger().warning("传送门 " + id + " 配置不完整：要有 server、from（x y z）");
                        continue;
                    }
                    list.add(new Portal(id, server, s.getString("world", "lobby"),
                            Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                            Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.max(a[2], b[2]),
                            s.getString("message", "&a正在传送……")));
                }
            }
        }
        portals = List.copyOf(list);

        ConfigurationSection oc = root.getConfigurationSection("online-count");
        countServers = oc == null ? List.of() : List.copyOf(oc.getStringList("servers"));
        int interval = oc == null ? 5 : Math.max(2, oc.getInt("interval-seconds", 5));
        if (countTask != null) {
            countTask.cancel();
            countTask = null;
        }
        if (!countServers.isEmpty()) {
            countTask = Bukkit.getScheduler().runTaskTimer(plugin, this::requestCounts, 40L, interval * 20L);
        }
    }

    String summary() {
        return "传送门 " + (enabled ? portals.size() + " 个" : "关") + "，跨服人数 "
                + (countServers.isEmpty() ? "关" : String.join("/", countServers));
    }

    private static int[] xyz(String s) {
        String[] p = s.trim().split("[\\s,]+");
        if (p.length != 3) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 某区在线人数；还没查到时返回 0。 */
    int online(String server) {
        return online.getOrDefault(server, 0);
    }

    void stop() {
        if (countTask != null) {
            countTask.cancel();
        }
    }

    // ---------- 进门 ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!enabled || !e.hasChangedBlock()) {
            return;
        }
        var to = e.getTo();
        String w = to.getWorld().getName();
        int x = to.getBlockX();
        int y = to.getBlockY();
        int z = to.getBlockZ();
        for (Portal p : portals) {
            // 脚或头碰到门都算
            if (p.contains(w, x, y, z) || p.contains(w, x, y + 1, z)) {
                enter(e.getPlayer(), p);
                return;
            }
        }
    }

    private void enter(Player player, Portal p) {
        long now = System.currentTimeMillis();
        Long last = cooldown.get(player.getUniqueId());
        if (last != null && now - last < cooldownMillis) {
            return;
        }
        cooldown.put(player.getUniqueId(), now);
        if (!AuthHook.loggedIn(player)) {
            player.sendMessage(Text.of(player, needLogin));
            return;
        }
        player.sendMessage(Text.of(player, p.message()));
        send(player, "Connect", p.server());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cooldown.remove(e.getPlayer().getUniqueId());
    }

    // ---------- 代理通信 ----------

    private void send(Player via, String sub, String arg) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeUTF(sub);
            out.writeUTF(arg);
            via.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
        } catch (IOException ignored) {
            // 写内存流不会失败
        }
    }

    private void requestCounts() {
        // 插件消息要借一个在线玩家的连接发出去；没人在线时不用查
        Player any = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (any == null) {
            return;
        }
        for (String s : countServers) {
            send(any, "PlayerCount", s);
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel)) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            if (!"PlayerCount".equals(in.readUTF())) {
                return;
            }
            String server = in.readUTF();
            online.put(server, in.readInt());
        } catch (IOException ignored) {
            // 别的子频道或格式不对，忽略
        }
    }
}
