package pw.mc1800.sg.pve;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * 塔重排过高度，旧的下线位置、家、/back 会落在半空、墙里或别的层。
 * 搬家前就下线的人一进来先送回 1F 大厅；传送到塔范围内没有落脚地方的位置，也改到 1F 大厅。
 */
final class TowerMoved implements Listener {
    private static final NamespacedKey SWEPT = new NamespacedKey("sgpve", "swept");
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

    /** 在某一层里（离地 6 格以内）或塔顶场地上，并且脚下有地、身体不卡方块。旧高度正好都落在离地 7 格以上，会被挡下。 */
    private boolean standable(Location l) {
        return standable(l, false);
    }

    /** anyHeight：不管离这层地面多高，只看脚下有没有地、身体卡不卡方块。 */
    private boolean standable(Location l, boolean anyHeight) {
        double arena = plugin.getConfig().getDouble("tower.arena-y", 0);
        boolean level = anyHeight || arena != 0 && l.getY() >= arena - 1;
        for (Tower.Floor f : plugin.tower.floors.values()) {
            level |= l.getY() >= f.y() - 0.6 && l.getY() <= f.y() + 6.5;
        }
        Block feet = l.getBlock();
        if (!level || feet.getType().isOccluding() || feet.getRelative(0, 1, 0).getType().isOccluding()) {
            return false;
        }
        for (int i = 0; i <= 3; i++) {
            if (feet.getRelative(0, -i, 0).getType().isSolid()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 搬家前留下的怪、箭、经验球还存在各区块里，坐标是旧的，区块一加载就会在别的层醒来。
     * 每个区块搬家后第一次加载时清一遍（这个世界只有塔，没有别的实体），记在区块上，只清一次。
     */
    private void sweep(Chunk c, List<Entity> found) {
        long moved = plugin.getConfig().getLong("tower.moved-at", 0);
        if (moved == 0 || c.getPersistentDataContainer().getOrDefault(SWEPT, PersistentDataType.LONG, 0L) >= moved) {
            return;
        }
        c.getPersistentDataContainer().set(SWEPT, PersistentDataType.LONG, moved);
        int n = 0;
        for (Entity e : found) {
            if (!(e instanceof Player)) {
                e.remove();
                n++;
            }
        }
        if (n > 0) {
            plugin.getLogger().info("[搬塔] 区块 " + c.getX() + "," + c.getZ() + " 清掉旧实体 " + n + " 个");
        }
    }

    /** 插件启动时已经加载的区块。 */
    void sweepLoaded() {
        for (World w : Bukkit.getWorlds()) {
            if (plugin.inWorld(w.getSpawnLocation())) {
                for (Chunk c : w.getLoadedChunks()) {
                    if (c.isEntitiesLoaded()) {
                        sweep(c, List.of(c.getEntities()));
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntities(EntitiesLoadEvent e) {
        if (plugin.inWorld(e.getWorld().getSpawnLocation())) {
            sweep(e.getChunk(), e.getEntities());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        if (near(e.getRespawnLocation()) && !standable(e.getRespawnLocation())) {
            Location to = hall(e.getRespawnLocation());
            if (to != null) {
                e.setRespawnLocation(to);
            }
        }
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
        // 人就在塔里、只挪了一小段（闪烁、末影珍珠落在高处）：不是旧位置，踩得到地就不管
        Location from = e.getFrom();
        if (near(from) && from.distanceSquared(e.getTo()) <= 32 * 32 && Math.abs(from.getY() - e.getTo().getY()) <= 12
                && standable(e.getTo(), true)) {
            return;
        }
        Location to = hall(e.getTo());
        if (to != null) {
            e.setTo(to);
            plugin.msg(e.getPlayer(), "&f这个位置已经不在了，送你到 1F 大厅");
        }
    }
}
