package pw.mc1800.sg.choujiang;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 走路粒子和进服烟花。都只是画面，不放真的烟花火箭，伤不到人。 */
final class Looks {

    private final ChoujiangPlugin plugin;
    private final Map<UUID, Location> last = new HashMap<>();

    Looks(ChoujiangPlugin plugin) {
        this.plugin = plugin;
    }

    void tick() {
        List<String> off = plugin.getConfig().getStringList("trail-off-worlds");
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            String id = plugin.book().trail(p.getUniqueId());
            Prize t = id.isEmpty() ? null : plugin.pool().prizes().get(id);
            if (t == null || t.particle() == null) {
                continue;
            }
            Location now = p.getLocation();
            Location was = last.put(p.getUniqueId(), now);
            if (was == null || !was.getWorld().equals(now.getWorld()) || was.distanceSquared(now) < 0.01
                    || hidden(p) || off.contains(now.getWorld().getName())) {
                continue;
            }
            now.getWorld().spawnParticle(t.particle(), now.clone().add(0, 0.15, 0), 2, 0.2, 0.05, 0.2, 0.01);
        }
    }

    void forget(Player p) {
        last.remove(p.getUniqueId());
    }

    void welcome(Player p) {
        if (hidden(p)) {
            return;
        }
        Location l = p.getLocation().add(0, 3, 0);
        l.getWorld().spawnParticle(Particle.FIREWORK, l, 80, 0.1, 0.1, 0.1, 0.18);
        l.getWorld().spawnParticle(Particle.END_ROD, l, 25, 0.1, 0.1, 0.1, 0.1);
        l.getWorld().playSound(l, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.8f, 1);
    }

    private static boolean hidden(Player p) {
        return p.getGameMode() == GameMode.SPECTATOR || p.isSneaking() || p.isDead() || p.hasPotionEffect(PotionEffectType.INVISIBILITY) || p.hasMetadata("vanished");
    }
}
