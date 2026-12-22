package pw.mc1800.sg.abyss;

import org.bukkit.Location;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.projectiles.ProjectileSource;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** 塔里的规则：伤害、死亡、传送、指令、保护。 */
final class AbyssListener implements Listener {

    private static final Map<UUID, Long> PVP = new HashMap<>();

    private final AbyssPlugin plugin;

    AbyssListener(AbyssPlugin plugin) {
        this.plugin = plugin;
    }

    static boolean recentPvp(Player p) {
        return System.currentTimeMillis() - PVP.getOrDefault(p.getUniqueId(), 0L) < 10_000;
    }

    private Run run(Entity p) {
        return plugin.runs().get(p.getUniqueId());
    }

    private boolean here(Entity e) {
        return e.getWorld().equals(plugin.world());
    }

    private Run owner(Entity foe) {
        for (Run r : plugin.runs().values()) {
            if (r.foe(foe) != null) {
                return r;
            }
        }
        return null;
    }

    private static Entity source(Entity damager) {
        if (damager instanceof Projectile pr) {
            ProjectileSource s = pr.getShooter();
            return s instanceof Entity en ? en : null;
        }
        return damager;
    }

    // ---------- 伤害 ----------

    /** 先定怪的攻击力（箭、火球、近战都一样），后面护甲、装备、技能照常减伤。 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFoeAttack(EntityDamageByEntityEvent e) {
        if (!here(e.getEntity())) {
            return;
        }
        Entity src = source(e.getDamager());
        if (e.getEntity() instanceof Player p) {
            Run r = run(p);
            Run.Foe f = r == null || src == null ? null : r.foe(src);
            if (f != null) {
                e.setDamage(r.skillDamage > 0 ? r.skillDamage : f.damage);
            }
        } else if (e.getEntity().getScoreboardTags().contains(AbyssPlugin.TAG) && !(src instanceof Player)) {
            e.setCancelled(true);   // 怪不互相伤害
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!here(e.getEntity())) {
            return;
        }
        if (e.getEntity() instanceof Player p) {
            Run r = run(p);
            if (r == null) {
                return;
            }
            if (e.getCause() == EntityDamageEvent.DamageCause.FALL || r.state() != Run.State.FIGHT) {
                e.setCancelled(true);
                return;
            }
            int cut = r.value(Bless.JIANJIA);
            if (cut > 0) {
                e.setDamage(e.getDamage() * (1 - cut / 100.0));
            }
            if (e.getFinalDamage() >= p.getHealth()) {
                // 不走真正的死亡：不掉落、不消耗图腾、不影响 /back
                e.setCancelled(true);
                plugin.getServer().getScheduler().runTask(plugin, () -> plugin.finish(r, AbyssPlugin.End.DEATH));
                r.down();
            }
            return;
        }
        Run r = owner(e.getEntity());
        if (r == null) {
            return;
        }
        Run.Foe f = r.foe(e.getEntity());
        double real = e.getDamage();
        if (e instanceof EntityDamageByEntityEvent by && source(by.getDamager()) == r.player) {
            real = r.onHit(f, real, e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK);
        }
        e.setDamage(real / f.scale);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterDamage(EntityDamageByEntityEvent e) {
        Entity src = source(e.getDamager());
        if (e.getEntity() instanceof Player p && src instanceof Player k && p != k) {
            PVP.put(p.getUniqueId(), System.currentTimeMillis());
            PVP.put(k.getUniqueId(), System.currentTimeMillis());
            return;
        }
        if (!here(e.getEntity()) || src == null) {
            return;
        }
        if (src instanceof Player p) {
            Run r = run(p);
            Run.Foe f = r == null ? null : r.foe(e.getEntity());
            if (f != null) {
                r.lifesteal(Math.min(e.getFinalDamage(), f.mob.getHealth()) * f.scale);
            }
        } else if (e.getEntity() instanceof Player p && run(p) != null) {
            Run r = run(p);
            Run.Foe f = r.foe(src);
            if (f != null) {
                r.thorns(f);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFoeDeath(EntityDeathEvent e) {
        if (here(e.getEntity()) && !(e.getEntity() instanceof Player)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            Run r = owner(e.getEntity());
            if (r != null) {
                r.onFoeDeath(e.getEntity());
            }
        }
    }

    /** 正常不会走到这里（/kill 之类）。 */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Run r = run(e.getEntity());
        if (r != null) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);
            plugin.finish(r, AbyssPlugin.End.DEATH);
        }
    }

    // ---------- 进出 ----------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Run r = run(e.getPlayer());
        if (r != null) {
            plugin.finish(r, AbyssPlugin.End.QUIT);
        }
        PVP.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.onJoin(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        Run r = run(e.getPlayer());
        if (r == null || r.moving || r.room() < 0 || !here(e.getPlayer())) {
            return;
        }
        Location to = e.getTo();
        if (!r.contains(to)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Text.c(Text.TAG + "塔里不能传送，先 &e/shenyuan likai"));
        }
    }

    /** 被别的插件硬拉走，就当离开。 */
    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Run r = run(e.getPlayer());
        if (r != null && e.getFrom().equals(plugin.world())) {
            plugin.finish(r, AbyssPlugin.End.LEAVE);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (run(p) == null || p.hasPermission("sg.abyss.admin")) {
            return;
        }
        String c = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        List<String> ok = plugin.getConfig().getStringList("allowed-commands");
        if (!ok.contains(c)) {
            e.setCancelled(true);
            p.sendMessage(Text.c(Text.TAG + "塔里用不了这个指令，先 &e/shenyuan likai"));
        }
    }

    // ---------- 界面 ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder h = e.getInventory().getHolder(false);
        if (!(e.getWhoClicked() instanceof Player p) || !(h instanceof Menus.Home || h instanceof Menus.Choose)) {
            return;
        }
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) {
            return;
        }
        int s = e.getSlot();
        if (h instanceof Menus.Choose c) {
            for (int i = 0; i < Menus.PICK.length; i++) {
                if (s == Menus.PICK[i] && run(p) == c.run && c.run.offer() == c.offer) {
                    c.run.pick(i);
                }
            }
            return;
        }
        if (s == Menus.CLOSE) {
            p.closeInventory();
        } else if (s == Menus.BACK && run(p) == null) {
            p.closeInventory();
            p.performCommand("caidan");
        } else if (s == Menus.START) {
            p.closeInventory();
            p.performCommand(run(p) == null ? "shenyuan start" : "shenyuan likai");
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getInventory().getHolder(false);
        if (h instanceof Menus.Home || h instanceof Menus.Choose) {
            e.setCancelled(true);
        }
    }

    // ---------- 保护 ----------

    private void protect(Player p, Cancellable e) {
        if (here(p) && (run(p) != null || !p.hasPermission("sg.abyss.admin"))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        protect(e.getPlayer(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        protect(e.getPlayer(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        protect(e.getPlayer(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        protect(e.getPlayer(), e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent e) {
        if (e.getPlayer() != null) {
            protect(e.getPlayer(), e);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingPlaceEvent e) {
        if (e.getPlayer() != null) {
            protect(e.getPlayer(), e);
        }
    }

    /** 换层时房间就不要了，扔下的东西会丢，所以不让扔。 */
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        protect(e.getPlayer(), e);
    }

    /** 铁砧、熔炉这些只是摆设。 */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && here(e.getPlayer()) && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable()) {
            e.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (here(e.getEntity()) && !plugin.spawning
                && e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.COMMAND) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTransform(EntityTransformEvent e) {
        if (here(e.getEntity())) {
            e.setCancelled(true);   // 岩浆怪不分裂，行尸不变溺尸
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (here(e.getEntity()) && e.getEntity() instanceof AbstractArrow a && !(a.getShooter() instanceof Player)) {
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (e.getBlock().getWorld().equals(plugin.world())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (here(e.getEntity())) {
            e.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent e) {
        if (here(e.getEntity())) {
            e.setCancelled(true);   // 冰虱不钻墙
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && run(p) != null) {
            e.setCancelled(true);
        }
    }

    /** 房间由生成器现算，不存盘。 */
    @EventHandler
    public void onUnload(ChunkUnloadEvent e) {
        if (e.getWorld().equals(plugin.world())) {
            e.setSaveChunk(false);
        }
    }
}
