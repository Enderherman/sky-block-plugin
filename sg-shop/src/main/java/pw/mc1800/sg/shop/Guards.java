package pw.mc1800.sg.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.net.InetSocketAddress;
import java.util.Locale;

/** 新号门槛、同 IP 转账拦截、刷怪蛋改刷怪笼拦截、商店刷怪笼放置。 */
final class Guards implements Listener {

    private final ShopPlugin plugin;

    Guards(ShopPlugin plugin) {
        this.plugin = plugin;
    }

    static double hoursPlayed(Player p) {
        return p.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20.0 / 3600.0;
    }

    /** "pay abc 10" 是否命中 "pay"；去掉 "essentials:" 这类前缀。返回命中后剩下的参数，没命中返回 null。 */
    static String[] matchCommand(String raw, String pattern) {
        String s = raw.startsWith("/") ? raw.substring(1) : raw;
        s = s.trim().toLowerCase(Locale.ROOT);
        int sp = s.indexOf(' ');
        String label = sp < 0 ? s : s.substring(0, sp);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        if (s.equals(pattern)) {
            return new String[0];
        }
        if (s.startsWith(pattern + " ")) {
            return s.substring(pattern.length() + 1).trim().split("\\s+");
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        Settings s = plugin.settings();
        String msg = e.getMessage();
        if (s.gateEnabled && !p.hasPermission("sg.shop.gate.bypass")) {
            for (String pat : s.gateCommands) {
                if (matchCommand(msg, pat) != null && hoursPlayed(p) < s.gateHours) {
                    e.setCancelled(true);
                    plugin.send(p, Text.fill(plugin.getConfig().getString("messages.gate",
                            "&c新玩家累计在线满 {hours} 小时后才能用这个功能（你已在线 {played} 小时）"),
                            "{hours}", Catalog.fmt(s.gateHours), "{played}", String.format("%.1f", hoursPlayed(p))));
                    return;
                }
            }
        }
        if (!p.hasPermission("sg.shop.sameip.bypass")) {
            for (String pat : s.sameIpCommands) {
                String[] args = matchCommand(msg, pat);
                if (args == null || args.length == 0) {
                    continue;
                }
                Player t = Bukkit.getPlayerExact(args[0]);
                if (t != null && t != p && sameIp(p, t)) {
                    e.setCancelled(true);
                    plugin.msg(p, "same-ip");
                    return;
                }
            }
        }
    }

    private static boolean sameIp(Player a, Player b) {
        InetSocketAddress x = a.getAddress();
        InetSocketAddress y = b.getAddress();
        return x != null && y != null && x.getAddress() != null && x.getAddress().equals(y.getAddress());
    }

    /** 不许用刷怪蛋改刷怪笼的种类（否则买个便宜刷怪笼 + 村民蛋 = 无限村民）。 */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!plugin.settings().blockSpawnerEggs || e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block b = e.getClickedBlock();
        ItemStack it = e.getItem();
        if (b == null || b.getType() != Material.SPAWNER || it == null || !it.getType().name().endsWith("_SPAWN_EGG")) {
            return;
        }
        if (e.getPlayer().hasPermission("sg.shop.spawner.bypass")) {
            return;
        }
        e.setCancelled(true);
        plugin.msg(e.getPlayer(), "spawner-egg");
    }

    /** 商店卖的刷怪笼放下后设置种类。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        ItemStack it = e.getItemInHand();
        if (it.getType() != Material.SPAWNER || !it.hasItemMeta()) {
            return;
        }
        String type = it.getItemMeta().getPersistentDataContainer().get(ShopMenu.SPAWNER_KEY, PersistentDataType.STRING);
        if (type == null) {
            return;
        }
        EntityType et;
        try {
            et = EntityType.valueOf(type);
        } catch (IllegalArgumentException ex) {
            return;
        }
        Block b = e.getBlockPlaced();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (b.getState() instanceof CreatureSpawner cs) {
                cs.setSpawnedType(et);
                cs.update(true, false);
            }
        });
    }
}
