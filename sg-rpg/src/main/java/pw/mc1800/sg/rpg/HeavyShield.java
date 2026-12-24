package pw.mc1800.sg.rpg;

import io.papermc.paper.event.player.PlayerShieldDisableEvent;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 玄铁重盾：不会坏，但连续挡 params.block-limit 下会破防，params.broken-seconds 秒不能举盾。
 * params.block-reset 秒没挨打就重新数；首领重击一下算 params.heavy-weight 下。
 */
final class HeavyShield implements Listener {

    /** 首领放技能打人的那一刻，SG-Abyss 会给首领挂上这个标签，打完就摘。 */
    static final String HEAVY_TAG = "sg_heavy";

    private static final class Guard {
        int hits;
        long lastHit;
        /** 已经破防，等下一 tick 放下盾。 */
        boolean broken;
    }

    private final RpgPlugin plugin;
    private final Map<UUID, Guard> guards = new HashMap<>();

    HeavyShield(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    /** 正在举着的是不是自己的重盾，是就返回它的配置。 */
    private GearCatalog.Piece raised(Player p) {
        ItemStack it = p.getActiveItem();
        if (!GearItems.isGear(it) || !GearItems.ownedBy(it, p.getUniqueId())) {
            return null;
        }
        GearCatalog.Piece piece = plugin.gear().pieces().get(GearItems.pieceId(it));
        return piece != null && piece.num("block-limit", 0) > 0 ? piece : null;
    }

    @SuppressWarnings("deprecation")   // 被盾挡掉多少只有 DamageModifier 能读到
    private static boolean blocked(EntityDamageEvent e) {
        return e.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING)
                && e.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        Guard g = guards.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        GearCatalog.Piece piece = blocked(e) ? raised(p) : null;
        if (piece == null) {
            if (g != null) {
                g.lastHit = now;   // 放下盾挨打也算挨打，不能靠抖盾清次数
            }
            return;
        }
        if (g == null) {
            g = new Guard();
            guards.put(p.getUniqueId(), g);
        }
        if (g.broken) {
            return;
        }
        if (now - g.lastHit > piece.num("block-reset", 3) * 1000) {
            g.hits = 0;
        }
        g.lastHit = now;
        g.hits += heavy(e) ? (int) piece.num("heavy-weight", 2) : 1;
        int limit = (int) piece.num("block-limit", 7);
        if (g.hits < limit) {
            plugin.sendActionBar(p, (g.hits >= limit - 2 ? "<red>" : "<yellow>") + piece.name() + " " + g.hits + "/" + limit);
            return;
        }
        g.broken = true;
        ItemStack shield = p.getActiveItem();
        // 这一下还是挡住的，等它结算完再放下盾
        plugin.getServer().getScheduler().runTask(plugin, () -> crack(p, shield, piece));
    }

    /** 原版里挡一下斧头就 5 秒举不起盾，拿斧头的怪很多；重盾对怪只按次数破防，玩家之间照原版。 */
    @EventHandler(ignoreCancelled = true)
    public void onDisable(PlayerShieldDisableEvent e) {
        if (!(e.getDamager() instanceof Player) && raised(e.getPlayer()) != null) {
            e.setCancelled(true);
        }
    }

    private static boolean heavy(EntityDamageByEntityEvent e) {
        return !(e.getDamager() instanceof Projectile) && e.getDamager() instanceof LivingEntity le
                && le.getScoreboardTags().contains(HEAVY_TAG);
    }

    private void crack(Player p, ItemStack shield, GearCatalog.Piece piece) {
        guards.remove(p.getUniqueId());
        if (!p.isOnline()) {
            return;
        }
        int seconds = (int) piece.num("broken-seconds", 5);
        p.setCooldown(shield, seconds * 20);   // 冷却按盾牌这一类算，换一面盾也举不起来
        p.clearActiveItem();
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 0.8f);
        plugin.sendActionBar(p, "<red>破防！" + seconds + " 秒内不能举盾");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        guards.remove(e.getPlayer().getUniqueId());
    }
}
