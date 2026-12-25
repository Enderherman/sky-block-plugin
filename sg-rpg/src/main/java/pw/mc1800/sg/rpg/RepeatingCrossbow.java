package pw.mc1800.sg.rpg;

import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityKnockbackEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** 诸葛连弩（params.burst-shots）：上一次弦，自动连射好几支箭；射完才能再上弦。 */
final class RepeatingCrossbow implements Listener {

    /** 连射的箭：0 = 第一支，1 = 后面补的。 */
    private static final NamespacedKey BURST = new NamespacedKey("sgrpg", "burst_arrow");
    /** 原版弩射箭的初速。 */
    private static final double ARROW_SPEED = 3.15;

    private final RpgPlugin plugin;
    private final Set<UUID> firing = new HashSet<>();
    /** 正被补射的箭打中的怪：这一下不击退，不然怪会被一直顶着走不过来。 */
    private UUID steady;
    private int steadyTick;

    RepeatingCrossbow(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    /** 这只手上是不是自己的连弩。 */
    private GearCatalog.Piece held(Player p, EquipmentSlot hand) {
        ItemStack it = p.getInventory().getItem(hand);
        if (!GearItems.isGear(it) || !GearItems.ownedBy(it, p.getUniqueId())) {
            return null;
        }
        GearCatalog.Piece piece = plugin.gear().pieces().get(GearItems.pieceId(it));
        return piece != null && piece.num("burst-shots", 0) > 1 ? piece : null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getProjectile() instanceof AbstractArrow first)) {
            return;
        }
        GearCatalog.Piece piece = held(p, e.getHand());
        if (piece == null) {
            return;
        }
        mark(first, 0);
        if (!firing.add(p.getUniqueId())) {
            return;   // 多重射击一次射 3 支，只连射一轮
        }
        int left = (int) piece.num("burst-shots", 0) - 1;
        int gap = Math.max(1, (int) piece.num("burst-interval", 3));
        ItemStack bow = p.getInventory().getItem(e.getHand());
        p.setCooldown(bow, left * gap);   // 射完才能再上弦
        int pierce = bow.getEnchantmentLevel(Enchantment.PIERCING);
        new Volley(p, e.getHand(), piece.id(), left, pierce).runTaskTimer(plugin, gap, gap);
    }

    private static void mark(Entity arrow, int kind) {
        arrow.getPersistentDataContainer().set(BURST, PersistentDataType.INTEGER, kind);
    }

    private static Integer kind(Entity arrow) {
        return arrow.getPersistentDataContainer().get(BURST, PersistentDataType.INTEGER);
    }

    private final class Volley extends BukkitRunnable {
        private final Player p;
        private final EquipmentSlot hand;
        private final String pieceId;
        private final int pierce;
        private int left;

        Volley(Player p, EquipmentSlot hand, String pieceId, int left, int pierce) {
            this.p = p;
            this.hand = hand;
            this.pieceId = pieceId;
            this.left = left;
            this.pierce = pierce;
        }

        @Override
        public void run() {
            GearCatalog.Piece piece = p.isOnline() && !p.isDead() ? held(p, hand) : null;
            if (left-- <= 0 || piece == null || !piece.id().equals(pieceId)) {   // 换了手上的东西就停
                firing.remove(p.getUniqueId());
                cancel();
                return;
            }
            Arrow a = p.launchProjectile(Arrow.class, p.getEyeLocation().getDirection().multiply(ARROW_SPEED));
            a.setCritical(true);
            a.setPierceLevel(pierce);
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            GearListener.markArrow(a, piece.tier(), pieceId, p.getInventory().getItem(hand));
            mark(a, 1);
            p.getWorld().playSound(p.getLocation(), Sound.ITEM_CROSSBOW_SHOOT, 0.7f, 1.4f);
        }
    }

    /** 连射的箭间隔比怪的受伤无敌时间短，打怪时先清掉，不然后面几支都白射。打玩家照原版。 */
    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent e) {
        if (e.getHitEntity() instanceof LivingEntity le && !(le instanceof Player) && kind(e.getEntity()) != null) {
            le.setNoDamageTicks(0);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Integer k = kind(e.getDamager());
        steady = k != null && k == 1 && !(e.getEntity() instanceof Player) ? e.getEntity().getUniqueId() : null;
        steadyTick = plugin.getServer().getCurrentTick();
    }

    @EventHandler(ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent e) {
        if (e.getEntity().getUniqueId().equals(steady) && steadyTick == plugin.getServer().getCurrentTick()) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        firing.remove(e.getPlayer().getUniqueId());
    }
}
