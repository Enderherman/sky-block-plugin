package pw.mc1800.sg.abyss;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Bukkit;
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
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.inventory.ClickType;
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
import org.bukkit.projectiles.ProjectileSource;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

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
        return plugin.run(p);
    }

    private Member member(Entity p) {
        Run r = run(p);
        return r == null ? null : r.member(p);
    }

    private boolean here(Entity e) {
        return e.getWorld().equals(plugin.world());
    }

    private Run owner(Entity foe) {
        for (Run r : plugin.active()) {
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
        Entity src = e instanceof EntityDamageByEntityEvent by ? source(by.getDamager()) : null;
        if (e.getEntity() instanceof Player p) {
            Run r = run(p);
            if (r == null) {
                return;
            }
            Member m = r.member(p);
            // 队友之间不掉血
            if (m.down || e.getCause() == EntityDamageEvent.DamageCause.FALL || r.state() != Run.State.FIGHT || src instanceof Player) {
                e.setCancelled(true);
                return;
            }
            double d = m.onHurt(src == null ? null : r.foe(src), e.getDamage());
            if (d < 0) {
                e.setCancelled(true);
                return;
            }
            e.setDamage(d);
            if (e.getFinalDamage() >= p.getHealth()) {
                // 不走真正的死亡：不掉落、不影响 /back
                if (guarded(e)) {
                    return;
                }
                boolean saved = m.survive();
                if (!saved && m.totems < plugin.totemLimit() && totem(p, e.getCause())) {
                    return;   // 不拦，交给原版：消耗手里的图腾，见 onResurrect
                }
                e.setCancelled(true);
                if (!saved && r.down(m)) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> plugin.wipe(r));
                }
            }
            return;
        }
        Run r = owner(e.getEntity());
        if (r == null) {
            return;
        }
        Run.Foe f = r.foe(e.getEntity());
        double real = e.getDamage();
        Member by = src instanceof Player ? r.member(src) : null;
        if (by != null) {
            r.hit(f, by);
            real = by.onHit(f, real, e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK);
        }
        e.setDamage(real * f.armor() / f.scale);
    }

    /** 手里有没有能用的不死图腾。虚空和 /kill 原版也不吃图腾。 */
    private static boolean totem(Player p, EntityDamageEvent.DamageCause cause) {
        return cause != EntityDamageEvent.DamageCause.VOID && cause != EntityDamageEvent.DamageCause.KILL
                && (p.getInventory().getItemInMainHand().hasData(DataComponentTypes.DEATH_PROTECTION)
                || p.getInventory().getItemInOffHand().hasData(DataComponentTypes.DEATH_PROTECTION));
    }

    /** 图腾救回来只有 1 点血，和塔里别的复活一样给 1.5 秒不受伤。没图腾时这个事件是取消状态，不会进来。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResurrect(EntityResurrectEvent e) {
        Member m = member(e.getEntity());
        if (m == null) {
            return;
        }
        m.totems++;
        int left = plugin.totemLimit() - m.totems;
        m.say("&6不死图腾&f保住了你！" + (left > 0 ? "这一局还能用 &e" + left + " &f个" : "&c这一局的图腾次数用完了"));
        plugin.getServer().getScheduler().runTask(plugin, () -> m.player.setNoDamageTicks(30));
    }

    /** 圣光四件套的圣佑排在塔里的复活和倒下前面。SG-RPG 主类实现了 Predicate，这样不用写依赖（写了会成环，见 plugin.yml）。 */
    @SuppressWarnings("unchecked")
    private static boolean guarded(EntityDamageEvent e) {
        return Bukkit.getPluginManager().getPlugin("SG-RPG") instanceof Predicate<?> rpg
                && ((Predicate<EntityDamageEvent>) rpg).test(e);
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
        if (src instanceof Player) {
            Member m = member(src);
            Run.Foe f = m == null ? null : m.run.foe(e.getEntity());
            if (f != null) {
                m.lifesteal(Math.min(e.getFinalDamage(), f.mob.getHealth()) * f.scale);
            }
        } else if (e.getEntity() instanceof Player p) {
            Member m = member(p);
            Run.Foe f = m == null ? null : m.run.foe(src);
            if (f != null) {
                m.afterHurt(f);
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
        Member m = member(e.getEntity());
        if (m != null) {
            e.setKeepInventory(true);
            e.getDrops().clear();
            e.setKeepLevel(true);
            e.setDroppedExp(0);
            plugin.leave(m, AbyssPlugin.End.DEATH);
        }
    }

    // ---------- 进出 ----------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        Member m = member(e.getPlayer());
        if (m != null) {
            plugin.leave(m, AbyssPlugin.End.QUIT);
        }
        plugin.parties().quit(e.getPlayer());
        Menus.forget(e.getPlayer().getUniqueId());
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
        Member m = member(e.getPlayer());
        if (m != null && e.getFrom().equals(plugin.world())) {
            plugin.leave(m, AbyssPlugin.End.LEAVE);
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
        if (!(e.getInventory().getHolder(false) instanceof Menus.Page g)) {
            return;
        }
        e.setCancelled(true);
        Runnable r = e.getClickedInventory() == e.getInventory() ? g.clicks.get(e.getSlot()) : null;
        if (r != null && e.getClick() != ClickType.DOUBLE_CLICK) {
            // 下一 tick 再做：点击事件里直接开关界面会出问题
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (e.getWhoClicked().getOpenInventory().getTopInventory() == e.getInventory()) {
                    r.run();
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof Menus.Page) {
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
            Member m = member(e.getPlayer());
            if (m != null && !m.run.type().fight() && m.current != null) {
                Menus.choice(m);   // 右键宝箱、柜台、营火、祭坛重新打开选择
            }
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
