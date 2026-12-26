package pw.mc1800.sg.rpg;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import io.papermc.paper.event.entity.EntityPushedByEntityAttackEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 战斧「狂斩」：右键开启，几秒内攻击没有冷却间隔（gear.yml params.fury-seconds / fury-cooldown）。
 * 没有间隔 = 攻速拉满，而且同一只怪的受击无敌不挡这把斧子。只对怪有用：打玩家照平时的攻速折算伤害。
 */
final class AxeFury implements Listener {

    private static final NamespacedKey SPEED_KEY = new NamespacedKey("sgrpg", "axe_fury");
    /** 同一只怪两下之间最少隔几 tick（每秒最多 10 下），免得连点器一瞬间打空一只首领。 */
    private static final int MIN_GAP = 2;

    private static final class Fury {
        final String piece;
        final int until;
        final Map<UUID, Integer> hits = new HashMap<>();
        int lastPlayerHit;

        Fury(String piece, int until) {
            this.piece = piece;
            this.until = until;
        }
    }

    private final RpgPlugin plugin;
    private final Map<UUID, Fury> active = new HashMap<>();
    /** 什么时候能再开；下线不清，不然重进就能再用。 */
    private final Map<UUID, Long> ready = new HashMap<>();

    AxeFury(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    private int now() {
        return plugin.getServer().getCurrentTick();
    }

    private GearCatalog.Piece axe(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (GearItems.ownTier(it, p.getUniqueId()) <= 0) {
            return null;
        }
        GearCatalog.Piece piece = plugin.gear().pieces().get(GearItems.pieceId(it));
        return piece != null && piece.num("fury-seconds", 0) > 0 ? piece : null;
    }

    /** 正在狂斩、手里还拿着开技能的那种斧子。 */
    private Fury fury(Player p) {
        Fury f = active.get(p.getUniqueId());
        if (f == null || now() >= f.until) {
            return null;
        }
        GearCatalog.Piece piece = axe(p);
        return piece != null && piece.id().equals(f.piece) ? f : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        boolean block = e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (e.getHand() != EquipmentSlot.HAND || (!block && e.getAction() != Action.RIGHT_CLICK_AIR)) {
            return;
        }
        Player p = e.getPlayer();
        GearCatalog.Piece piece = axe(p);
        if (piece == null || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        boolean shield = p.getInventory().getItemInOffHand().getType() == Material.SHIELD;
        if (shield != p.isSneaking()) {
            return;   // 副手拿盾：右键是举盾，潜行右键才开；没拿盾：潜行右键留给削树皮
        }
        if (block && !p.isSneaking() && e.getClickedBlock() != null
                && Weapons.usable(e.getClickedBlock().getType()) && e.useInteractedBlock() != Event.Result.DENY) {
            return;
        }
        if (block) {
            e.setUseItemInHand(Event.Result.DENY);   // 别顺手把原木削了
        }
        if (!plugin.gear().weaponAbilityWorlds().contains(p.getWorld().getName())) {
            plugin.sendActionBar(p, "<red>这里不能用狂斩，主城和演武场里用不了");
            return;
        }
        if (fury(p) != null) {
            return;
        }
        long ms = System.currentTimeMillis();
        long left = ready.getOrDefault(p.getUniqueId(), 0L) - ms;
        if (left > 0) {
            plugin.sendActionBar(p, "<red>狂斩冷却中，还要 " + (left + 999) / 1000 + " 秒");
            return;
        }
        double seconds = piece.num("fury-seconds", 0);
        ready.put(p.getUniqueId(), ms + (long) (piece.num("fury-cooldown", 120) * 1000));
        active.put(p.getUniqueId(), new Fury(piece.id(), now() + (int) Math.round(seconds * 20)));
        speed(p, true);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.6f, 1.4f);
        p.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, p.getLocation().add(0, 1.6, 0), 8, 0.4, 0.3, 0.4);
        plugin.sendActionBar(p, "<gold>狂斩！<white>" + GearItems.fmt(seconds) + " 秒内攻击没有间隔");
    }

    private static void speed(Player p, boolean on) {
        AttributeInstance a = p.getAttribute(Attribute.ATTACK_SPEED);
        if (a == null || (a.getModifier(SPEED_KEY) != null) == on) {
            return;
        }
        if (on) {
            a.addTransientModifier(new AttributeModifier(SPEED_KEY, 1000, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
        } else {
            a.removeModifier(SPEED_KEY);
        }
    }

    /** 每 tick：时间到、换了东西就收回攻速；换回来还能接着用完剩下的时间。 */
    @EventHandler
    public void onTick(ServerTickEndEvent e) {
        if (active.isEmpty()) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Fury>> i = active.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<UUID, Fury> en = i.next();
            Player p = plugin.getServer().getPlayer(en.getKey());
            boolean over = p == null || p.isDead() || now() >= en.getValue().until
                    || !plugin.gear().weaponAbilityWorlds().contains(p.getWorld().getName());
            if (p != null) {
                speed(p, !over && fury(p) != null);
            }
            if (over) {
                i.remove();
                if (p != null && !p.isDead()) {
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.5f, 1.6f);
                }
            }
        }
    }

    /** 切走的那一刻就收回，不让别的武器蹭到。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        if (active.containsKey(e.getPlayer().getUniqueId())) {
            speed(e.getPlayer(), false);
        }
    }

    /** 打之前清掉这只怪的受击无敌，这一下才算数。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Fury f = active.isEmpty() ? null : fury(e.getPlayer());
        if (f == null || !e.willAttack() || !(e.getAttacked() instanceof LivingEntity le) || le instanceof Player) {
            return;
        }
        Integer last = f.hits.get(le.getUniqueId());
        if (last == null || now() - last >= MIN_GAP) {
            f.hits.put(le.getUniqueId(), now());
            le.setNoDamageTicks(0);
        }
    }

    /** 打玩家：离上一下多久，就按平时攻速蓄了多少力折算。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (active.isEmpty() || !(e.getEntity() instanceof Player) || !(e.getDamager() instanceof Player p)
                || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            return;
        }
        Fury f = fury(p);
        if (f == null) {
            return;
        }
        double speed = Math.max(0.1, axe(p).attackSpeed());
        double charge = f.lastPlayerHit == 0 ? 1 : Math.min(1, (now() - f.lastPlayerHit + 0.5) * speed / 20);
        f.lastPlayerHit = now();
        e.setDamage(e.getDamage() * (0.2 + charge * charge * 0.8));
    }

    /** 连着砍不把怪越推越远。 */
    @EventHandler(ignoreCancelled = true)
    public void onPush(EntityPushedByEntityAttackEvent e) {
        if (!active.isEmpty() && e.getPushedBy() instanceof Player p && !(e.getEntity() instanceof Player) && fury(p) != null) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        active.remove(e.getPlayer().getUniqueId());
        speed(e.getPlayer(), false);
        long ms = System.currentTimeMillis();
        ready.values().removeIf(t -> t <= ms);
    }
}
