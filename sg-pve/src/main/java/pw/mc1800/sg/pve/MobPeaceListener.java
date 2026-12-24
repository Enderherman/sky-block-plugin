package pw.mc1800.sg.pve;

import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.projectiles.ProjectileSource;

/** 刷怪世界里怪物之间不互相伤害、不互相仇恨（女巫药水误伤守护者等）。玩家和玩家的宠物不受影响。 */
final class MobPeaceListener implements Listener {
    private final PvePlugin plugin;
    MobPeaceListener(PvePlugin plugin) { this.plugin = plugin; }

    private boolean on() { return plugin.getConfig().getBoolean("mob-peace", true); }

    /** 怪物 = 非玩家的生物，且不是玩家驯服的宠物 */
    static boolean isMob(Entity e) {
        if (!(e instanceof LivingEntity) || e instanceof Player) return false;
        return !(e instanceof Tameable t && t.getOwner() instanceof Player);
    }

    static Entity source(Entity damager) {
        if (damager instanceof Projectile p) {
            ProjectileSource s = p.getShooter();
            return s instanceof Entity e ? e : null;
        }
        if (damager instanceof AreaEffectCloud c) {
            ProjectileSource s = c.getSource();
            return s instanceof Entity e ? e : null;
        }
        return damager;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!on() || !plugin.inWorld(e.getEntity().getLocation())) return;
        Entity src = source(e.getDamager());
        if (src != null && isMob(src) && isMob(e.getEntity()) && src != e.getEntity()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        if (!on() || !plugin.inWorld(e.getEntity().getLocation())) return;
        ProjectileSource s = e.getPotion().getShooter();
        if (!(s instanceof Entity src) || !isMob(src)) return;
        for (LivingEntity le : e.getAffectedEntities()) if (isMob(le)) e.setIntensity(le, 0);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCloud(AreaEffectCloudApplyEvent e) {
        if (!on() || !plugin.inWorld(e.getEntity().getLocation())) return;
        ProjectileSource s = e.getEntity().getSource();
        if (!(s instanceof Entity src) || !isMob(src)) return;
        e.getAffectedEntities().removeIf(MobPeaceListener::isMob);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (!on() || e.getTarget() == null || !plugin.inWorld(e.getEntity().getLocation())) return;
        if (isMob(e.getEntity()) && isMob(e.getTarget())) e.setCancelled(true);
    }
}
