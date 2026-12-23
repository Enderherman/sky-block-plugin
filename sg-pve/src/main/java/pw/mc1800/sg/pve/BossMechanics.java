package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import io.lumine.mythic.bukkit.events.MythicMobSpawnEvent;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 首领机制：预警 → 结算的大招、分阶段、护盾、瘫痪、狂暴。配置在 SG-PvE/bosses.yml，按 MythicMobs 内部名认首领。
 * 大招伤害按玩家最大生命的百分比直接扣血，不经过 SG-RPG 的装备减伤（躲开就不掉）；致命的一下才走正常伤害，好让死亡和击杀记录照常。
 */
final class BossMechanics implements Listener {

    // ---------- 配置 ----------

    record Skill(String id, String type, int every, int first, int warn, double damage, double radius, int count,
                 double angle, double range, boolean root, String target, String title, String sound, int fire,
                 double knock, double self, boolean darkness, Set<Material> blocks, List<double[]> points,
                 List<String> mobs, int max, String color) {
    }

    record Phase(double below, List<String> skills, List<ConfigurationSection> onEnter) {
    }

    record Def(String mobId, String name, double arena, double height, double[] center, int enrageAfter,
               double enrageMult, String enrageMsg, List<Phase> phases, Map<String, Skill> skills) {
    }

    // ---------- 战斗状态 ----------

    final class Fight {
        final LivingEntity boss;
        final Def def;
        final Location home;
        long start;
        int phase = 0;
        final Map<String, Long> next = new HashMap<>();
        long busyUntil;
        boolean enraged;
        // 护盾
        final Set<UUID> adds = new HashSet<>();
        final Set<UUID> minions = new HashSet<>();
        long shieldUntil;
        double shieldReduce;
        String shieldName = "";
        double shieldFail;
        int stunAfter;
        double stunMult = 1;
        long stunUntil;
        boolean hidden; // 钻地中
        String last = "";

        Fight(LivingEntity boss, Def def) {
            this.boss = boss;
            this.def = def;
            Location l = boss.getLocation();
            if (def.center() != null) {
                l = new Location(l.getWorld(), def.center()[0], def.center().length > 2 ? def.center()[2] : l.getY(), def.center()[1]);
            }
            this.home = l;
            this.start = now;
            schedulePhase();
        }

        boolean shielded() {
            return shieldUntil > 0;
        }

        boolean stunned() {
            return stunUntil > now;
        }

        double mult() {
            return enraged ? def.enrageMult() : 1;
        }

        void schedulePhase() {
            for (String s : def.phases().get(phase).skills()) {
                Skill sk = def.skills().get(s);
                if (sk != null && !next.containsKey(s)) {
                    next.put(s, now + (sk.first() >= 0 ? sk.first() : sk.every() / 2));
                }
            }
        }
    }

    private final PvePlugin plugin;
    private final Map<String, Def> defs = new LinkedHashMap<>();
    private final Map<UUID, Fight> fights = new LinkedHashMap<>();
    private final Map<UUID, UUID> addOwner = new HashMap<>();
    private final Random rnd = new Random();
    private long now;
    private boolean debug;

    BossMechanics(PvePlugin plugin) {
        this.plugin = plugin;
    }

    int defCount() {
        return defs.size();
    }

    // ---------- 读配置 ----------

    void load() {
        defs.clear();
        File f = new File(plugin.getDataFolder(), "bosses.yml");
        if (!f.exists()) {
            plugin.saveResource("bosses.yml", false);
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        debug = y.getBoolean("debug", false);
        ConfigurationSection bs = y.getConfigurationSection("bosses");
        if (bs == null) {
            return;
        }
        for (String id : bs.getKeys(false)) {
            ConfigurationSection b = bs.getConfigurationSection(id);
            if (b == null || !b.getBoolean("enabled", true)) {
                continue;
            }
            Map<String, Skill> skills = new LinkedHashMap<>();
            ConfigurationSection ss = b.getConfigurationSection("skills");
            if (ss != null) {
                for (String k : ss.getKeys(false)) {
                    ConfigurationSection s = ss.getConfigurationSection(k);
                    if (s != null) {
                        skills.put(k, skill(k, s));
                    }
                }
            }
            List<Phase> phases = new ArrayList<>();
            for (Map<?, ?> m : b.getMapList("phases")) {
                YamlConfiguration p = new YamlConfiguration();
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    p.set(String.valueOf(e.getKey()), e.getValue());
                }
                List<ConfigurationSection> enter = new ArrayList<>();
                for (Map<?, ?> a : p.getMapList("on-enter")) {
                    YamlConfiguration ac = new YamlConfiguration();
                    for (Map.Entry<?, ?> e : a.entrySet()) {
                        ac.set(String.valueOf(e.getKey()), e.getValue());
                    }
                    enter.add(ac);
                }
                phases.add(new Phase(p.getDouble("below", 1.0), p.getStringList("skills"), enter));
            }
            if (phases.isEmpty()) {
                phases.add(new Phase(1.0, new ArrayList<>(skills.keySet()), List.of()));
            }
            phases.sort((a, c) -> Double.compare(c.below(), a.below()));
            List<Double> cen = b.getDoubleList("center");
            defs.put(id, new Def(id, b.getString("name", id), b.getDouble("arena", 16), b.getDouble("height", 10),
                    cen.size() >= 3 ? new double[]{cen.get(0), cen.get(2), cen.get(1)} : cen.size() == 2 ? new double[]{cen.get(0), cen.get(1)} : null,
                    b.getInt("enrage.after", 0) * 20, b.getDouble("enrage.mult", 2),
                    b.getString("enrage.message", "&4&l{name} 狂暴了！伤害大幅提高！"), phases, skills));
        }
        // 重载时把场上已有的首领接上
        for (Fight fi : fights.values()) {
            cleanupAll(fi);
        }
        fights.clear();
        addOwner.clear();
        for (ActiveMob am : MythicBukkit.inst().getMobManager().getActiveMobs()) {
            Def d = defs.get(am.getMobType());
            if (d != null && am.getEntity() != null && am.getEntity().getBukkitEntity() instanceof LivingEntity le && le.isValid()) {
                fights.put(le.getUniqueId(), new Fight(le, d));
            }
        }
    }

    private Skill skill(String id, ConfigurationSection s) {
        Set<Material> blocks = EnumSet.noneOf(Material.class);
        for (String m : s.getStringList("blocks")) {
            Material mat = Material.matchMaterial(m);
            if (mat != null) {
                blocks.add(mat);
            } else {
                plugin.getLogger().warning("bosses.yml 技能 " + id + " 的方块不存在：" + m);
            }
        }
        List<double[]> pts = new ArrayList<>();
        for (Object o : s.getList("points", List.of())) {
            if (o instanceof List<?> l && l.size() >= 2) {
                double[] p = new double[3];
                for (int i = 0; i < Math.min(3, l.size()); i++) {
                    p[i] = ((Number) l.get(i)).doubleValue();
                }
                if (l.size() == 2) {
                    p = new double[]{p[0], 0, p[1]};
                }
                pts.add(p);
            }
        }
        return new Skill(id, s.getString("type", "nova").toLowerCase(), (int) (s.getDouble("every", 15) * 20),
                s.contains("first") ? (int) (s.getDouble("first") * 20) : -1, (int) (s.getDouble("warn", 2) * 20),
                s.getDouble("damage", 0.2), s.getDouble("radius", 3), s.getInt("count", 1), s.getDouble("angle", 120),
                s.getDouble("range", 8), s.getBoolean("root", false), s.getString("target", "random"),
                s.getString("title", ""), s.getString("sound", ""), s.getInt("fire", 0), s.getDouble("knock", 0),
                s.getDouble("self", 0), s.getBoolean("darkness", false), blocks, pts, s.getStringList("mobs"),
                s.getInt("max", 6), s.getString("color", "red"));
    }

    // ---------- 认首领 ----------

    @EventHandler
    public void onSpawn(MythicMobSpawnEvent e) {
        Def d = defs.get(e.getMobType().getInternalName());
        if (d != null && e.getEntity() instanceof LivingEntity le) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (le.isValid()) {
                    fights.put(le.getUniqueId(), new Fight(le, d));
                }
            });
        }
    }

    /** 区块重新加载时（首领不会消失，只是区块卸载过）把首领接回来。 */
    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (!(en instanceof LivingEntity le) || fights.containsKey(le.getUniqueId())) {
                continue;
            }
            MythicBukkit.inst().getMobManager().getActiveMob(le.getUniqueId()).ifPresent(am -> {
                Def d = defs.get(am.getMobType());
                if (d != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (le.isValid() && !fights.containsKey(le.getUniqueId())) {
                            fights.put(le.getUniqueId(), new Fight(le, d));
                        }
                    });
                }
            });
        }
    }

    @EventHandler
    public void onMythicDeath(MythicMobDeathEvent e) {
        Fight f = fights.remove(e.getEntity().getUniqueId());
        if (f != null) {
            cleanupAll(f);
            return;
        }
        UUID owner = addOwner.remove(e.getEntity().getUniqueId());
        if (owner != null) {
            Fight of = fights.get(owner);
            if (of != null) {
                of.adds.remove(e.getEntity().getUniqueId());
                of.minions.remove(e.getEntity().getUniqueId());
            }
        }
    }

    // ---------- 主循环（每 2 tick） ----------

    void tick() {
        now += 2;
        Iterator<Fight> it = fights.values().iterator();
        while (it.hasNext()) {
            Fight f = it.next();
            if (!f.boss.isValid() || f.boss.isDead()) {
                cleanupAll(f);
                it.remove();
                continue;
            }
            try {
                tickFight(f);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("首领机制出错（" + f.def.mobId() + "）：" + ex);
            }
        }
    }

    private void tickFight(Fight f) {
        // 跑出场地就拉回中心
        Location bl = f.boss.getLocation();
        if (!f.hidden && (bl.getWorld() != f.home.getWorld() || flat(bl, f.home) > f.def.arena() - 1 || Math.abs(bl.getY() - f.home.getY()) > f.def.height())) {
            Location back = f.home.clone();
            back.setYaw(bl.getYaw());
            f.boss.teleport(back);
            f.boss.getWorld().spawnParticle(Particle.PORTAL, back.clone().add(0, 1, 0), 40, 0.5, 1, 0.5, 0.2, null, true);
        }
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        double frac = mh == null ? 1 : f.boss.getHealth() / mh.getValue();
        // 换阶段
        while (f.phase + 1 < f.def.phases().size() && frac < f.def.phases().get(f.phase + 1).below()) {
            f.phase++;
            for (ConfigurationSection a : f.def.phases().get(f.phase).onEnter()) {
                action(f, a);
            }
            f.schedulePhase();
        }
        // 狂暴
        if (!f.enraged && f.def.enrageAfter() > 0 && now - f.start >= f.def.enrageAfter()) {
            f.enraged = true;
            tell(f, f.def.enrageMsg(), "&c伤害 ×" + trim(f.def.enrageMult()));
            f.boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 3600, 0, false, false));
            f.boss.getWorld().playSound(f.boss.getLocation(), Sound.ENTITY_WITHER_SPAWN, 2f, 0.8f);
        }
        // 护盾
        if (f.shielded()) {
            f.adds.removeIf(u -> {
                Entity e = Bukkit.getEntity(u);
                return e == null || !e.isValid() || e.isDead();
            });
            if (f.shieldReduce > 0 && now % 10 == 0) {
                ring(f.boss.getLocation().add(0, 1, 0), 1.6, Color.fromRGB(120, 200, 255), 1.2f);
            }
            if (f.adds.isEmpty()) {
                f.shieldUntil = 0;
                f.boss.setAI(true);
                if (f.stunAfter > 0) {
                    f.stunUntil = now + f.stunAfter;
                    f.boss.setAI(false);
                    tell(f, "&e&l护盾破了！", "&f" + f.def.name() + " 瘫痪 " + f.stunAfter / 20 + " 秒，受到伤害 ×" + trim(f.stunMult));
                } else {
                    tell(f, "&e&l护盾破了！", "&f继续输出 " + f.def.name());
                }
            } else if (now >= f.shieldUntil) {
                f.shieldUntil = 0;
                f.boss.setAI(true);
                tell(f, "&4&l没能及时破盾！", "&c" + f.shieldName + " 爆发了");
                f.last = "破盾失败";
                for (Player p : players(f)) {
                    hurt(p, f.shieldFail, f);
                }
                cleanupAdds(f);
            }
        }
        if (f.stunUntil > 0 && !f.stunned()) {
            f.stunUntil = 0;
            f.boss.setAI(true);
        }
        if (f.stunned() && now % 10 == 0) {
            f.boss.getWorld().spawnParticle(Particle.WAX_OFF, f.boss.getLocation().add(0, f.boss.getHeight() + 0.3, 0), 6, 0.4, 0.1, 0.4, 0, null, true);
        }
        // 放招
        if (f.stunned() || f.hidden || now < f.busyUntil || players(f).isEmpty()) {
            return;
        }
        String due = null;
        long most = Long.MAX_VALUE;
        for (String s : f.def.phases().get(f.phase).skills()) {
            Long t = f.next.get(s);
            if (t != null && t <= now && t < most) {
                most = t;
                due = s;
            }
        }
        if (due != null) {
            Skill sk = f.def.skills().get(due);
            f.next.put(due, now + Math.max(40, sk.every()));
            f.busyUntil = now + sk.warn() + 20;
            cast(f, sk);
        }
    }

    // ---------- 阶段动作 ----------

    private void action(Fight f, ConfigurationSection a) {
        String type = a.getString("action", "message");
        switch (type) {
            case "message" -> tell(f, a.getString("title", ""), a.getString("subtitle", ""));
            case "effect" -> {
                PotionEffectType t = org.bukkit.Registry.EFFECT.get(org.bukkit.NamespacedKey.minecraft(a.getString("effect", "speed").toLowerCase()));
                if (t != null) {
                    f.boss.addPotionEffect(new PotionEffect(t, a.getInt("seconds", 3600) * 20, a.getInt("level", 1) - 1, false, false));
                }
            }
            case "scale" -> {
                AttributeInstance sc = f.boss.getAttribute(Attribute.SCALE);
                if (sc != null) {
                    sc.setBaseValue(a.getDouble("value", 1.2));
                }
            }
            case "speed" -> {
                AttributeInstance sp = f.boss.getAttribute(Attribute.MOVEMENT_SPEED);
                if (sp != null) {
                    sp.setBaseValue(sp.getBaseValue() * a.getDouble("mult", 1.3));
                }
            }
            case "shield" -> {
                f.shieldName = a.getString("name", "护盾");
                f.shieldReduce = a.getDouble("reduce", 1.0);
                f.shieldFail = a.getDouble("fail-damage", 0.3);
                f.stunAfter = (int) (a.getDouble("stun", 0) * 20);
                f.stunMult = a.getDouble("stun-mult", 1.0);
                List<?> mv = a.getList("move-to");
                if (mv != null && mv.size() >= 3) {
                    Location to = f.home.clone().add(((Number) mv.get(0)).doubleValue(), ((Number) mv.get(1)).doubleValue(), ((Number) mv.get(2)).doubleValue());
                    to.setYaw(f.boss.getLocation().getYaw());
                    f.boss.teleport(to);
                    if (a.getBoolean("root", true)) {
                        f.boss.setAI(false);
                    }
                }
                for (Map<?, ?> m : a.getMapList("mobs")) {
                    String id = String.valueOf(m.get("id"));
                    Object at = m.get("at");
                    if (at instanceof List<?> pts) {
                        for (Object o : pts) {
                            if (o instanceof List<?> xyz && xyz.size() >= 3) {
                                spawnAdd(f, id, f.home.clone().add(((Number) xyz.get(0)).doubleValue(), ((Number) xyz.get(1)).doubleValue(), ((Number) xyz.get(2)).doubleValue()));
                            }
                        }
                    } else {
                        int n = m.get("count") instanceof Number num ? num.intValue() : 1;
                        for (int i = 0; i < n; i++) {
                            spawnAdd(f, id, around(f.boss.getLocation(), 4));
                        }
                    }
                }
                f.shieldUntil = now + (long) (a.getDouble("timeout", 30) * 20);
                tell(f, a.getString("title", "&b&l" + f.shieldName), a.getString("subtitle", "&f先打掉召出来的怪，首领才会受伤"));
                f.boss.getWorld().playSound(f.boss.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 2f, 0.7f);
            }
            default -> plugin.getLogger().warning("bosses.yml 未知阶段动作：" + type);
        }
    }

    private void spawnAdd(Fight f, String id, Location l) {
        spawnAdd(f, id, l, true);
    }

    private void spawnAdd(Fight f, String id, Location l, boolean shield) {
        try {
            ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(id, l);
            if (am != null && am.getEntity() != null) {
                UUID u = am.getEntity().getUniqueId();
                (shield ? f.adds : f.minions).add(u);
                addOwner.put(u, f.boss.getUniqueId());
            } else {
                plugin.getLogger().warning("bosses.yml 召唤的怪不存在：" + id);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("召唤 " + id + " 失败：" + ex);
        }
    }

    private void cleanupAdds(Fight f) {
        cleanup(f.adds);
        f.shieldUntil = 0;
    }

    private void cleanupAll(Fight f) {
        cleanupAdds(f);
        cleanup(f.minions);
    }

    private void cleanup(Set<UUID> set) {
        for (UUID u : set) {
            Entity e = Bukkit.getEntity(u);
            if (e != null && e.isValid()) {
                e.remove();
            }
            addOwner.remove(u);
        }
        set.clear();
    }

    // ---------- 放招 ----------

    void forceCast(Player near, String skillId) {
        Fight f = nearest(near);
        if (f != null && f.def.skills().containsKey(skillId)) {
            cast(f, f.def.skills().get(skillId));
        }
    }

    void forcePhase(Player near, int phase) {
        Fight f = nearest(near);
        if (f == null || phase < 0 || phase >= f.def.phases().size()) {
            return;
        }
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        if (mh != null) {
            f.boss.setHealth(Math.max(1, Math.min(mh.getValue(), mh.getValue() * f.def.phases().get(phase).below() - 1)));
        }
    }

    void forceEnrage(Player near) {
        Fight f = nearest(near);
        if (f != null) {
            f.start = now - Math.max(1, f.def.enrageAfter());
        }
    }

    List<String> describe() {
        List<String> out = new ArrayList<>();
        for (Fight f : fights.values()) {
            Location l = f.boss.getLocation();
            out.add(f.def.name() + " &7(" + f.def.mobId() + ") &f阶段 " + (f.phase + 1) + "/" + f.def.phases().size()
                    + (f.enraged ? " &4狂暴" : "") + (f.shielded() ? " &b护盾(" + f.adds.size() + ")" : "")
                    + (f.stunned() ? " &e瘫痪" : "") + " &7@ " + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ()
                    + " &f玩家 " + players(f).size());
        }
        return out;
    }

    private Fight nearest(Player p) {
        Fight best = null;
        double bd = Double.MAX_VALUE;
        for (Fight f : fights.values()) {
            if (f.boss.getWorld() != p.getWorld()) {
                continue;
            }
            double d = f.boss.getLocation().distanceSquared(p.getLocation());
            if (d < bd) {
                bd = d;
                best = f;
            }
        }
        return best;
    }

    private void cast(Fight f, Skill s) {
        f.last = s.id();
        if (debug) {
            plugin.getLogger().info("[首领调试] " + f.def.mobId() + " 放 " + s.id());
        }
        List<Player> ps = players(f);
        if (ps.isEmpty()) {
            return;
        }
        if (!s.title().isEmpty()) {
            for (Player p : ps) {
                p.sendActionBar(PvePlugin.c(s.title()));
            }
        }
        if (!s.sound().isEmpty()) {
            try {
                f.boss.getWorld().playSound(f.boss.getLocation(), s.sound().toLowerCase(), 2f, 1f);
            } catch (RuntimeException ignored) {
            }
        }
        Color col = color(s.color());
        switch (s.type()) {
            case "zones" -> zones(f, s, ps, col);
            case "nova" -> nova(f, s, col);
            case "cone" -> cone(f, s, col);
            case "beam" -> beam(f, s, ps, col);
            case "safe" -> safe(f, s, ps);
            case "spread" -> spread(f, s, ps, col);
            case "charge" -> charge(f, s, ps, col);
            case "pull" -> pull(f, s, ps);
            case "burrow" -> burrow(f, s, ps, col);
            case "pulse" -> {
                for (Player p : ps) {
                    hurt(p, s.damage(), f);
                    p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 10, 0.3, 0.6, 0.3, 0.02, null, true);
                }
            }
            case "summon" -> {
                f.minions.removeIf(u -> {
                    Entity e = Bukkit.getEntity(u);
                    return e == null || !e.isValid() || e.isDead();
                });
                for (int i = 0; i < s.count(); i++) {
                    for (String id : s.mobs()) {
                        if (f.minions.size() < s.max()) {
                            spawnAdd(f, id, around(f.boss.getLocation(), s.radius()), false);
                        }
                    }
                }
            }
            default -> plugin.getLogger().warning("bosses.yml 未知技能类型：" + s.type());
        }
    }

    /** 预警期间每 2 tick 画一次，到时间结算。 */
    private void telegraph(int warn, java.util.function.IntConsumer draw, Runnable resolve) {
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t >= warn) {
                    cancel();
                    resolve.run();
                    return;
                }
                draw.accept(t);
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void zones(Fight f, Skill s, List<Player> ps, Color col) {
        List<Location> spots = new ArrayList<>();
        switch (s.target()) {
            case "all" -> ps.forEach(p -> spots.add(ground(p.getLocation())));
            case "players" -> {
                List<Player> copy = new ArrayList<>(ps);
                java.util.Collections.shuffle(copy, rnd);
                for (int i = 0; i < s.count(); i++) {
                    spots.add(i < copy.size() ? ground(copy.get(i).getLocation()) : ground(around(f.home, f.def.arena() - s.radius())));
                }
            }
            default -> {
                for (int i = 0; i < s.count(); i++) {
                    spots.add(ground(around(f.home, f.def.arena() - s.radius())));
                }
            }
        }
        telegraph(s.warn(), t -> {
            double prog = (double) t / s.warn();
            for (Location l : spots) {
                ring(l, s.radius(), col, 1.3f);
                ring(l, Math.max(0.3, s.radius() * prog), col, 0.9f);
                if (s.fire() > 0 && t % 6 == 0) {
                    l.getWorld().spawnParticle(Particle.LAVA, l, 2, s.radius() / 2, 0, s.radius() / 2, 0, null, true);
                }
            }
        }, () -> {
            for (Location l : spots) {
                if (s.fire() > 0) {
                    l.getWorld().spawnParticle(Particle.FLAME, l.clone().add(0, 0.5, 0), 40, s.radius() / 2, 0.4, s.radius() / 2, 0.05, null, true);
                    l.getWorld().playSound(l, Sound.ENTITY_BLAZE_SHOOT, 1.5f, 0.8f);
                } else {
                    l.getWorld().strikeLightningEffect(l);
                }
                l.getWorld().spawnParticle(Particle.EXPLOSION, l.clone().add(0, 0.5, 0), 2, 0.5, 0.2, 0.5, 0, null, true);
                for (Player p : players(f)) {
                    if (flat(p.getLocation(), l) <= s.radius() && Math.abs(p.getLocation().getY() - l.getY()) < 3) {
                        hurt(p, s.damage(), f);
                        if (s.fire() > 0) {
                            p.setFireTicks(s.fire() * 20);
                        }
                        knock(p, l, s.knock());
                    }
                }
            }
        });
    }

    private void nova(Fight f, Skill s, Color col) {
        boolean inverse = "outside".equals(s.target());
        if (s.root()) {
            f.boss.setAI(false);
        }
        Location c = ground(f.boss.getLocation());
        telegraph(s.warn(), t -> {
            Location cur = s.root() ? c : ground(f.boss.getLocation());
            ring(cur, s.radius(), col, 1.4f);
            if (!inverse) {
                ring(cur, Math.max(0.3, s.radius() * t / s.warn()), col, 0.9f);
            } else {
                ring(cur, s.radius() + 1.5, col, 0.9f);
            }
            cur.getWorld().spawnParticle(Particle.LARGE_SMOKE, f.boss.getLocation().add(0, 1, 0), 4, 0.4, 0.5, 0.4, 0.01, null, true);
        }, () -> {
            if (s.root() && f.boss.isValid() && !f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            Location cur = s.root() ? c : ground(f.boss.getLocation());
            cur.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, cur.clone().add(0, 0.5, 0), 1, 0, 0, 0, 0, null, true);
            cur.getWorld().playSound(cur, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.7f);
            for (Player p : players(f)) {
                double d = flat(p.getLocation(), cur);
                if (inverse ? d > s.radius() : d <= s.radius()) {
                    hurt(p, s.damage(), f);
                    knock(p, cur, s.knock());
                }
            }
        });
    }

    private void cone(Fight f, Skill s, Color col) {
        Player tgt = pick(f, s, players(f));
        Location o = f.boss.getLocation();
        Vector dir = tgt != null ? flatDir(o, tgt.getLocation()) : o.getDirection().setY(0).normalize();
        if (tgt != null) {
            Location face = o.clone();
            face.setDirection(dir);
            f.boss.teleport(face);
        }
        f.boss.setAI(false);
        double half = Math.toRadians(s.angle() / 2);
        telegraph(s.warn(), t -> {
            for (double r = 1; r <= s.range(); r += 1) {
                int steps = (int) Math.max(3, r * s.angle() / 25);
                for (int i = 0; i <= steps; i++) {
                    double a = -half + 2 * half * i / steps;
                    Vector v = rotate(dir, a).multiply(r);
                    dust(ground(o).add(v).add(0, 0.2, 0), col, r == s.range() ? 1.4f : 0.8f);
                }
            }
        }, () -> {
            if (f.boss.isValid() && !f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            f.boss.getWorld().playSound(o, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 2f, 0.6f);
            for (double r = 1; r <= s.range(); r += 1.5) {
                o.getWorld().spawnParticle(Particle.SWEEP_ATTACK, ground(o).add(dir.clone().multiply(r)).add(0, 1, 0), 2, 0.6, 0.2, 0.6, 0, null, true);
            }
            for (Player p : players(f)) {
                Vector to = p.getLocation().toVector().subtract(o.toVector()).setY(0);
                double d = to.length();
                if (d <= s.range() && (d < 1.2 || to.normalize().angle(dir) <= half) && Math.abs(p.getLocation().getY() - o.getY()) < 3) {
                    hurt(p, s.damage(), f);
                    knock(p, o, s.knock());
                }
            }
        });
    }

    private void beam(Fight f, Skill s, List<Player> ps, Color col) {
        List<Player> targets = new ArrayList<>(ps);
        java.util.Collections.shuffle(targets, rnd);
        if ("farthest".equals(s.target())) {
            targets.sort((a, b) -> Double.compare(b.getLocation().distanceSquared(f.boss.getLocation()), a.getLocation().distanceSquared(f.boss.getLocation())));
        }
        List<Player> marked = targets.subList(0, Math.min(Math.max(1, s.count()), targets.size()));
        for (Player p : marked) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, s.warn() + 10, 0, false, false));
            p.showTitle(Title.title(PvePlugin.c("&c&l你被锁定了！"), PvePlugin.c("&f躲到柱子或方块后面，挡住 " + f.def.name() + " 的视线"),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(s.warn() * 50L), Duration.ofMillis(300))));
            p.playSound(p.getLocation(), Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, 1f, 1.2f);
        }
        if (s.root()) {
            f.boss.setAI(false);
        }
        telegraph(s.warn(), t -> {
            for (Player p : marked) {
                line(eye(f.boss), p.getEyeLocation(), col, 0.7f, 0.8);
            }
        }, () -> {
            if (s.root() && f.boss.isValid() && !f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            for (Player p : marked) {
                if (!p.isValid() || p.getWorld() != f.boss.getWorld()) {
                    continue;
                }
                Location a = eye(f.boss);
                Vector d = p.getEyeLocation().toVector().subtract(a.toVector());
                double len = d.length();
                RayTraceResult hit = len < 0.1 ? null : a.getWorld().rayTraceBlocks(a, d.clone().normalize(), len, FluidCollisionMode.NEVER, true);
                Location end = hit != null ? hit.getHitPosition().toLocation(a.getWorld()) : p.getEyeLocation();
                a.getWorld().playSound(a, Sound.ENTITY_WARDEN_SONIC_BOOM, 2f, 1f);
                Vector step = end.toVector().subtract(a.toVector());
                double sl = step.length();
                for (double i = 0; i < sl; i += 1.2) {
                    a.getWorld().spawnParticle(Particle.SONIC_BOOM, a.clone().add(step.clone().normalize().multiply(i)), 1, 0, 0, 0, 0, null, true);
                }
                if (hit != null) {
                    p.sendActionBar(PvePlugin.c("&a挡住了！"));
                } else {
                    hurt(p, s.damage(), f);
                    knock(p, f.boss.getLocation(), s.knock());
                }
                // 线上的其他人
                for (Player o : players(f)) {
                    if (o != p && !marked.contains(o) && distToSegment(o.getLocation().add(0, 1, 0).toVector(), a.toVector(), end.toVector()) < 1.4) {
                        hurt(o, s.damage(), f);
                    }
                }
            }
        });
    }

    private void safe(Fight f, Skill s, List<Player> ps) {
        if (s.root()) {
            f.boss.setAI(false);
        }
        for (Player p : ps) {
            if (s.darkness()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, s.warn() + 40, 0, false, false));
            }
            p.showTitle(Title.title(PvePlugin.c(s.title().isEmpty() ? "&5&l快找安全点！" : s.title()),
                    PvePlugin.c(s.blocks().isEmpty() ? "&f站进地上的绿色光圈" : "&f站到发光的方块上"),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(s.warn() * 50L), Duration.ofMillis(300))));
        }
        List<Location> pts = new ArrayList<>();
        for (double[] p : s.points()) {
            pts.add(ground(f.home.clone().add(p[0], p[1], p[2])));
        }
        telegraph(s.warn(), t -> {
            for (Location l : pts) {
                ring(l, s.radius(), Color.fromRGB(80, 255, 120), 1.4f);
                if (t % 6 == 0) {
                    l.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, l.clone().add(0, 0.5, 0), 6, s.radius() / 2, 0.3, s.radius() / 2, 0, null, true);
                }
            }
            f.boss.getWorld().spawnParticle(Particle.SCULK_SOUL, f.boss.getLocation().add(0, 1.5, 0), 6, 0.8, 0.8, 0.8, 0.02, null, true);
        }, () -> {
            if (s.root() && f.boss.isValid() && !f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            f.boss.getWorld().playSound(f.boss.getLocation(), Sound.ENTITY_WARDEN_ROAR, 2f, 0.8f);
            for (Player p : players(f)) {
                boolean ok = false;
                Location pl = p.getLocation();
                if (!s.blocks().isEmpty()) {
                    for (int dy = 0; dy <= 2 && !ok; dy++) {
                        ok = s.blocks().contains(pl.clone().subtract(0, dy == 0 ? 0.01 : dy, 0).getBlock().getType());
                    }
                }
                for (Location l : pts) {
                    if (flat(pl, l) <= s.radius() + 0.3 && Math.abs(pl.getY() - l.getY()) < 3) {
                        ok = true;
                    }
                }
                if (ok) {
                    p.sendActionBar(PvePlugin.c("&a安全！"));
                } else {
                    hurt(p, s.damage(), f);
                    p.getWorld().spawnParticle(Particle.SCULK_SOUL, p.getLocation().add(0, 1, 0), 12, 0.3, 0.6, 0.3, 0.05, null, true);
                }
            }
        });
    }

    private void spread(Fight f, Skill s, List<Player> ps, Color col) {
        List<Player> copy = new ArrayList<>(ps);
        java.util.Collections.shuffle(copy, rnd);
        List<Player> marked = copy.subList(0, Math.min(s.count(), copy.size()));
        for (Player p : marked) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, s.warn() + 10, 0, false, false));
            p.showTitle(Title.title(PvePlugin.c("&d&l你被点名了！"), PvePlugin.c("&f离队友远一点（" + trim(s.radius()) + " 格）"),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(s.warn() * 50L), Duration.ofMillis(300))));
        }
        telegraph(s.warn(), t -> {
            for (Player p : marked) {
                ring(ground(p.getLocation()), s.radius(), col, 1.1f);
            }
        }, () -> {
            for (Player m : marked) {
                if (!m.isValid()) {
                    continue;
                }
                Location c = m.getLocation();
                c.getWorld().spawnParticle(Particle.WITCH, c.clone().add(0, 1, 0), 40, s.radius() / 2, 0.5, s.radius() / 2, 0.02, null, true);
                c.getWorld().playSound(c, Sound.ENTITY_EVOKER_CAST_SPELL, 1.5f, 0.7f);
                if (s.self() > 0) {
                    hurt(m, s.self(), f);
                }
                for (Player o : players(f)) {
                    if (o != m && o.getLocation().distance(c) <= s.radius()) {
                        hurt(o, s.damage(), f);
                    }
                }
            }
        });
    }

    private void charge(Fight f, Skill s, List<Player> ps, Color col) {
        Player tgt = farthest(f, ps);
        if (tgt == null) {
            return;
        }
        Location from = ground(f.boss.getLocation());
        Vector dir = flatDir(from, tgt.getLocation());
        double len = Math.min(s.range(), flat(from, tgt.getLocation()) + 3);
        f.boss.setAI(false);
        Location look = f.boss.getLocation();
        look.setDirection(dir);
        f.boss.teleport(look);
        tgt.sendActionBar(PvePlugin.c("&c&l" + f.def.name() + " 要冲向你了！快侧身躲开"));
        telegraph(s.warn(), t -> {
            for (double i = 0; i <= len; i += 0.8) {
                Location l = from.clone().add(dir.clone().multiply(i)).add(0, 0.2, 0);
                Vector side = new Vector(-dir.getZ(), 0, dir.getX()).multiply(s.radius());
                dust(l.clone().add(side), col, 1f);
                dust(l.clone().subtract(side), col, 1f);
            }
        }, () -> {
            Location end = from.clone().add(dir.clone().multiply(len));
            // 别冲进墙里：沿线找最后一个能站的位置
            Location safeEnd = from.clone();
            for (double i = 0; i <= len; i += 0.5) {
                Location l = from.clone().add(dir.clone().multiply(i));
                if (l.getBlock().isPassable() && l.clone().add(0, 1, 0).getBlock().isPassable()) {
                    safeEnd = l;
                } else {
                    break;
                }
            }
            safeEnd.setDirection(dir);
            f.boss.teleport(safeEnd);
            if (!f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            f.boss.getWorld().playSound(safeEnd, Sound.ENTITY_RAVAGER_ROAR, 2f, 1f);
            for (double i = 0; i <= len; i += 1) {
                from.getWorld().spawnParticle(Particle.CLOUD, from.clone().add(dir.clone().multiply(i)).add(0, 0.5, 0), 3, 0.3, 0.2, 0.3, 0.02, null, true);
            }
            for (Player p : players(f)) {
                if (distToSegment(p.getLocation().toVector().setY(from.getY()), from.toVector(), end.toVector()) <= s.radius() + 0.3
                        && Math.abs(p.getLocation().getY() - from.getY()) < 3) {
                    hurt(p, s.damage(), f);
                    knock(p, from, s.knock());
                }
            }
        });
    }

    private void pull(Fight f, Skill s, List<Player> ps) {
        Player tgt = farthest(f, ps);
        if (tgt == null) {
            return;
        }
        line(eye(f.boss), tgt.getEyeLocation(), Color.fromRGB(90, 90, 90), 1f, 0.4);
        Vector v = f.boss.getLocation().toVector().subtract(tgt.getLocation().toVector());
        double d = v.length();
        if (d > 0.1) {
            tgt.setVelocity(v.normalize().multiply(Math.min(3.0, 0.35 * d)).setY(0.5));
        }
        tgt.playSound(tgt.getLocation(), Sound.BLOCK_CHAIN_BREAK, 1.5f, 0.6f);
        tgt.showTitle(Title.title(PvePlugin.c(""), PvePlugin.c("&7被锁链拉了过去！"), Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(200))));
        if (s.damage() > 0) {
            hurt(tgt, s.damage(), f);
        }
    }

    private void burrow(Fight f, Skill s, List<Player> ps, Color col) {
        Player tgt = farthest(f, ps);
        if (tgt == null) {
            return;
        }
        f.hidden = true;
        f.boss.setAI(false);
        f.boss.setInvisible(true);
        f.boss.getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, f.boss.getLocation(), 40, 0.8, 0.3, 0.8, 0.05, null, true);
        f.boss.getWorld().playSound(f.boss.getLocation(), Sound.ENTITY_WARDEN_DIG, 2f, 1f);
        final Location[] spot = {ground(tgt.getLocation())};
        telegraph(s.warn(), t -> {
            if (t < s.warn() / 2 && tgt.isValid()) {
                spot[0] = ground(tgt.getLocation()); // 前一半跟着人走，后一半定住
            }
            ring(spot[0], s.radius(), col, 1.4f);
            spot[0].getWorld().spawnParticle(Particle.SCULK_CHARGE_POP, spot[0], 6, s.radius() / 2, 0.1, s.radius() / 2, 0.02, null, true);
        }, () -> {
            f.hidden = false;
            Location to = spot[0].clone();
            to.setYaw(f.boss.getLocation().getYaw());
            f.boss.teleport(to);
            f.boss.setInvisible(false);
            if (!f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            to.getWorld().playSound(to, Sound.ENTITY_WARDEN_EMERGE, 2f, 1f);
            to.getWorld().spawnParticle(Particle.BLOCK, to.clone().add(0, 0.5, 0), 60, s.radius() / 2, 0.4, s.radius() / 2, 0.2,
                    Material.SCULK.createBlockData(), true);
            for (Player p : players(f)) {
                if (flat(p.getLocation(), to) <= s.radius() && Math.abs(p.getLocation().getY() - to.getY()) < 3) {
                    hurt(p, s.damage(), f);
                    p.setVelocity(p.getVelocity().setY(Math.max(0.9, s.knock())));
                }
            }
        });
    }

    // ---------- 受伤结算 ----------

    /** 按最大生命的百分比扣血，绕开装备减伤。 */
    void hurt(Player p, double pct, Fight f) {
        if (pct <= 0 || !p.isValid() || p.isDead() || p.isInvulnerable()
                || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 20 : mh.getValue();
        double amount = max * pct * f.mult();
        if (debug) {
            plugin.getLogger().info("[首领调试] " + f.def.mobId() + " " + f.last + " 打中 " + p.getName() + " " + String.format("%.1f", amount) + " 血（" + Math.round(pct * 100) + "%）");
        }
        double abs = p.getAbsorptionAmount();
        if (abs > 0) {
            double used = Math.min(abs, amount);
            p.setAbsorptionAmount(abs - used);
            amount -= used;
        }
        if (amount <= 0) {
            p.playHurtAnimation(0);
            return;
        }
        if (amount >= p.getHealth()) {
            // 致命：走正常伤害，死亡、击杀记录、不死图腾都照常
            p.damage(10000, DamageSource.builder(DamageType.MAGIC).withCausingEntity(f.boss).withDirectEntity(f.boss).build());
            return;
        }
        p.setHealth(p.getHealth() - amount);
        p.playHurtAnimation(0);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 1f);
        p.setNoDamageTicks(Math.max(p.getNoDamageTicks(), 4));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDamaged(EntityDamageEvent e) {
        Fight f = fights.get(e.getEntity().getUniqueId());
        if (f == null) {
            return;
        }
        if (f.hidden) {
            e.setCancelled(true);
            return;
        }
        if (f.shielded() && f.shieldReduce > 0) {
            if (f.shieldReduce >= 1) {
                e.setCancelled(true);
            } else {
                e.setDamage(e.getDamage() * (1 - f.shieldReduce));
            }
            if (e instanceof EntityDamageByEntityEvent be && attacker(be.getDamager()) instanceof Player p) {
                p.sendActionBar(PvePlugin.c("&b" + f.def.name() + " 被" + f.shieldName + "保护着，先打掉召出来的 " + f.adds.size() + " 个目标"));
                p.playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.8f, 1.2f);
            }
            return;
        }
        if (f.stunned() && f.stunMult != 1) {
            e.setDamage(e.getDamage() * f.stunMult);
        }
    }

    /** 狂暴后近战和弹射物伤害也提高。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBossHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player)) {
            return;
        }
        Entity src = attacker(e.getDamager());
        if (src == null) {
            return;
        }
        Fight f = fights.get(src.getUniqueId());
        if (f != null && f.enraged) {
            e.setDamage(e.getDamage() * f.def.enrageMult());
        }
    }

    private static Entity attacker(Entity d) {
        if (d instanceof Projectile pr) {
            ProjectileSource s = pr.getShooter();
            return s instanceof Entity en ? en : null;
        }
        return d;
    }

    // ---------- 工具 ----------

    List<Player> players(Fight f) {
        List<Player> out = new ArrayList<>();
        World w = f.home.getWorld();
        if (w == null) {
            return out;
        }
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE || p.isDead()) {
                continue;
            }
            Location l = p.getLocation();
            if (flat(l, f.home) <= f.def.arena() && Math.abs(l.getY() - f.home.getY()) <= f.def.height()) {
                out.add(p);
            }
        }
        return out;
    }

    private Player pick(Fight f, Skill s, List<Player> ps) {
        if (ps.isEmpty()) {
            return null;
        }
        if (f.boss instanceof Mob m && m.getTarget() instanceof Player tp && ps.contains(tp)) {
            return tp;
        }
        return ps.get(rnd.nextInt(ps.size()));
    }

    private Player farthest(Fight f, List<Player> ps) {
        Player best = null;
        double bd = -1;
        for (Player p : ps) {
            double d = p.getLocation().distanceSquared(f.boss.getLocation());
            if (d > bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    private void tell(Fight f, String title, String sub) {
        String t = title.replace("{name}", f.def.name());
        String s = sub.replace("{name}", f.def.name());
        for (Player p : players(f)) {
            p.showTitle(Title.title(PvePlugin.c(t), PvePlugin.c(s), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2000), Duration.ofMillis(400))));
            p.sendMessage(PvePlugin.c("&6&l[" + f.def.name() + "] &r" + t + (s.isEmpty() ? "" : " &7- " + s)));
        }
    }

    private Location ground(Location l) {
        Location g = l.clone();
        g.setPitch(0);
        // 往下找地面（最多 6 格），站在空中时圈画在脚下的地上
        for (int i = 0; i < 6; i++) {
            if (!g.clone().subtract(0, 0.1, 0).getBlock().isPassable()) {
                break;
            }
            g.subtract(0, 1, 0);
        }
        g.setY(Math.floor(g.getY() + 0.05) + 0.1);
        return g;
    }

    private Location around(Location c, double r) {
        double a = rnd.nextDouble() * Math.PI * 2;
        double d = Math.sqrt(rnd.nextDouble()) * Math.max(1, r);
        return c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
    }

    private static double flat(Location a, Location b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static Vector flatDir(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector()).setY(0);
        return v.lengthSquared() < 1e-6 ? new Vector(0, 0, 1) : v.normalize();
    }

    private static Vector rotate(Vector v, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return new Vector(v.getX() * c - v.getZ() * s, 0, v.getX() * s + v.getZ() * c);
    }

    private static double distToSegment(Vector p, Vector a, Vector b) {
        Vector ab = b.clone().subtract(a);
        double l2 = ab.lengthSquared();
        if (l2 < 1e-6) {
            return p.distance(a);
        }
        double t = Math.max(0, Math.min(1, p.clone().subtract(a).dot(ab) / l2));
        return p.distance(a.clone().add(ab.multiply(t)));
    }

    private static Location eye(LivingEntity e) {
        return e.getEyeLocation();
    }

    private void knock(Player p, Location from, double k) {
        if (k <= 0) {
            return;
        }
        Vector v = p.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (v.lengthSquared() < 1e-4) {
            v = new Vector(rnd.nextDouble() - 0.5, 0, rnd.nextDouble() - 0.5);
        }
        p.setVelocity(v.normalize().multiply(k).setY(0.45));
    }

    private void ring(Location c, double r, Color col, float size) {
        int n = (int) Math.max(12, r * 7);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            dust(c.clone().add(Math.cos(a) * r, 0.15, Math.sin(a) * r), col, size);
        }
    }

    private void line(Location a, Location b, Color col, float size, double step) {
        Vector d = b.toVector().subtract(a.toVector());
        double len = d.length();
        if (len < 0.1) {
            return;
        }
        d.normalize();
        for (double i = 0; i < len; i += step) {
            dust(a.clone().add(d.clone().multiply(i)), col, size);
        }
    }

    private void dust(Location l, Color col, float size) {
        l.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(col, size), true);
    }

    private static Color color(String s) {
        return switch (s.toLowerCase()) {
            case "gold", "yellow" -> Color.fromRGB(255, 200, 40);
            case "purple" -> Color.fromRGB(170, 60, 255);
            case "blue", "cyan" -> Color.fromRGB(60, 180, 255);
            case "green" -> Color.fromRGB(80, 255, 120);
            case "orange" -> Color.fromRGB(255, 120, 20);
            case "black" -> Color.fromRGB(40, 20, 60);
            case "white" -> Color.WHITE;
            default -> Color.fromRGB(255, 40, 40);
        };
    }

    private static String trim(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    void shutdown() {
        for (Fight f : fights.values()) {
            cleanupAll(f);
            if (f.boss.isValid()) {
                f.boss.setAI(true);
                f.boss.setInvisible(false);
            }
        }
        fights.clear();
    }
}
