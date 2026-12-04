package pw.mc1800.sg.rpg;

import dev.aurelium.auraskills.api.AuraSkillsApi;
import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.api.user.SkillsUser;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/** 区域门槛：不满足条件（军衔 或 战斗等级，满足一个即可）的玩家走进区域会被推回去。 */
final class ZoneGate implements Listener {

    record Zone(String id, String world, double x1, double y1, double z1, double x2, double y2, double z2,
                int minRank, int minFighting, double backX, double backY, double backZ, float backYaw, String message) {
        boolean contains(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(world)
                    && l.getX() >= x1 && l.getX() <= x2 && l.getY() >= y1 && l.getY() <= y2
                    && l.getZ() >= z1 && l.getZ() <= z2;
        }
    }

    private final RpgPlugin plugin;
    private List<Zone> zones = List.of();
    private final Map<UUID, Long> lastMessage = new HashMap<>();

    ZoneGate(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    void load(ConfigurationSection sec, Logger log) {
        List<Zone> list = new ArrayList<>();
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection z = sec.getConfigurationSection(id);
                if (z == null || !z.getBoolean("enabled", true)) {
                    continue;
                }
                List<Double> a = z.getDoubleList("min");
                List<Double> b = z.getDoubleList("max");
                List<Double> back = z.getDoubleList("push-back");
                if (a.size() != 3 || b.size() != 3 || back.size() < 3) {
                    log.warning("zones." + id + " 的 min/max/push-back 要写 3 个数字，已跳过");
                    continue;
                }
                list.add(new Zone(id, z.getString("world", "shuaguai"),
                        Math.min(a.get(0), b.get(0)), Math.min(a.get(1), b.get(1)), Math.min(a.get(2), b.get(2)),
                        Math.max(a.get(0), b.get(0)), Math.max(a.get(1), b.get(1)), Math.max(a.get(2), b.get(2)),
                        z.getInt("require.rank", 0), z.getInt("require.fighting", 0),
                        back.get(0), back.get(1), back.get(2), back.size() > 3 ? back.get(3).floatValue() : 0f,
                        z.getString("message", "")));
            }
        }
        zones = List.copyOf(list);
    }

    int size() {
        return zones.size();
    }

    private boolean allowed(Player p, Zone z) {
        if (p.hasPermission("sg.rpg.bypass")) {
            return true;
        }
        if (z.minRank() > 0 && plugin.rankLevel(p) >= z.minRank()) {
            return true;
        }
        if (z.minFighting() > 0) {
            SkillsUser u = AuraSkillsApi.get().getUser(p.getUniqueId());
            if (u != null && u.isLoaded() && u.getSkillLevel(Skills.FIGHTING) >= z.minFighting()) {
                return true;
            }
        }
        return z.minRank() <= 0 && z.minFighting() <= 0;
    }

    private Zone blocking(Player p, Location to) {
        for (Zone z : zones) {
            if (z.contains(to) && !allowed(p, z)) {
                return z;
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo();
        Location from = e.getFrom();
        if (to.getBlockX() == from.getBlockX() && to.getBlockY() == from.getBlockY() && to.getBlockZ() == from.getBlockZ()) {
            return;
        }
        Zone z = blocking(e.getPlayer(), to);
        if (z == null) {
            return;
        }
        World w = Bukkit.getWorld(z.world());
        if (w != null) {
            e.setTo(new Location(w, z.backX(), z.backY(), z.backZ(), z.backYaw(), 0f));
        } else {
            e.setCancelled(true);
        }
        tell(e.getPlayer(), z);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Zone z = blocking(e.getPlayer(), e.getTo());
        if (z != null) {
            e.setCancelled(true);
            tell(e.getPlayer(), z);
        }
    }

    private void tell(Player p, Zone z) {
        long now = System.currentTimeMillis();
        Long last = lastMessage.get(p.getUniqueId());
        if (last != null && now - last < 3000) {
            return;
        }
        lastMessage.put(p.getUniqueId(), now);
        plugin.send(p, z.message());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastMessage.remove(e.getPlayer().getUniqueId());
    }
}
