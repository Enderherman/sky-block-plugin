package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 兑换武器的特效：重锤右键腾空、三叉戟命中落雷，以及扔出去的三叉戟保证回到主人手里。 */
final class Weapons implements Listener {

    /** 扔出去的三叉戟：谁扔的、哪件东西、什么时候扔的。 */
    private record Flight(UUID owner, ItemStack item, Trident entity, long since) {
    }

    private static final long LEAP_SAFE_MS = 6000;

    private final RpgPlugin plugin;
    private final File pendingFile;
    private final Map<UUID, Flight> flights = new HashMap<>();
    /** 还没还给玩家的三叉戟（下线时背包放不下等），存盘。 */
    private final Map<UUID, List<ItemStack>> pending = new HashMap<>();
    private final Map<UUID, Long> leapReady = new HashMap<>();
    private final Map<UUID, Long> leapSafe = new HashMap<>();
    private final Map<UUID, Long> leapPush = new HashMap<>();
    private final Map<UUID, Long> thunderReady = new HashMap<>();
    /** 正在结算落雷伤害：这段时间的伤害不再吃武器增伤。 */
    private boolean thundering;

    Weapons(RpgPlugin plugin) {
        this.plugin = plugin;
        this.pendingFile = new File(plugin.getDataFolder(), "weapons-pending.yml");
        load();
    }

    boolean thundering() {
        return thundering;
    }

    /** 刚按了腾空：这次速度变化不能被「不会被怪击飞」取消。 */
    boolean leaping(Player p) {
        Long t = leapPush.get(p.getUniqueId());
        return t != null && t > System.currentTimeMillis();
    }

    private GearCatalog.Piece own(Player p, ItemStack it) {
        return GearItems.isGear(it) && GearItems.ownedBy(it, p.getUniqueId())
                ? plugin.gear().pieces().get(GearItems.pieceId(it)) : null;
    }

    private boolean abilityWorld(Entity e) {
        return plugin.gear().weaponAbilityWorlds().contains(e.getWorld().getName());
    }

    /** 落雷打谁：敌对生物，或 MythicMobs 的怪；不打玩家、村民、动物。 */
    private static boolean hostile(Entity e) {
        return e instanceof LivingEntity && !(e instanceof Player)
                && (e instanceof Enemy || MythicBukkit.inst().getMobManager().isMythicMob(e));
    }

    // ---------- 重锤：腾空 ----------

    @EventHandler(priority = EventPriority.HIGH)
    public void onLeap(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND
                || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        GearCatalog.Piece piece = own(p, hand);
        if (piece == null || piece.num("leap-velocity", 0) <= 0 || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        // 右键门、箱子、按钮：照常用方块
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && !p.isSneaking() && e.getClickedBlock() != null
                && usable(e.getClickedBlock().getType()) && e.useInteractedBlock() != Event.Result.DENY) {
            return;
        }
        if (!abilityWorld(p)) {
            plugin.sendActionBar(p, "<red>这里不能腾空，主城和演武场里用不了");
            return;
        }
        long now = System.currentTimeMillis();
        Long ready = leapReady.get(p.getUniqueId());
        if (ready != null && ready > now) {
            plugin.sendActionBar(p, "<red>腾空冷却中，还要 " + ((ready - now + 999) / 1000) + " 秒");
            return;
        }
        if (!standing(p) || p.isInsideVehicle() || p.isGliding() || p.isInWater()) {
            plugin.sendActionBar(p, "<red>站在地上才能腾空");
            return;
        }
        leapReady.put(p.getUniqueId(), now + (long) (piece.num("leap-cooldown", 8) * 1000));
        leapSafe.put(p.getUniqueId(), now + LEAP_SAFE_MS);
        leapPush.put(p.getUniqueId(), now + 250);
        p.setVelocity(new Vector(0, piece.num("leap-velocity", 0), 0));
        p.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, p.getLocation(), 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 1f);
    }

    /** 右键真有反应的方块。楼梯、栅栏在 Bukkit 里也算 interactable，但对着它们右键什么都不会发生。 */
    private static boolean usable(Material m) {
        return m.isInteractable() && !Tag.STAIRS.isTagged(m) && !Tag.FENCES.isTagged(m);
    }

    /** 站在地上：刚被怪打过时服务端会短暂以为人在空中，所以脚下半格内有方块也算。 */
    private static boolean standing(Player p) {
        return ((Entity) p).isOnGround() || p.getWorld().hasCollisionsIn(p.getBoundingBox().shift(0, -0.5, 0));
    }

    /** 腾空后的那次落地不摔伤（只免一次，6 秒内）。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && e.getEntity() instanceof Player p) {
            Long t = leapSafe.remove(p.getUniqueId());
            if (t != null && t > System.currentTimeMillis()) {
                e.setCancelled(true);
            }
        }
    }

    // ---------- 三叉戟：落雷 ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Trident t) || !(t.getShooter() instanceof Player p)
                || !hostile(e.getEntity()) || !abilityWorld(e.getEntity())) {
            return;
        }
        GearCatalog.Piece piece = plugin.gear().pieces().get(
                t.getPersistentDataContainer().getOrDefault(GearItems.PIECE, PersistentDataType.STRING, ""));
        double dmg = piece == null ? 0 : piece.num("thunder-damage", 0);
        long now = System.currentTimeMillis();
        if (dmg <= 0 || thunderReady.getOrDefault(p.getUniqueId(), 0L) > now) {
            return;
        }
        thunderReady.put(p.getUniqueId(), now + (long) (piece.num("thunder-cooldown", 4) * 1000));
        Location at = e.getEntity().getLocation();
        double r = piece.num("thunder-radius", 4);
        GearCatalog.Tier tier = plugin.gear().tier(piece.tier());
        double scale = tier == null ? 1 : tier.worldBossScale();
        // 等这一下的伤害先结算完
        plugin.getServer().getScheduler().runTask(plugin, () -> thunder(p, at, r, dmg, scale));
    }

    private void thunder(Player p, Location at, double r, double dmg, double bossScale) {
        if (!p.isOnline()) {
            return;
        }
        at.getWorld().strikeLightningEffect(at);   // 只有特效，不点火、不劈东西
        thundering = true;
        try {
            for (Entity n : at.getWorld().getNearbyEntities(at, r, r, r)) {
                if (hostile(n) && n instanceof LivingEntity le && le.isValid() && !le.isDead()
                        && le.getLocation().distanceSquared(at) <= r * r) {
                    int before = le.getNoDamageTicks();
                    le.setNoDamageTicks(0);   // 不被刚才那一下的无敌时间吃掉
                    le.damage(plugin.gearListener().isWorldBoss(le) ? dmg * bossScale : dmg, p);
                    if (!le.isDead()) {
                        le.setNoDamageTicks(Math.max(before, le.getNoDamageTicks()));
                    }
                }
            }
        } finally {
            thundering = false;
        }
    }

    // ---------- 三叉戟：扔出去一定还 ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrow(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof Trident t) || !(t.getShooter() instanceof Player p)) {
            return;
        }
        ItemStack it = t.getItemStack();
        if (!GearItems.isGear(it)) {
            return;
        }
        // 别人的三叉戟没有加成，也没有落雷
        if (GearItems.ownedBy(it, p.getUniqueId())) {
            t.getPersistentDataContainer().set(GearItems.ARROW_TIER, PersistentDataType.INTEGER, GearItems.tier(it));
            t.getPersistentDataContainer().set(GearItems.PIECE, PersistentDataType.STRING, GearItems.pieceId(it));
        }
        if (p.getGameMode() != GameMode.CREATIVE) {
            t.setPersistent(false);   // 飞丢了会还给主人，所以不随区块存盘，不然会多出一把
            flights.put(t.getUniqueId(), new Flight(p.getUniqueId(), it.clone(), t, System.currentTimeMillis()));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(PlayerPickupArrowEvent e) {
        Flight f = flights.get(e.getArrow().getUniqueId());
        if (f != null && !f.owner().equals(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPicked(PlayerPickupArrowEvent e) {
        flights.remove(e.getArrow().getUniqueId());
    }

    /** 每半秒：飞太久、掉虚空、被清理的三叉戟还给主人。 */
    void tick() {
        long now = System.currentTimeMillis();
        List<Flight> back = new ArrayList<>();
        for (Iterator<Flight> i = flights.values().iterator(); i.hasNext(); ) {
            Flight f = i.next();
            if (!f.entity().isValid() || now - f.since() > 10_000) {
                i.remove();
                back.add(f);
            }
        }
        back.forEach(this::giveBack);
    }

    private void recall(UUID owner) {
        List<Flight> back = new ArrayList<>();
        for (Iterator<Flight> i = flights.values().iterator(); i.hasNext(); ) {
            Flight f = i.next();
            if (f.owner().equals(owner)) {
                i.remove();
                back.add(f);
            }
        }
        back.forEach(this::giveBack);
    }

    private void giveBack(Flight f) {
        AbstractArrow a = f.entity();
        if (a.isValid()) {
            a.remove();
        }
        boolean had = pending.containsKey(f.owner());   // 以前的欠条已经在文件里，还清了也要存，不然重启又还一次
        pending.computeIfAbsent(f.owner(), k -> new ArrayList<>()).add(f.item());
        Player p = plugin.getServer().getPlayer(f.owner());
        if (p == null || !deliver(p) || had) {
            save();
        }
    }

    /** 把欠着的还给玩家；放不下的继续留着。全部还清返回 true。 */
    private boolean deliver(Player p) {
        List<ItemStack> list = pending.get(p.getUniqueId());
        if (list == null) {
            return true;
        }
        if (p.isDead()) {
            return false;   // 重生后由 tick/重生处理
        }
        List<ItemStack> left = new ArrayList<>();
        for (ItemStack it : list) {
            left.addAll(p.getInventory().addItem(it).values());
        }
        if (left.isEmpty()) {
            pending.remove(p.getUniqueId());
            return true;
        }
        pending.put(p.getUniqueId(), left);
        return false;
    }

    /** 每 5 秒：把欠着的再还一次（死亡后重生、背包腾出格子）。 */
    void tickPending() {
        boolean changed = false;
        for (UUID id : List.copyOf(pending.keySet())) {
            Player p = plugin.getServer().getPlayer(id);
            if (p != null && !p.isDead()) {
                int before = pending.get(id).size();
                changed |= deliver(p) || pending.get(id).size() != before;
            }
        }
        if (changed) {
            save();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        recall(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        recall(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (pending.containsKey(e.getPlayer().getUniqueId())) {
            deliver(e.getPlayer());
            save();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        recall(id);
        leapReady.remove(id);
        leapSafe.remove(id);
        leapPush.remove(id);
        thunderReady.remove(id);
    }

    void shutdown() {
        for (Flight f : List.copyOf(flights.values())) {
            flights.remove(f.entity().getUniqueId());
            giveBack(f);
        }
        if (!pending.isEmpty()) {
            save();
        }
    }

    private void load() {
        if (!pendingFile.exists()) {
            return;
        }
        YamlConfiguration y = SafeYaml.load(pendingFile, plugin.getLogger());
        for (String k : y.getKeys(false)) {
            try {
                List<ItemStack> l = new ArrayList<>();
                for (String s : y.getStringList(k)) {
                    l.add(ItemStack.deserializeBytes(Base64.getDecoder().decode(s)));
                }
                if (!l.isEmpty()) {
                    pending.put(UUID.fromString(k), l);
                }
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("weapons-pending.yml 的 " + k + " 读不出来：" + ex.getMessage());
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        pending.forEach((id, l) -> y.set(id.toString(),
                l.stream().map(it -> Base64.getEncoder().encodeToString(it.serializeAsBytes())).toList()));
        try {
            SafeYaml.save(y, pendingFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("weapons-pending.yml 存盘失败：" + ex.getMessage());
        }
    }
}
