package pw.mc1800.sg.rpg;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 兑换装备的效果：增伤/免伤/套装特效在 effect-worlds（空 = 所有世界）对怪生效（不含玩家对玩家）；套装加血 set-health 只在 pve-worlds，set-health-global 所有世界。 */
final class GearListener implements Listener {

    private static final NamespacedKey HEALTH_KEY = new NamespacedKey("sgrpg", "gear_set_health");

    private static final NamespacedKey HEALTH_LEFT = new NamespacedKey("sgrpg", "gear_set_health_left");

    private final RpgPlugin plugin;
    /** 玩家最近一次被 MythicMobs 怪打的时间（毫秒），用来判断击飞。 */
    private final Map<UUID, Long> lastMobHit = new HashMap<>();

    GearListener(RpgPlugin plugin) {
        this.plugin = plugin;
    }

    private GearCatalog cat() {
        return plugin.gear();
    }

    private boolean pve(Entity e) {
        return cat().pveWorlds().contains(e.getWorld().getName());
    }

    /** 增伤/免伤/套装特效生效的世界（gear.yml effect-worlds，空 = 所有世界）。 */
    private boolean eff(Entity e) {
        return cat().effectWorlds().isEmpty() || cat().effectWorlds().contains(e.getWorld().getName());
    }

    /** 算不算「怪」：effect-mythic-only 时只认 MythicMobs，否则任何非玩家生物。 */
    private boolean mob(Entity e) {
        if (!(e instanceof org.bukkit.entity.LivingEntity) || e instanceof Player) {
            return false;
        }
        return !cat().effectMythicOnly() || MythicBukkit.inst().getMobManager().isMythicMob(e);
    }

    /** 伤害来源：本体或射出它的实体。 */
    private static Entity source(Entity damager) {
        if (damager instanceof Projectile pr) {
            ProjectileSource s = pr.getShooter();
            return s instanceof Entity en ? en : null;
        }
        return damager;
    }

    /** 4 件甲都是自己的兑换装备时取最低档，否则 0。 */
    static int setTier(Player p) {
        int min = Integer.MAX_VALUE;
        for (ItemStack it : p.getInventory().getArmorContents()) {
            int t = GearItems.ownTier(it, p.getUniqueId());
            if (t <= 0) {
                return 0;
            }
            min = Math.min(min, t);
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    private double reduction(Player p) {
        double r = 0;
        for (ItemStack it : p.getInventory().getArmorContents()) {
            int t = GearItems.ownTier(it, p.getUniqueId());
            GearCatalog.Tier tier = t > 0 ? cat().tier(t) : null;
            if (tier != null) {
                r += tier.reduction();
            }
        }
        return Math.min(r, cat().maxReduction());
    }

    /** 套装里「到这一档为止」是否有某效果（高档包含低档效果）。 */
    private boolean setHas(Player p, java.util.function.Predicate<GearCatalog.Tier> f) {
        int st = setTier(p);
        for (GearCatalog.Tier t : cat().tiers().values()) {
            if (t.level() <= st && f.test(t)) {
                return true;
            }
        }
        return false;
    }

    private double setValue(Player p, java.util.function.ToDoubleFunction<GearCatalog.Tier> f, double none, boolean min) {
        int st = setTier(p);
        double v = none;
        for (GearCatalog.Tier t : cat().tiers().values()) {
            if (t.level() <= st) {
                double x = f.applyAsDouble(t);
                v = min ? Math.min(v, x) : Math.max(v, x);
            }
        }
        return v;
    }

    // ---------- 弓：射出时把档位记在箭上 ----------

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (e.getEntity() instanceof Player p && e.getProjectile() != null) {
            int t = GearItems.ownTier(e.getBow(), p.getUniqueId());
            // 弩也能射烟花，烟花是范围爆炸，不吃加成
            if (t > 0 && e.getProjectile() instanceof org.bukkit.entity.AbstractArrow) {
                markArrow(e.getProjectile(), t, GearItems.pieceId(e.getBow()), e.getBow());
            }
        }
    }

    static void markArrow(Entity arrow, int tier, String pieceId, ItemStack weapon) {
        arrow.getPersistentDataContainer().set(GearItems.ARROW_TIER, PersistentDataType.INTEGER, tier);
        arrow.getPersistentDataContainer().set(GearItems.PIECE, PersistentDataType.STRING, pieceId);
        if (weapon != null && weapon.hasItemMeta()) {
            Gems.copy(weapon.getItemMeta().getPersistentDataContainer(), arrow.getPersistentDataContainer());
        }
    }

    // ---------- 伤害 ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Entity victim = e.getEntity();
        // 重锤砸玩家单下封顶（params.player-max-hit），免得演武场一锤一个
        if (victim instanceof Player && e.getDamager() instanceof Player p) {
            GearCatalog.Piece piece = cat().pieces().get(String.valueOf(GearItems.pieceId(p.getInventory().getItemInMainHand())));
            double cap = piece == null ? 0 : piece.num("player-max-hit", 0);
            if (cap > 0 && e.getDamage() > cap) {
                e.setDamage(cap);
            }
        }
        if (!eff(victim)) {
            return;
        }
        // 玩家打怪
        Entity src = source(e.getDamager());
        if (src instanceof Player p && mob(victim)) {
            if (plugin.weapons() != null && plugin.weapons().thundering()) {
                return;   // 三叉戟落雷是固定伤害
            }
            int t;
            GearCatalog.Piece piece = null;
            java.util.List<Gems.Gem> gems = java.util.List.of();
            if (e.getDamager() instanceof Projectile pr) {
                gems = plugin.gems().sockets(pr.getPersistentDataContainer());
                Integer a = pr.getPersistentDataContainer().get(GearItems.ARROW_TIER, PersistentDataType.INTEGER);
                t = a == null ? 0 : a;
                piece = cat().pieces().get(pr.getPersistentDataContainer()
                        .getOrDefault(GearItems.PIECE, PersistentDataType.STRING, ""));
            } else {
                ItemStack hand = p.getInventory().getItemInMainHand();
                t = GearItems.ownTier(hand, p.getUniqueId());
                piece = t > 0 ? cat().pieces().get(GearItems.pieceId(hand)) : null;
                if (piece != null && !piece.slot().melee()) {
                    t = 0;   // 拿弓弩近战不算
                }
                gems = t > 0 ? plugin.gems().sockets(hand) : gems;
            }
            double mult = 1;
            GearCatalog.Tier tier = t > 0 ? cat().tier(t) : null;
            if (tier != null) {
                mult += piece == null ? tier.damageBonus() : cat().damageBonus(piece);
            }
            double scale = 1;
            if (isWorldBoss(victim)) {
                scale = tier == null ? 1 : tier.worldBossScale();
                mult *= scale * (1 + setValue(p, GearCatalog.Tier::worldBossBonus, 0, false));
            } else if (tier != null && !gems.isEmpty() && !plugin.gems().off(victim)) {
                // 和这一档的加成相加；各种武器自己的加成写得不一样，按档位折算，免得弩占便宜、矛吃亏
                mult *= 1 + plugin.gems().damage(gems, victim) / (1 + tier.damageBonus());
            }
            if (mult != 1) {
                e.setDamage(e.getDamage() * mult);
            }
            double cap = t > 0 && piece != null ? piece.num("max-hit", 0) * scale : 0;
            if (cap > 0 && e.getDamage() > cap) {
                e.setDamage(cap);
            }
            return;
        }
        // 怪打玩家
        if (victim instanceof Player p && mob(src)) {
            lastMobHit.put(p.getUniqueId(), System.currentTimeMillis());
            double r = reduction(p);
            if (r > 0) {
                e.setDamage(e.getDamage() * (1 - r));
            }
        }
    }

    /** 剑吸血：伤害结算后按最终伤害回血。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLifesteal(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || e.getEntity() instanceof Player
                || !eff(p) || !mob(e.getEntity())) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        int t = GearItems.ownTier(hand, p.getUniqueId());
        GearCatalog.Piece piece = t > 0 ? cat().pieces().get(GearItems.pieceId(hand)) : null;
        GearCatalog.Tier tier = t > 0 ? cat().tier(t) : null;
        if (piece == null || tier == null || piece.slot() != GearCatalog.Slot.SWORD || tier.swordLifesteal() <= 0) {
            return;
        }
        double heal = e.getFinalDamage() * tier.swordLifesteal();
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (heal > 0 && max != null && !p.isDead()) {
            p.setHealth(Math.min(max.getValue(), p.getHealth() + heal));
        }
    }

    private final Map<UUID, Long> healCooldown = new HashMap<>();

    /** 右键回血类装备（如「辣条」）。 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND
                || (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!GearItems.isGear(hand)) {
            return;
        }
        GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(hand));
        if (piece == null || (piece.rightClickHeal() <= 0 && piece.blinkDistance() <= 0)) {
            return;
        }
        e.setCancelled(true);
        if (!GearItems.ownedBy(hand, p.getUniqueId())) {
            plugin.sendActionBar(p, "<red>这不是你的，用不了");
            return;
        }
        long now = System.currentTimeMillis();
        UUID key = UUID.nameUUIDFromBytes((p.getUniqueId() + piece.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Long until = healCooldown.get(key);
        if (until != null && until > now) {
            plugin.sendActionBar(p, "<red>冷却中，还要 " + ((until - now + 999) / 1000) + " 秒");
            return;
        }
        if (piece.blinkDistance() > 0) {
            org.bukkit.Location to = pve(p) ? blinkGround(p, piece.blinkDistance()) : blinkTarget(p, piece.blinkDistance());
            if (to == null) {
                plugin.sendActionBar(p, "<red>前面没有能落脚的地方");
                return;
            }
            org.bukkit.Location from = p.getLocation();
            if (!p.teleport(to, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN)) {
                return;   // 被区域门槛/保护插件拦下，不进冷却
            }
            p.setFallDistance(0);
            from.getWorld().spawnParticle(org.bukkit.Particle.PORTAL, from.add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.3);
            to.getWorld().spawnParticle(org.bukkit.Particle.REVERSE_PORTAL, to.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.05);
            to.getWorld().playSound(to, org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.2f);
        }
        if (piece.rightClickHeal() > 0) {
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            double cap = max == null ? 20 : max.getValue();
            p.setHealth(Math.min(cap, p.getHealth() + piece.rightClickHeal()));
            p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ENTITY_GENERIC_EAT, 1f, 1f);
            p.getWorld().spawnParticle(org.bukkit.Particle.FLAME, p.getLocation().add(0, 1, 0), 15, 0.3, 0.4, 0.3, 0.02);
            plugin.sendActionBar(p, "<gold>够辣！<red>+" + GearItems.fmt(piece.rightClickHeal()) + " ❤");
        }
        healCooldown.put(key, now + piece.cooldownSeconds() * 1000L);
        if (piece.cooldownSeconds() > 0) {
            p.setCooldown(hand, piece.cooldownSeconds() * 20);
        }
    }

    /** 沿视线找最远 dist 格、能站人的位置（脚和头两格都可穿过）；撞墙就停在墙前。 */
    private static org.bukkit.Location blinkTarget(Player p, double dist) {
        org.bukkit.Location eye = p.getEyeLocation();
        org.bukkit.util.Vector dir = eye.getDirection().normalize();
        org.bukkit.util.RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, dist,
                org.bukkit.FluidCollisionMode.NEVER, true);
        double max = hit == null ? dist : eye.toVector().distance(hit.getHitPosition()) - 0.6;
        for (double d = max; d >= 1.0; d -= 0.5) {
            org.bukkit.Location c = eye.clone().add(dir.clone().multiply(d));
            org.bukkit.block.Block feet = c.getBlock();
            // 优先站在落点所在格；不行就试下一格（视线往下看时落到地面上）
            for (int dy = 0; dy >= -1; dy--) {
                org.bukkit.block.Block f = feet.getRelative(0, dy, 0);
                if (f.isPassable() && f.getRelative(0, 1, 0).isPassable() && !f.isLiquid()) {
                    org.bukkit.Location to = f.getLocation().add(0.5, 0, 0.5);
                    to.setYaw(p.getLocation().getYaw());
                    to.setPitch(p.getLocation().getPitch());
                    return to;
                }
            }
        }
        return null;
    }

    /** 刷怪塔里闪现的落点比现在的位置最多高或低几格；塔每层隔 24 格，不会闪到别的层。 */
    private static final int BLINK_CLIMB = 8;

    /**
     * 刷怪塔里用：落点必须踩着地。准星朝天时，从视线最远处往正下方找地面；那里没有地（塔顶场地外面）就往回收。
     * 落在半空的话，SG-PvE 会当成失效的旧位置，把人送回 1F 大厅。
     */
    private static org.bukkit.Location blinkGround(Player p, double dist) {
        org.bukkit.Location eye = p.getEyeLocation();
        org.bukkit.Location me = p.getLocation();
        org.bukkit.util.Vector dir = eye.getDirection().normalize();
        org.bukkit.util.RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, dist,
                org.bukkit.FluidCollisionMode.NEVER, true);
        double max = hit == null ? dist : eye.toVector().distance(hit.getHitPosition()) - 0.6;
        for (double d = max; d >= 1.0; d -= 0.5) {
            org.bukkit.block.Block f = eye.clone().add(dir.clone().multiply(d)).getBlock();
            if (!f.isPassable()) {
                f = f.getRelative(0, 1, 0);   // 准星贴着台阶、地毯这类矮方块
            }
            while (f.isPassable() && !f.isLiquid() && f.getY() >= me.getBlockY() - BLINK_CLIMB
                    && f.getRelative(0, -1, 0).isPassable()) {
                f = f.getRelative(0, -1, 0);
            }
            org.bukkit.Location to = f.getLocation().add(0.5, 0, 0.5);
            if (f.isPassable() && !f.isLiquid() && f.getRelative(0, 1, 0).isPassable()
                    && Math.abs(f.getY() - me.getBlockY()) <= BLINK_CLIMB && to.distanceSquared(me) >= 2.25) {
                to.setYaw(me.getYaw());
                to.setPitch(me.getPitch());
                return to;
            }
        }
        return null;
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        GearItems.refresh(cat(), e.getPlayer());
    }

    boolean isWorldBoss(Entity victim) {
        WorldBoss wb = plugin.worldBoss();
        if (wb != null && wb.isCurrent(victim.getUniqueId())) {
            return true;
        }
        Optional<ActiveMob> am = MythicBukkit.inst().getMobManager().getActiveMob(victim.getUniqueId());
        return wb != null && am.isPresent() && am.get().getMobType().equals(wb.mobId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnvDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !eff(p)) {
            return;
        }
        switch (e.getCause()) {
            case WITHER -> {
                if (setHas(p, GearCatalog.Tier::witherImmune)) {
                    e.setCancelled(true);
                }
            }
            case POISON -> {
                double m = setValue(p, GearCatalog.Tier::poisonMultiplier, 1, true);
                if (m < 1) {
                    e.setDamage(e.getDamage() * m);
                }
            }
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotion(EntityPotionEffectEvent e) {
        if (e.getEntity() instanceof Player p && eff(p) && e.getNewEffect() != null
                && e.getNewEffect().getType().equals(PotionEffectType.WITHER)
                && setHas(p, GearCatalog.Tier::witherImmune)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) {
        if (e.getEntity() instanceof Player p && eff(p)) {
            double m = setValue(p, GearCatalog.Tier::fireMultiplier, 1, true);
            if (m < 1) {
                e.setDuration((float) (e.getDuration() * m));
            }
        }
    }

    /** 不会被怪击飞：刚被 MythicMobs 怪打中（含技能伤害）后的速度变化直接取消。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent e) {
        Player p = e.getPlayer();
        Long t = lastMobHit.get(p.getUniqueId());
        if (t == null || System.currentTimeMillis() - t > 500 || !eff(p)
                || (plugin.weapons() != null && plugin.weapons().leaping(p))) {
            return;
        }
        if (setHas(p, GearCatalog.Tier::noKnockback)) {
            e.setCancelled(true);
        }
    }

    // ---------- 圣佑：致命一击保住 1 颗心 ----------

    /** 上次触发的时间；下线不清，不然重进就能再用。 */
    private final Map<UUID, Long> guardUsed = new HashMap<>();
    private final Map<UUID, Long> guardUntil = new HashMap<>();

    private GearCatalog.Tier guardTier(Player p) {
        int st = setTier(p);
        GearCatalog.Tier best = null;
        for (GearCatalog.Tier t : cat().tiers().values()) {
            if (t.level() <= st && t.guardCooldown() > 0) {
                best = t;
            }
        }
        return best;
    }

    /** 圣佑管不管这种伤害：玩家打的、虚空、/kill 不管。 */
    private static boolean guardable(EntityDamageEvent e) {
        if (e instanceof EntityDamageByEntityEvent by && source(by.getDamager()) instanceof Player) {
            return false;
        }
        return switch (e.getCause()) {
            case VOID, KILL, SUICIDE, WORLD_BORDER -> false;
            default -> true;
        };
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onGuarded(EntityDamageEvent e) {
        Long until = guardUntil.get(e.getEntity().getUniqueId());
        if (until == null) {
            return;
        }
        if (until < System.currentTimeMillis()) {
            guardUntil.remove(e.getEntity().getUniqueId());
        } else if (guardable(e)) {
            e.setCancelled(true);
        }
    }

    /** 等别的加成减伤都算完再看这一下会不会死。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFatal(EntityDamageEvent e) {
        guard(e);
    }

    /** 这一下会打死人、圣佑又没在冷却，就拦下来并返回 true。深渊之塔自己算倒下，它会先来问这里。 */
    boolean guard(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getFinalDamage() < p.getHealth() || !guardable(e) || !eff(p)) {
            return false;
        }
        GearCatalog.Tier t = guardTier(p);
        long now = System.currentTimeMillis();
        long cooldown = t == null ? 0 : Math.max(0, t.guardCooldown() - (long) plugin.gems().armor(p, Gems.Kind.GUARD_COOLDOWN));
        if (t == null || now - guardUsed.getOrDefault(p.getUniqueId(), 0L) < cooldown * 1000L) {
            return false;
        }
        e.setCancelled(true);
        guardUsed.put(p.getUniqueId(), now);
        guardUntil.put(p.getUniqueId(), now + (long) (t.guardSeconds() * 1000));
        p.setHealth(Math.min(2, p.getHealth()));
        p.setFireTicks(0);
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ITEM_TOTEM_USE, 0.7f, 1.3f);
        p.getWorld().spawnParticle(org.bukkit.Particle.END_ROD, p.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4, 0.15);
        plugin.sendActionBar(p, "<yellow>圣佑！<white>" + GearItems.fmt(t.guardSeconds()) + " 秒内不会受伤，"
                + (cooldown % 60 == 0 ? cooldown / 60 + " 分钟" : cooldown + " 秒") + "后能再触发");
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        guardUntil.remove(e.getPlayer().getUniqueId());
        gemLeft.remove(e.getPlayer().getUniqueId());
        keepHealth(e.getPlayer());
        lastMobHit.remove(e.getPlayer().getUniqueId());
        removeHealth(e.getPlayer());
    }

    // ---------- 套装和宝石的生命：每秒检查一次 ----------

    private static final NamespacedKey SPEED_KEY = new NamespacedKey("sgrpg", "gem_speed");

    /** 进了宝石不生效的世界（主城、深渊之塔）时少掉的那截血，出来还给他。 */
    private final Map<UUID, Double> gemLeft = new HashMap<>();

    private void gemSpeed(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MOVEMENT_SPEED);
        double want = plugin.gems().armor(p, Gems.Kind.SPEED);
        AttributeModifier cur = a == null ? null : a.getModifier(SPEED_KEY);
        if (a == null || (cur == null ? 0 : cur.getAmount()) == want) {
            return;
        }
        if (cur != null) {
            a.removeModifier(SPEED_KEY);
        }
        if (want > 0) {
            a.addTransientModifier(new AttributeModifier(SPEED_KEY, want, AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
        }
    }

    void tick() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (GearItems.ownTier(hand, p.getUniqueId()) > 0) {
                GearCatalog.Piece piece = cat().pieces().get(GearItems.pieceId(hand));
                if (piece != null) {
                    for (Map.Entry<String, Integer> ef : piece.heldEffects().entrySet()) {
                        PotionEffectType type = GearItems.effect(ef.getKey());
                        if (type != null && ef.getValue() > 0) {
                            p.addPotionEffect(new org.bukkit.potion.PotionEffect(type, 50, ef.getValue() - 1, true, false, true));
                        }
                    }
                }
            }
            double want = Math.max(pve(p) ? setValue(p, GearCatalog.Tier::setHealth, 0, false) : 0,
                    setValue(p, GearCatalog.Tier::setHealthGlobal, 0, false));
            double gem = plugin.gems().armorAnywhere(p, Gems.Kind.HEALTH);
            boolean gemOff = plugin.gems().off(p);
            want += gemOff ? 0 : gem;
            gemSpeed(p);
            AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
            if (a == null) {
                continue;
            }
            AttributeModifier cur = a.getModifier(HEALTH_KEY);
            double have = cur == null ? 0 : cur.getAmount();
            if (have == want) {
                if (want == 0) {
                    p.getPersistentDataContainer().remove(HEALTH_LEFT);   // 没穿套装进来，不用补
                }
                continue;
            }
            double before = p.getHealth();
            if (cur != null) {
                a.removeModifier(HEALTH_KEY);
            }
            if (want > 0) {
                a.addModifier(new AttributeModifier(HEALTH_KEY, want, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
                Double left = p.getPersistentDataContainer().get(HEALTH_LEFT, PersistentDataType.DOUBLE);
                if (left != null) {
                    p.getPersistentDataContainer().remove(HEALTH_LEFT);
                    if (!p.isDead()) {
                        p.setHealth(Math.min(a.getValue(), p.getHealth() + left));
                    }
                }
            }
            if (p.isDead()) {
                continue;
            }
            double max = a.getValue();
            if (gemOff && gem > 0 && before > max) {
                gemLeft.put(p.getUniqueId(), Math.min(gem, before - max));
            } else if (!gemOff) {
                Double left = gemLeft.remove(p.getUniqueId());
                if (left != null && want > have) {
                    p.setHealth(Math.min(max, p.getHealth() + Math.min(left, gem)));
                }
            }
            if (p.getHealth() > max) {
                p.setHealth(max);
            }
        }
    }

    /** 下线要摘掉加的上限，超出的那截血先记下，重进时还给他，不然每次重进都掉血。 */
    void keepHealth(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        AttributeModifier m = a == null ? null : a.getModifier(HEALTH_KEY);
        double over = m == null || p.isDead() ? 0 : p.getHealth() - (a.getValue() - m.getAmount());
        if (over > 0) {
            p.getPersistentDataContainer().set(HEALTH_LEFT, PersistentDataType.DOUBLE, over);
        }
    }

    void removeHealth(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        if (a != null && a.getModifier(HEALTH_KEY) != null) {
            a.removeModifier(HEALTH_KEY);
            if (p.getHealth() > a.getValue()) {
                p.setHealth(a.getValue());
            }
        }
    }
}
