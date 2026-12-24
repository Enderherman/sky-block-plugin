package pw.mc1800.sg.pve;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.List;

/**
 * 塔重排过高度，旧的下线位置、家、/back 会落在半空、墙里或别的层。
 * 搬家前就下线的人一进来先送回 1F 大厅；传送到塔范围内没有落脚地方的位置，也改到 1F 大厅。
 */
final class TowerMoved implements Listener {
    private final PvePlugin plugin;

    TowerMoved(PvePlugin plugin) {
        this.plugin = plugin;
    }

    private Location hall(Location l) {
        List<Double> h = plugin.getConfig().getDoubleList("tower.hall");
        return h.size() < 3 ? null : new Location(l.getWorld(), h.get(0), h.get(1), h.get(2));
    }

    private boolean near(Location l) {
        return plugin.inWorld(l) && Math.abs(l.getBlockX() - plugin.tower.cx) <= plugin.tower.radius
                && Math.abs(l.getBlockZ() - plugin.tower.cz) <= plugin.tower.radius;
    }

    private static boolean standable(Location l) {
        Block feet = l.getBlock();
        if (feet.getType().isOccluding() || feet.getRelative(0, 1, 0).getType().isOccluding()) {
            return false;
        }
        for (int i = 0; i <= 3; i++) {
            if (feet.getRelative(0, -i, 0).getType().isSolid()) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        long moved = plugin.getConfig().getLong("tower.moved-at", 0) * 1000;
        if (!near(p.getLocation()) || !(p.getLastSeen() > 0 && p.getLastPlayed() < moved) && standable(p.getLocation())) {
            return;
        }
        Location to = hall(p.getLocation());
        if (to != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) {
                    p.teleport(to);
                    plugin.msg(p, "&f尖塔重新排过楼层，已把你送回 1F 大厅");
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        GameMode g = e.getPlayer().getGameMode();
        if (g == GameMode.CREATIVE || g == GameMode.SPECTATOR || !near(e.getTo()) || standable(e.getTo())) {
            return;
        }
        Location to = hall(e.getTo());
        if (to != null) {
            e.setTo(to);
            plugin.msg(e.getPlayer(), "&f这个位置已经不在了，送你到 1F 大厅");
        }
    }
}
