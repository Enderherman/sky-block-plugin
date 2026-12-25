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
                 List<String> mobs, int max, String color, ConfigurationSection raw) {
    }

    record Phase(double below, List<String> skills, List<ConfigurationSection> onEnter) {
    }

    record Def(String mobId, String name, double arena, double height, double[] center, int enrageAfter,
               double enrageMult, String enrageMsg, List<Phase> phases, Map<String, Skill> skills, Raid raid) {
    }

    /** 多人讨伐：血量按出力的人数涨；只有一个人出力时伤害打折；场内没人时回血并重置。 */
    record Raid(int minPlayers, int maxPlayers, double health, double perExtra, double joinDamage, double soloMult,
                int emptyAfter, double emptyRegen, String hint, String soulMob, double soulHeal, double soulPower,
                int soulMax, int gap) {
        /** gap 不小于 0：一招完全放完、再歇 gap tick 才放下一招，不叠招。 */
        boolean sequential() {
            return gap >= 0;
        }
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
        // 多人讨伐
        final Map<UUID, Double> dealt = new HashMap<>();
        int raiders;            // 出力达标的人数（只增不减）
        double hpFactor = 1;    // 服务器血量上限不够高时，用减伤补足
        long emptySince = -1;
        final double baseSpeed;
        final double baseScale;
        // 成对的护盾目标
        final Map<UUID, Integer> pairIndex = new HashMap<>();
        final Map<Integer, Long> pairPending = new HashMap<>();
        final List<Location> pairSpots = new ArrayList<>();
        String pairMob = "";
        int pairWindow;
        int pairWindowSolo;
        // 祷言
        double channelNeed;
        double channelDealt;
        // 听声辨位：玩家 → 这几秒弄出的动静；不在听的时候是 null
        Map<UUID, Double> noise;
        // 囚笼：笼子 → 被关的人
        final Map<UUID, UUID> cages = new HashMap<>();
        // 祝福：玩家 → 到期时间
        final Map<UUID, Long> blessed = new HashMap<>();
        double blessMult = 1;
        // 护卫：活着的时候首领减伤、回血
        final Set<UUID> wards = new HashSet<>();
        double wardReduce;
        double wardRegen;
        // 真假分身：不在放这招时 mirrorNeed 为 0
        final Set<UUID> clones = new HashSet<>();
        double mirrorNeed;
        double mirrorDealt;
        double mirrorHurt;
        // 倒下的人化成的亡魂，被首领吸收几个
        final Set<UUID> souls = new HashSet<>();
        int eaten;
        // 缩圈：0 = 没缩
        double shrink;
        double shrinkDamage;
        // 出招间隔的倍数
        double haste = 1;
        // 战报：谁最后被什么打中、倒在什么招下
        final Map<UUID, String> lastHit = new HashMap<>();
        final Map<String, Integer> deaths = new LinkedHashMap<>();

        Fight(LivingEntity boss, Def def) {
            this.boss = boss;
            this.def = def;
            Location l = boss.getLocation();
            if (def.center() != null) {
                l = new Location(l.getWorld(), def.center()[0], def.center().length > 2 ? def.center()[2] : l.getY(), def.center()[1]);
            }
            this.home = l;
            this.start = now;
            this.baseSpeed = base(boss, Attribute.MOVEMENT_SPEED);
            this.baseScale = base(boss, Attribute.SCALE);
            applyHealth(this);
            if (def.raid() != null) {
                boss.setMaximumNoDamageTicks(0); // 多人一起砍时不再互相顶掉伤害，改成每人各算各的（见 onMelee）
            }
            schedulePhase();
        }

        boolean shielded() {
            return shieldUntil > 0;
        }

        boolean stunned() {
            return stunUntil > now;
        }

        double mult() {
            return (enraged ? def.enrageMult() : 1) * (1 + (def.raid() == null ? 0 : def.raid().soulPower() * eaten));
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
                    b.getString("enrage.message", "&4&l{name} 狂暴了！伤害大幅提高！"), phases, skills, raid(b.getConfigurationSection("raid"))));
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

    private static Raid raid(ConfigurationSection r) {
        if (r == null) {
            return null;
        }
        int min = Math.max(1, r.getInt("min-players", 2));
        return new Raid(min, Math.max(min, r.getInt("max-players", 10)), r.getDouble("health", 30000), r.getDouble("per-extra", 7000),
                r.getDouble("join-damage", 200), r.getDouble("solo-mult", 0.5), r.getInt("empty-after", 20) * 20,
                r.getDouble("empty-regen", 0.02), r.getString("hint", ""), r.getString("soul.mob", ""), r.getDouble("soul.heal", 0.02),
                r.getDouble("soul.power", 0.05), r.getInt("soul.max", 10),
                r.contains("skill-gap") ? (int) (r.getDouble("skill-gap") * 20) : -1);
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
                s.getInt("max", 6), s.getString("color", "red"), s);
    }

    // ---------- 认首领 ----------

    @EventHandler
    public void onSpawn(MythicMobSpawnEvent e) {
        Def d = defs.get(e.getMobType().getInternalName());
        if (d != null && e.getEntity() instanceof LivingEntity le) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (le.isValid()) {
                    fights.put(le.getUniqueId(), new Fight(le, d));
                    if (d.raid() != null && !d.raid().hint().isEmpty()) {
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            p.sendMessage(PvePlugin.c(d.raid().hint()));
                        }
                    }
                }
            });
        }
    }

    /**
     * 每 5 秒和 MythicMobs 的在场名单对一次，把重启前留下、随区块加载回来的首领接上。
     * 不能只靠区块加载事件：那一刻 MythicMobs 还没认回这只怪，会漏掉，首领就只剩普攻。
     */
    void rescan() {
        for (ActiveMob am : new ArrayList<>(MythicBukkit.inst().getMobManager().getActiveMobs())) {
            Def d = defs.get(am.getMobType());
            if (d != null && am.getEntity() != null && am.getEntity().getBukkitEntity() instanceof LivingEntity le
                    && le.isValid() && !fights.containsKey(le.getUniqueId())) {
                fights.put(le.getUniqueId(), new Fight(le, d));
            }
        }
    }

    @EventHandler
    public void onMythicDeath(MythicMobDeathEvent e) {
        Fight f = fights.remove(e.getEntity().getUniqueId());
        if (f != null) {
            report(f);
            cleanupAll(f);
            return;
        }
        UUID owner = addOwner.remove(e.getEntity().getUniqueId());
        if (owner != null) {
            Fight of = fights.get(owner);
            if (of != null) {
                of.adds.remove(e.getEntity().getUniqueId());
                pairBroken(of, e.getEntity().getUniqueId());
                of.minions.remove(e.getEntity().getUniqueId());
                of.souls.remove(e.getEntity().getUniqueId());
                if (of.wards.remove(e.getEntity().getUniqueId()) && of.wards.isEmpty()) {
                    tell(of, "&a&l护卫全倒了！", "&f" + of.def.name() + " 不再减伤，快打");
                }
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

    /** 塔里的首领房是方的，按方形算，站在墙角不会被拉回；世界首领的场地是圆的。 */
    private static boolean outside(Fight f, Location l) {
        double d = f.def.raid() != null ? flat(l, f.home) : Math.max(Math.abs(l.getX() - f.home.getX()), Math.abs(l.getZ() - f.home.getZ()));
        return d > f.def.arena() - 1;
    }

    private void tickFight(Fight f) {
        // 跑出场地就拉回中心
        Location bl = f.boss.getLocation();
        if (!f.hidden && (bl.getWorld() != f.home.getWorld() || outside(f, bl) || Math.abs(bl.getY() - f.home.getY()) > f.def.height())) {
            Location back = f.home.clone();
            back.setYaw(bl.getYaw());
            f.boss.teleport(back);
            f.boss.getWorld().spawnParticle(Particle.PORTAL, back.clone().add(0, 1, 0), 40, 0.5, 1, 0.5, 0.2, null, true);
        }
        if (f.def.raid() != null && !f.hidden && !f.shielded() && now % 10 == 0) {
            inside(f, f.boss, false); // 变大、冲锋后蹭进墙里的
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
        if (f.def.raid() != null && raidTick(f)) {
            return;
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
            pairTick(f);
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
        fieldTick(f);
        // 放招
        if (f.stunned() || f.hidden || players(f).isEmpty()) {
            return;
        }
        if (f.def.raid() != null && f.def.raid().sequential()) {
            if (now >= f.busyUntil && f.mirrorNeed <= 0) {
                Skill one = due(f, null);
                if (one != null) {
                    f.busyUntil = now + duration(f, one) + (long) (f.def.raid().gap() * f.haste);
                    cast(f, one);
                }
            }
            return;
        }
        Skill bg = f.shielded() || f.mirrorNeed > 0 ? null : due(f, true); // 背景招不占出招时间，和主招叠在一起
        if (bg != null) {
            cast(f, bg);
        }
        if (now < f.busyUntil) {
            return;
        }
        Skill sk = due(f, false);
        if (sk != null) {
            f.busyUntil = now + sk.warn() + 20;
            cast(f, sk);
        }
    }

    /** 这招从开始预警到场上完全没有它的危险，一共多少 tick。 */
    private static long duration(Fight f, Skill s) {
        ConfigurationSection c = s.raw();
        int n = Math.max(1, s.count());
        return s.warn() + switch (s.type()) {
            case "wave" -> (long) ((n - 1) * c.getDouble("gap", 1.6) * 20 + s.range() / c.getDouble("speed", 7) * 20);
            case "wall" -> (long) ((n - 1) * c.getDouble("gap", 3) * 20
                    + 2 * (f.shrink > 0 ? Math.min(s.range(), f.shrink) : s.range()) / c.getDouble("speed", 7) * 20);
            case "laser" -> (long) (c.getDouble("seconds", 8) * 20);
            case "tether" -> (long) (c.getDouble("seconds", 10) * 20);
            default -> 0;
        };
    }

    /** 到时间的招里等得最久的一个，顺便排好下一次。 */
    private Skill due(Fight f, Boolean background) {
        int here = f.def.raid() == null ? 0 : players(f).size();
        Skill best = null;
        long most = Long.MAX_VALUE;
        for (String s : f.def.phases().get(f.phase).skills()) {
            Long t = f.next.get(s);
            Skill sk = f.def.skills().get(s);
            if (t == null || t > now || t >= most || background != null && sk.raw().getBoolean("background", false) != background
                    || f.def.raid() != null && here < sk.raw().getInt("min-players", 1) // 人不够就做不到的招不放
                    || f.shielded() && ("mirror".equals(sk.type()) || "guard".equals(sk.type()) || "channel".equals(sk.type()))) {
                continue;
            }
            most = t;
            best = sk;
        }
        if (best != null) {
            f.next.put(best.id(), now + Math.max(40, (long) (best.every() * f.haste)));
        }
        return best;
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
                f.pairWindow = (int) (a.getDouble("pair-window", 0) * 20);
                f.pairWindowSolo = (int) (a.getDouble("pair-window-solo", 0) * 20);
                f.pairIndex.clear();
                f.pairPending.clear();
                f.pairSpots.clear();
                for (Map<?, ?> m : a.getMapList("mobs")) {
                    String id = String.valueOf(m.get("id"));
                    Object at = m.get("at");
                    if (at instanceof List<?> pts) {
                        for (Object o : pts) {
                            if (o instanceof List<?> xyz && xyz.size() >= 3) {
                                Location spot = f.home.clone().add(((Number) xyz.get(0)).doubleValue(), ((Number) xyz.get(1)).doubleValue(), ((Number) xyz.get(2)).doubleValue());
                                UUID u = spawnAdd(f, id, spot, true);
                                if (f.pairWindow > 0 && u != null) {
                                    f.pairMob = id;
                                    f.pairIndex.put(u, f.pairSpots.size());
                                    f.pairSpots.add(spot);
                                }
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
            case "shrink" -> {
                f.shrink = a.getDouble("radius", 24);
                f.shrinkDamage = a.getDouble("damage", 0.08);
                tell(f, a.getString("title", "&4&l场地在缩小！"), a.getString("subtitle", "&f待在红圈里面，圈外每秒掉血"));
            }
            case "haste" -> f.haste = a.getDouble("mult", 0.8);
            default -> plugin.getLogger().warning("bosses.yml 未知阶段动作：" + type);
        }
    }

    private void spawnAdd(Fight f, String id, Location l) {
        spawnAdd(f, id, l, true);
    }

    private UUID spawnAdd(Fight f, String id, Location l, boolean shield) {
        try {
            ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(id, l);
            if (am != null && am.getEntity() != null) {
                UUID u = am.getEntity().getUniqueId();
                (shield ? f.adds : f.minions).add(u);
                addOwner.put(u, f.boss.getUniqueId());
                if (f.def.raid() != null && Bukkit.getEntity(u) instanceof LivingEntity le) {
                    le.setMaximumNoDamageTicks(0);
                    if (!shield && le.hasAI()) {
                        inside(f, le, true); // 首领贴着墙召唤时别刷进墙里或场地外
                    }
                }
                return u;
            } else {
                plugin.getLogger().warning("bosses.yml 召唤的怪不存在：" + id);
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("召唤 " + id + " 失败：" + ex);
        }
        return null;
    }

    /** 身体卡进方块（或刷到场地外）时往场地中心挪到能站的地方。 */
    private void inside(Fight f, LivingEntity le, boolean spawned) {
        Location l = le.getLocation();
        boolean out = spawned && flat(l, f.home) > f.def.arena() - 4;
        if (!out && !blocked(le, l)) {
            return;
        }
        double d = flat(l, f.home);
        Vector v = flatDir(l, f.home);
        for (double i = out ? d - f.def.arena() + 4 : 0.5; i < d; i += 0.5) {
            Location to = ground(l.clone().add(v.clone().multiply(i)).add(0, 0.5, 0));
            to.setYaw(l.getYaw());
            if (Math.abs(to.getY() - f.home.getY()) < 3 && !blocked(le, to)) {
                le.teleport(to);
                return;
            }
        }
    }

    private void cleanupAdds(Fight f) {
        cleanup(f.adds);
        f.pairIndex.clear();
        f.pairPending.clear();
        f.shieldUntil = 0;
    }

    private void cleanupAll(Fight f) {
        cleanupAdds(f);
        cleanup(f.minions);
        cleanup(f.clones);
        cleanup(f.souls);
        f.wards.clear();
        f.mirrorNeed = 0;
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
                    + " &f玩家 " + players(f).size() + (f.def.raid() == null ? "" : " 出力 " + f.raiders)
                    + " 血 " + Math.round(f.boss.getHealth()) + "/" + Math.round(f.boss.getAttribute(Attribute.MAX_HEALTH) == null ? 0 : f.boss.getAttribute(Attribute.MAX_HEALTH).getValue())
                    + (f.hpFactor < 1 ? "（受伤 ×" + String.format("%.2f", f.hpFactor) + "）" : ""));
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
            plugin.getLogger().info("[首领调试] " + f.def.mobId() + " 放 " + s.id() + " @" + now);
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
            case "soak" -> soak(f, s, ps, col);
            case "polarity" -> polarity(f, s, ps);
            case "cage" -> cage(f, s, ps);
            case "channel" -> channel(f, s);
            case "wave" -> wave(f, s, col);
            case "wall" -> wall(f, s, col);
            case "laser" -> laser(f, s, col);
            case "tether" -> tether(f, s, ps);
            case "guard" -> guard(f, s);
            case "mirror" -> mirror(f, s);
            case "listen" -> listen(f, s, ps, col);
            case "gravity" -> gravity(f, s, col);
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
            Location safeEnd = f.boss.getLocation();
            for (double i = 0; i <= len; i += 0.5) {
                Location l = from.clone().add(dir.clone().multiply(i));
                if (!blocked(f.boss, l)) {
                    safeEnd = l;
                } else if (i > 0) {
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
            Location to = room(f.boss, spot[0]);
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

    /** 听声辨位：warn 秒内谁动静最大就轰谁；蹲着不动没有动静。全场都安静时首领扑空，瘫痪 stun 秒。 */
    private void listen(Fight f, Skill s, List<Player> ps, Color col) {
        int grace = Math.min(20, s.warn() / 3); // 先给一秒反应
        double limit = s.raw().getDouble("noise", 1.5);
        Map<UUID, Location> was = new HashMap<>();
        Map<UUID, Double> noise = new HashMap<>();
        f.boss.setAI(false);
        for (Player p : ps) {
            if (s.darkness()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, s.warn() + 20, 0, false, false));
            }
            title(p, "&3&l它在听……", "&f蹲下别动，也别出手", s.warn());
        }
        telegraph(s.warn(), t -> {
            if (t < grace) {
                return;
            }
            f.noise = noise;
            for (Player p : players(f)) {
                Location l = p.getLocation();
                Location o = was.put(p.getUniqueId(), l);
                if (o != null && o.getWorld() == l.getWorld() && !p.isSneaking()) {
                    noise.merge(p.getUniqueId(), Math.min(2, o.distance(l)) * (p.isSprinting() ? 1.5 : 1), Double::sum);
                }
                double n = noise.getOrDefault(p.getUniqueId(), 0.0);
                if (t % 10 == 0) {
                    p.sendActionBar(PvePlugin.c(n >= limit ? "&c动静太大了，它听见你了！" : "&a它还没听见你"));
                    p.playSound(l, Sound.ENTITY_WARDEN_HEARTBEAT, 1f, n >= limit ? 1.4f : 0.8f);
                }
            }
            ring(f.boss.getLocation().add(0, 0.2, 0), 1 + (t % 20) * 0.4, col, 1f);
        }, () -> {
            f.noise = null;
            if (!f.boss.isValid() || f.boss.isDead()) {
                return;
            }
            if (!f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            List<Player> loud = new ArrayList<>();
            for (Player p : players(f)) {
                if (noise.getOrDefault(p.getUniqueId(), 0.0) >= limit) {
                    loud.add(p);
                }
            }
            loud.sort((a, b) -> Double.compare(noise.get(b.getUniqueId()), noise.get(a.getUniqueId())));
            if (loud.isEmpty()) {
                double sec = s.raw().getDouble("stun", 0);
                if (sec > 0 && !f.shielded()) {
                    tell(f, "&a&l它什么都没听见！", "&f" + f.def.name() + " 愣住 " + trim(sec) + " 秒，快打");
                    stun(f, sec, s.raw().getDouble("stun-mult", 1.2));
                }
                return;
            }
            for (Player p : loud.subList(0, Math.min(Math.max(1, s.count()), loud.size()))) {
                Location a = eye(f.boss);
                Location b = p.getEyeLocation();
                Vector step = b.toVector().subtract(a.toVector());
                int n = (int) Math.max(1, step.length());
                step.multiply(1.0 / n);
                for (int i = 1; i <= n; i++) {
                    a.getWorld().spawnParticle(Particle.SONIC_BOOM, a.clone().add(step.clone().multiply(i)), 1, 0, 0, 0, 0, null, true);
                }
                a.getWorld().playSound(a, Sound.ENTITY_WARDEN_SONIC_BOOM, 2f, 1f);
                hurt(p, s.damage(), f);
                knock(p, f.boss.getLocation(), s.knock());
            }
        });
    }

    /** 引力：先把全场往首领身边拖，松手后剩下的时间跑出圈，到时间爆开。 */
    private void gravity(Fight f, Skill s, Color col) {
        int drag = (int) (s.raw().getDouble("drag", 1.5) * 20);
        f.boss.setAI(false);
        Location c = ground(f.boss.getLocation());
        c.getWorld().playSound(c, Sound.BLOCK_PORTAL_TRIGGER, 1.2f, 1.6f);
        telegraph(s.warn(), t -> {
            ring(c, s.radius(), col, 1.4f);
            if (t < drag) {
                for (Player p : players(f)) {
                    double d = flat(p.getLocation(), c);
                    if (d > 2) {
                        Vector v = flatDir(p.getLocation(), c).multiply(Math.min(0.55, 0.12 + d * 0.04));
                        p.setVelocity(v.setY(p.isOnGround() ? 0.08 : Math.min(0, p.getVelocity().getY())));
                    }
                }
                ring(c, Math.max(0.5, s.radius() * 2 * (1 - (double) t / drag)), col, 1f);
            } else {
                if (t - drag < 2) {
                    for (Player p : players(f)) {
                        p.sendActionBar(PvePlugin.c("&c&l快跑出圈，要爆了！"));
                    }
                }
                c.getWorld().spawnParticle(Particle.REVERSE_PORTAL, c.clone().add(0, 1, 0), 12, 0.6, 0.8, 0.6, 0.05, null, true);
            }
        }, () -> {
            if (!f.boss.isValid() || f.boss.isDead()) {
                return;
            }
            if (!f.stunned() && !f.shielded()) {
                f.boss.setAI(true);
            }
            c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c.clone().add(0, 0.5, 0), 2, 1, 0, 1, 0, null, true);
            c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.6f);
            for (Player p : players(f)) {
                if (flat(p.getLocation(), c) <= s.radius()) {
                    hurt(p, s.damage(), f);
                    knock(p, c, s.knock());
                }
            }
        });
    }

    // ---------- 讨伐首领的新招（12-24） ----------

    /** 这场还在打。 */
    private boolean live(Fight f) {
        return f.boss.isValid() && !f.boss.isDead() && fights.get(f.boss.getUniqueId()) == f;
    }

    /** 场上一直在的东西：护卫回血、缩圈。 */
    private void fieldTick(Fight f) {
        f.wards.removeIf(u -> {
            Entity e = Bukkit.getEntity(u);
            return e == null || !e.isValid() || e.isDead();
        });
        if (!f.wards.isEmpty()) {
            if (now % 20 == 0) {
                heal(f, f.wardRegen * f.wards.size());
            }
            if (now % 6 == 0) {
                for (UUID u : f.wards) {
                    Entity e = Bukkit.getEntity(u);
                    if (e != null) {
                        line(e.getLocation().add(0, 1.4, 0), f.boss.getLocation().add(0, 2, 0), color("gold"), 0.8f, 0.7);
                    }
                }
            }
        }
        if (f.def.raid() != null && now % 20 == 0) {
            for (UUID u : f.minions) {
                if (Bukkit.getEntity(u) instanceof LivingEntity le && le.isValid() && le.hasAI()) {
                    inside(f, le, false);
                }
            }
        }
        if (f.shrink > 0) {
            if (now % 10 == 0) {
                ring(f.home.clone().add(0, 0.2, 0), f.shrink, color("red"), 2f);
            }
            if (now % 20 == 0) {
                String was = f.last;
                f.last = "缩圈";
                for (Player p : players(f)) {
                    if (flat(p.getLocation(), f.home) > f.shrink) {
                        hurt(p, f.shrinkDamage, f);
                        p.sendActionBar(PvePlugin.c("&c&l你在圈外！快回到红圈里"));
                    }
                }
                f.last = was;
            }
        }
    }

    /** 记成这招打中的（背景招和主招会叠在一起，不能只看最后放的是哪招）。 */
    private void hurtBy(Player p, double pct, Fight f, Skill s) {
        String was = f.last;
        f.last = s.id();
        hurt(p, pct, f);
        f.last = was;
    }

    /** 圣光浪潮：一圈圈光环贴地往外扩，碰到时跳起来就没事。 */
    private void wave(Fight f, Skill s, Color col) {
        double speed = s.raw().getDouble("speed", 7) / 10; // 每 2 tick 走几格
        int gap = (int) (s.raw().getDouble("gap", 1.6) * 20);
        Location c = ground(f.boss.getLocation());
        for (Player p : players(f)) {
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.2f, 1.6f);
        }
        new BukkitRunnable() {
            int t = -s.warn();
            final List<Set<UUID>> done = new ArrayList<>();

            @Override
            public void run() {
                if (!live(f)) {
                    cancel();
                    return;
                }
                if (t < 0) {
                    ring(c, 1.5 + (-t % 10) * 0.1, col, 1.6f);
                    t += 2;
                    return;
                }
                boolean any = false;
                for (int k = 0; k < Math.max(1, s.count()); k++) {
                    int age = t - k * gap;
                    double r = 1 + age / 2.0 * speed;
                    if (age < 0) {
                        any = true;
                        continue;
                    }
                    if (r > s.range()) {
                        continue;
                    }
                    any = true;
                    while (done.size() <= k) {
                        done.add(new HashSet<>());
                    }
                    ring(c, r, col, 1.8f);
                    for (Player p : players(f)) {
                        Location l = p.getLocation();
                        if (Math.abs(flat(l, c) - r) <= 0.3 + speed / 2 && l.getY() - c.getY() < 0.35 && l.getY() - c.getY() > -2
                                && done.get(k).add(p.getUniqueId())) {
                            hurtBy(p, s.damage(), f, s);
                            knock(p, c, s.knock());
                        }
                    }
                }
                if (!any) {
                    cancel();
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** 剑墙：一排光剑从场地一边推到另一边，只有一个缺口能过。 */
    private void wall(Fight f, Skill s, Color col) {
        double speed = s.raw().getDouble("speed", 7) / 10;
        double half = s.raw().getDouble("gap-width", 5) / 2;
        double reach = f.shrink > 0 ? Math.min(s.range(), f.shrink) : s.range();
        int n = Math.max(1, s.count());
        Vector[] dir = new Vector[n];
        double[] hole = new double[n];
        int turn = rnd.nextInt(4);
        for (int i = 0; i < n; i++) {
            dir[i] = rotate(new Vector(0, 0, 1), Math.PI / 2 * ((turn + i * 2) % 4)); // 第二面从对面来
            hole[i] = (rnd.nextDouble() * 2 - 1) * reach * 0.55;
        }
        Location c = f.home.clone();
        c.setY(ground(f.home).getY());
        for (int i = 0; i < n; i++) {
            log(f, String.format("剑墙 %d 朝 %.0f,%.0f 缺口 %.1f", i + 1, dir[i].getX(), dir[i].getZ(), hole[i]));
        }
        int gap = (int) (s.raw().getDouble("gap", 3) * 20);
        new BukkitRunnable() {
            int t = 0;
            final Set<String> done = new HashSet<>();

            @Override
            public void run() {
                if (!live(f)) {
                    cancel();
                    return;
                }
                boolean any = false;
                for (int k = 0; k < n; k++) {
                    int age = t - k * gap;
                    if (age < 0) {
                        any = true;
                        continue;
                    }
                    double at = -reach + Math.max(0, age - s.warn()) / 2.0 * speed;
                    if (at > reach) {
                        continue;
                    }
                    any = true;
                    Vector side = new Vector(-dir[k].getZ(), 0, dir[k].getX());
                    Location mid = c.clone().add(dir[k].clone().multiply(at));
                    if (t % 4 == 0) {
                        for (double x = -reach; x <= reach; x += 1) {
                            boolean open = Math.abs(x - hole[k]) <= half;
                            Location l = mid.clone().add(side.clone().multiply(x));
                            dust(l.clone().add(0, 0.3, 0), open ? color("green") : col, 1.8f);
                            if (!open) {
                                dust(l.clone().add(0, 1.3, 0), col, 1.4f);
                                dust(l.add(0, 2.2, 0), Color.WHITE, 1f);
                            }
                        }
                        // 缺口的路线一直画在地上，好提前跑过去
                        for (double d = at; d <= reach; d += 3) {
                            Location l = c.clone().add(dir[k].clone().multiply(d)).add(side.clone().multiply(hole[k]));
                            dust(l.clone().add(side.clone().multiply(half)).add(0, 0.2, 0), color("green"), 1.2f);
                            dust(l.subtract(side.clone().multiply(half)).add(0, 0.2, 0), color("green"), 1.2f);
                        }
                    }
                    if (age < s.warn()) {
                        continue;
                    }
                    for (Player p : players(f)) {
                        Vector v = p.getLocation().toVector().subtract(c.toVector());
                        double d = v.getX() * dir[k].getX() + v.getZ() * dir[k].getZ();
                        double x = v.getX() * side.getX() + v.getZ() * side.getZ();
                        if (Math.abs(d - at) <= 0.4 + speed / 2 && Math.abs(x) <= reach && Math.abs(x - hole[k]) > half + 0.3
                                && v.getY() < 3 && done.add(k + ":" + p.getUniqueId())) {
                            hurtBy(p, s.damage(), f, s);
                            p.setVelocity(dir[k].clone().multiply(Math.max(0.2, s.knock())).setY(0.35));
                        }
                    }
                }
                if (!any) {
                    cancel();
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** 十字光刃：几道光从首领身上射出来绕圈转，跟着转或者躲在外面。 */
    private void laser(Fight f, Skill s, Color col) {
        int arms = Math.max(1, s.count());
        double seconds = s.raw().getDouble("seconds", 8);
        double turn = Math.toRadians(s.raw().getDouble("turn", 40)) / 10 * (rnd.nextBoolean() ? 1 : -1); // 每 2 tick 转多少
        double off = rnd.nextDouble() * Math.PI;
        Location c = ground(f.boss.getLocation());
        new BukkitRunnable() {
            int t = 0;
            final Map<UUID, Integer> last = new HashMap<>();

            @Override
            public void run() {
                if (!live(f) || f.shielded() || t > s.warn() + seconds * 20) {
                    cancel();
                    return;
                }
                boolean hot = t >= s.warn();
                double a = off + (hot ? (t - s.warn()) / 2.0 * turn : 0);
                for (int k = 0; k < arms; k++) {
                    Vector d = rotate(new Vector(0, 0, 1), a + Math.PI * 2 * k / arms);
                    for (double r = 1.5; r <= s.range(); r += hot ? 0.8 : 1.6) {
                        dust(c.clone().add(d.clone().multiply(r)).add(0, 0.8, 0), hot ? col : Color.WHITE, hot ? 1.9f : 0.9f);
                    }
                    if (!hot) {
                        continue;
                    }
                    for (Player p : players(f)) {
                        Vector v = p.getLocation().toVector().subtract(c.toVector());
                        double y = v.getY();
                        double along = v.getX() * d.getX() + v.getZ() * d.getZ();
                        double across = Math.abs(v.getX() * -d.getZ() + v.getZ() * d.getX());
                        if (along > 1 && along <= s.range() && across <= s.radius() && y > -2 && y < 2.5 && t - last.getOrDefault(p.getUniqueId(), -99) >= 20) {
                            last.put(p.getUniqueId(), t);
                            hurtBy(p, s.damage(), f, s);
                        }
                    }
                }
                if (hot && t % 10 == 0) {
                    c.getWorld().playSound(c, Sound.BLOCK_BEACON_AMBIENT, 2f, 1.8f);
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** 同命锁链：两两连在一起，金链要靠近，紫链要拉开，做不到就每秒掉血。 */
    private void tether(Fight f, Skill s, List<Player> ps) {
        List<Player> copy = new ArrayList<>(ps);
        java.util.Collections.shuffle(copy, rnd);
        int time = (int) (s.raw().getDouble("seconds", 10) * 20);
        for (int i = 0; i + 1 < copy.size(); i += 2) {
            Player a = copy.get(i);
            Player b = copy.get(i + 1);
            boolean close = rnd.nextBoolean();
            double limit = close ? s.raw().getDouble("near", 6) : s.raw().getDouble("far", 12);
            for (Player p : List.of(a, b)) {
                title(p, close ? "&6&l金链：靠近 " + (p == a ? b : a).getName() : "&5&l紫链：远离 " + (p == a ? b : a).getName(),
                        "&f" + trim(limit) + (close ? " 格以内" : " 格以外") + "，坚持 " + time / 20 + " 秒", 60);
                p.playSound(p.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.6f);
            }
            new BukkitRunnable() {
                int t = -s.warn();

                @Override
                public void run() {
                    if (!live(f) || t > time || !a.isValid() || !b.isValid() || a.isDead() || b.isDead() || a.getWorld() != b.getWorld()
                            || a.getWorld() != f.home.getWorld()) {
                        cancel();
                        return;
                    }
                    double d = flat(a.getLocation(), b.getLocation());
                    boolean ok = close ? d <= limit : d >= limit;
                    if (t % 4 == 0) {
                        line(a.getLocation().add(0, 1, 0), b.getLocation().add(0, 1, 0), ok ? color(close ? "gold" : "purple") : color("red"), 1.2f, 0.6);
                    }
                    if (t > 0 && t % 20 == 0 && !ok) {
                        for (Player p : List.of(a, b)) {
                            hurtBy(p, s.damage(), f, s);
                            p.sendActionBar(PvePlugin.c(close ? "&c&l太远了，靠近队友！" : "&c&l太近了，拉开距离！"));
                        }
                    }
                    t += 2;
                }
            }.runTaskTimer(plugin, 0L, 2L);
        }
    }

    /** 召唤护卫：活着时首领大幅减伤并持续回血。 */
    private void guard(Fight f, Skill s) {
        if (!f.wards.isEmpty()) {
            return; // 上一批还没打完
        }
        f.wardReduce = s.raw().getDouble("reduce", 0.7);
        f.wardRegen = s.raw().getDouble("regen", 0.002);
        int extra = Math.max(0, players(f).size() - 2) / 2; // 每多两个人多一只
        int n = s.mobs().size() + Math.min(s.raw().getInt("extra", 3), extra);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            Location at = ground(f.boss.getLocation().add(Math.cos(a) * s.radius(), 0.5, Math.sin(a) * s.radius()));
            UUID u = spawnAdd(f, s.mobs().get(i % s.mobs().size()), at, false);
            if (u != null) {
                f.wards.add(u);
                at.getWorld().strikeLightningEffect(at);
            }
        }
        tell(f, s.title().isEmpty() ? "&6&l护驾！" : s.title(), "&f护卫活着时他减伤 " + Math.round(f.wardReduce * 100) + "% 还会回血，先打护卫");
    }

    /** 真假圣骑士：真身和假身站成一圈，真身脚下有金圈。打错会炸，时限内打够真身他就瘫痪。 */
    private void mirror(Fight f, Skill s) {
        if (s.mobs().isEmpty()) {
            return;
        }
        int n = Math.max(2, s.count());
        int real = rnd.nextInt(n);
        double off = rnd.nextDouble() * Math.PI * 2;
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        f.mirrorDealt = 0;
        f.mirrorNeed = (mh == null ? 1000 : mh.getValue()) * s.raw().getDouble("need", 0.01);
        f.mirrorHurt = s.damage();
        double health = f.boss.getHealth();
        for (int i = 0; i < n; i++) {
            double a = off + Math.PI * 2 * i / n;
            Location at = ground(f.home.clone().add(Math.cos(a) * s.radius(), 0.5, Math.sin(a) * s.radius()));
            at.setDirection(flatDir(at, f.home));
            at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1.5, 0), 40, 0.6, 1.2, 0.6, 0.02, null, true);
            if (i == real) {
                f.boss.setAI(false);
                f.boss.teleport(room(f.boss, at));
                continue;
            }
            UUID u = spawnAdd(f, s.mobs().get(0), at, false);
            if (u == null) {
                continue;
            }
            f.minions.remove(u);
            f.clones.add(u);
            if (Bukkit.getEntity(u) instanceof LivingEntity le) {
                AttributeInstance sc = le.getAttribute(Attribute.SCALE);
                if (sc != null) {
                    sc.setBaseValue(base(f.boss, Attribute.SCALE));
                }
                AttributeInstance h = le.getAttribute(Attribute.MAX_HEALTH);
                if (h != null && mh != null) {
                    h.setBaseValue(mh.getValue());
                    le.setHealth(Math.max(1, Math.min(h.getValue(), health)));
                }
            }
        }
        tell(f, s.title().isEmpty() ? "&d&l哪个才是真的？" : s.title(), "&f真身脚下有金圈，打错会炸");
        f.boss.getWorld().playSound(f.home, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 3f, 0.7f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                boolean won = f.mirrorDealt >= f.mirrorNeed;
                if (!live(f) || f.shielded() || won || t >= s.warn()) {
                    cancel();
                    int left = f.clones.size();
                    cleanup(f.clones);
                    f.mirrorNeed = 0;
                    if (!live(f) || f.shielded()) {
                        return;
                    }
                    unroot(f);
                    log(f, "分身 " + (won ? "找到真身" : "超时，剩 " + left));
                    f.busyUntil = now + 20;
                    if (won) {
                        double st = s.raw().getDouble("stun", 5);
                        stun(f, st, s.raw().getDouble("stun-mult", 1.3));
                        tell(f, "&a&l识破了！", "&f" + f.def.name() + " 瘫痪 " + trim(st) + " 秒，快打");
                        return;
                    }
                    tell(f, "&4&l没找出真身！", "&c所有分身一起爆开");
                    for (Player p : players(f)) {
                        hurtBy(p, s.raw().getDouble("fail-damage", 0.6), f, s);
                    }
                    return;
                }
                if (t % 4 == 0) {
                    ring(f.boss.getLocation().add(0, 0.1, 0), 1.6, color("gold"), 1.3f);
                    for (UUID u : f.clones) {
                        Entity e = Bukkit.getEntity(u);
                        if (e != null) {
                            ring(e.getLocation().add(0, 0.1, 0), 1.6, color("purple"), 1.3f);
                        }
                    }
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    // ---------- 多人讨伐 ----------

    private static double base(LivingEntity le, Attribute a) {
        AttributeInstance i = le.getAttribute(a);
        return i == null ? 1 : i.getBaseValue();
    }

    /** 按出力人数定血量，保持当前血量比例。 */
    private static void applyHealth(Fight f) {
        Raid r = f.def.raid();
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        if (r == null || mh == null) {
            return;
        }
        int n = Math.max(r.minPlayers(), Math.min(r.maxPlayers(), f.raiders));
        double want = r.health() + r.perExtra() * (n - r.minPlayers());
        double frac = Math.min(1, f.boss.getHealth() / mh.getValue());
        mh.setBaseValue(want);
        double got = mh.getValue();
        f.hpFactor = got < want ? got / want : 1;
        f.boss.setHealth(Math.max(1, Math.min(got, got * frac)));
    }

    /** 场内没人就慢慢回血，回满后整场重来。返回 true 表示这一轮不用再往下走。 */
    private boolean raidTick(Fight f) {
        Raid r = f.def.raid();
        List<Player> ps = players(f);
        if (!ps.isEmpty()) {
            f.emptySince = -1;
            if (ps.size() == 1 && f.raiders < 2 && !f.dealt.isEmpty() && (now - f.start) % 600 == 20) {
                tell(f, "&c&l一个人撼动不了他", "&f至少要 " + r.minPlayers() + " 个人一起讨伐，快叫队友");
            }
            return false;
        }
        if (f.emptySince < 0) {
            f.emptySince = now;
        }
        if (f.dealt.isEmpty() || now - f.emptySince < r.emptyAfter()) {
            return false;
        }
        if (now % 20 != 0) {
            return true;
        }
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? f.boss.getHealth() : mh.getValue();
        f.boss.setHealth(Math.min(max, f.boss.getHealth() + max * r.emptyRegen()));
        if (f.boss.getHealth() >= max - 0.5) {
            reset(f);
        }
        return true;
    }

    private void reset(Fight f) {
        cleanupAll(f);
        f.boss.setAI(true);
        AttributeInstance sp = f.boss.getAttribute(Attribute.MOVEMENT_SPEED);
        if (sp != null) {
            sp.setBaseValue(f.baseSpeed);
        }
        AttributeInstance sc = f.boss.getAttribute(Attribute.SCALE);
        if (sc != null) {
            sc.setBaseValue(f.baseScale);
        }
        f.boss.removePotionEffect(PotionEffectType.SPEED);
        f.phase = 0;
        f.enraged = false;
        f.stunUntil = 0;
        f.raiders = 0;
        f.dealt.clear();
        f.eaten = 0;
        f.shrink = 0;
        f.haste = 1;
        f.deaths.clear();
        f.blessed.clear();
        f.next.clear();
        f.start = now;
        applyHealth(f);
        f.schedulePhase();
        log(f, "场内没人，已回满血重来");
    }

    private void log(Fight f, String m) {
        if (debug) {
            plugin.getLogger().info("[首领调试] " + f.def.mobId() + " " + m);
        }
    }

    private void unroot(Fight f) {
        if (f.boss.isValid() && !f.stunned() && !f.shielded()) {
            f.boss.setAI(true);
        }
    }

    private void stun(Fight f, double seconds, double mult) {
        if (seconds <= 0 || f.shielded()) {
            return;
        }
        f.stunUntil = now + (long) (seconds * 20);
        f.stunMult = mult;
        f.boss.setAI(false);
    }

    private static void title(Player p, String t, String sub, int ticks) {
        p.showTitle(Title.title(PvePlugin.c(t), PvePlugin.c(sub),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ofMillis(300))));
    }

    /** 成对的柱子：对角两根要在限定时间内先后打碎，否则先碎的会重新立起来。 */
    private void pairBroken(Fight f, UUID u) {
        Integer i = f.pairIndex.remove(u);
        if (i == null || !f.shielded()) {
            return;
        }
        int mate = f.pairSpots.size() - 1 - i;
        if (f.pairPending.remove(mate) != null || !f.pairIndex.containsValue(mate)) {
            log(f, "一对柱子碎了");
            tell(f, "&a&l一对圣光柱碎了！", f.adds.isEmpty() ? "" : "&f还剩另一对");
            return;
        }
        int window = players(f).size() < 2 ? Math.max(f.pairWindow, f.pairWindowSolo) : f.pairWindow; // 一个人来不及跑两头
        f.pairPending.put(i, now + window);
        tell(f, "&e&l快打对角那根！", "&f" + window / 20 + " 秒内不打碎，这根会重新立起来");
    }

    private void pairTick(Fight f) {
        for (Integer i : new ArrayList<>(f.pairPending.keySet())) {
            int mate = f.pairSpots.size() - 1 - i;
            if (now % 4 == 0) {
                line(f.pairSpots.get(i).clone().add(0, 1.5, 0), f.pairSpots.get(mate).clone().add(0, 1.5, 0), color("gold"), 1f, 1.5);
            }
            if (now >= f.pairPending.get(i)) {
                f.pairPending.remove(i);
                UUID u = spawnAdd(f, f.pairMob, f.pairSpots.get(i), true);
                if (u != null) {
                    f.pairIndex.put(u, i);
                }
                log(f, "柱子重新立起");
                tell(f, "&c&l圣光柱又立起来了！", "&f对角两根要差不多同时打碎");
            }
        }
    }

    /**
     * 分担：一个人被点名，圈跟着他走，圈里的人平摊伤害，没进圈的人重伤。
     * 照提示站在圈里的人不会被这招打死；场上只有一个人时按 solo-damage 算。放这招时首领站着不动。
     */
    private void soak(Fight f, Skill s, List<Player> ps, Color col) {
        Player m = ps.get(rnd.nextInt(ps.size()));
        boolean alone = ps.size() == 1;
        m.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, s.warn() + 10, 0, false, false));
        for (Player p : ps) {
            title(p, p == m ? "&6&l圣裁落在你身上！" : "&6&l进 " + m.getName() + " 的金圈！",
                    alone ? "&f只有你一个人，站稳硬扛，扛得住" : p == m ? "&f原地等队友进圈一起扛" : "&f一起分担，没进圈的人会重伤", s.warn());
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1.5f, 0.6f);
        }
        f.boss.setAI(false);
        telegraph(s.warn(), t -> {
            Location c = ground(m.getLocation());
            ring(c, s.radius(), col, 1.6f);
            ring(c, Math.max(0.3, s.radius() * (1 - (double) t / s.warn())), Color.WHITE, 1f);
            for (double y = 1; y < 8; y += 1) {
                dust(c.clone().add(0, y, 0), col, 1.2f);
            }
        }, () -> {
            unroot(f);
            if (!live(f) || !m.isValid() || m.isDead() || m.getWorld() != f.home.getWorld()) {
                return;
            }
            Location c = m.getLocation();
            List<Player> in = new ArrayList<>();
            List<Player> all = players(f);
            for (Player p : all) {
                if (flat(p.getLocation(), c) <= s.radius() && Math.abs(p.getLocation().getY() - c.getY()) < 4) {
                    in.add(p);
                }
            }
            c.getWorld().strikeLightningEffect(c);
            c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c, 1, 0, 0, 0, 0, null, true);
            log(f, "圣裁 " + in.size() + " 人分担，" + (all.size() - in.size()) + " 人没进圈");
            double each = all.size() == 1 ? s.raw().getDouble("solo-damage", 0.5)
                    : Math.max(s.raw().getDouble("min-each", 0.15), s.damage() / Math.max(1, in.size()));
            f.blessMult = s.raw().getDouble("bless-mult", 1.25);
            int bless = (int) (s.raw().getDouble("bless", 10) * 20);
            for (Player p : all) {
                if (!in.contains(p)) {
                    if (ps.contains(p)) { // 中途回场的不算
                        hurtBy(p, s.raw().getDouble("skip-damage", 0.75), f, s);
                        p.sendActionBar(PvePlugin.c("&c&l你没进金圈，被圣裁波及了"));
                    }
                    continue;
                }
                hurtSafe(p, each, f, s);
                if (in.size() > 1) {
                    f.blessed.put(p.getUniqueId(), now + bless);
                    p.sendActionBar(PvePlugin.c("&e一起扛住了！" + bless / 20 + " 秒内对首领伤害 ×" + trim(f.blessMult)));
                }
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1, false, true));
            }
        });
    }

    /** 照提示做的人挨的伤害：再重也留 1 颗心。 */
    private void hurtSafe(Player p, double pct, Fight f, Skill s) {
        AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 20 : mh.getValue();
        double most = (p.getHealth() + p.getAbsorptionAmount() - 2) / (max * f.mult());
        hurtBy(p, Math.min(pct, most), f, s);
    }

    /** 光暗双印：每人分到一种印记，要站进对应的圈；两个圈都得有人。 */
    private void polarity(Fight f, Skill s, List<Player> ps) {
        if (s.points().size() < 2) {
            return;
        }
        List<Player> copy = new ArrayList<>(ps);
        java.util.Collections.shuffle(copy, rnd);
        int flip = rnd.nextInt(2);
        Location[] c = {ground(f.home.clone().add(s.points().get(flip)[0], s.points().get(flip)[1], s.points().get(flip)[2])),
                ground(f.home.clone().add(s.points().get(1 - flip)[0], s.points().get(1 - flip)[1], s.points().get(1 - flip)[2]))};
        Color[] cols = {color("gold"), color("purple")};
        log(f, "双印开始 光圈在" + (c[0].getX() < f.home.getX() ? "西" : "东"));
        Map<UUID, Integer> mark = new HashMap<>();
        for (int i = 0; i < copy.size(); i++) {
            Player p = copy.get(i);
            mark.put(p.getUniqueId(), i % 2);
            title(p, i % 2 == 0 ? "&e&l光之印" : "&5&l暗之印", i % 2 == 0 ? "&f站进&e金色&f的圈" : "&f站进&5紫色&f的圈", s.warn());
            p.playSound(p.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, i % 2 == 0 ? 1.6f : 0.6f);
        }
        if (s.root()) {
            f.boss.setAI(false);
        }
        telegraph(s.warn(), t -> {
            for (int k = 0; k < 2; k++) {
                ring(c[k], s.radius(), cols[k], 1.6f);
                for (double y = 0.5; y < 6; y += 1) {
                    dust(c[k].clone().add(0, y, 0), cols[k], 1.4f);
                }
            }
            for (Player p : copy) {
                if (p.isValid()) {
                    dust(p.getLocation().add(0, 2.4, 0), cols[mark.get(p.getUniqueId())], 1.6f);
                }
            }
        }, () -> {
            unroot(f);
            boolean[] manned = new boolean[2];
            boolean[] owners = new boolean[2]; // 这种印记的人还在不在场；倒下或离场了就不算这个圈
            List<Player> wrong = new ArrayList<>();
            List<Player> all = players(f);
            for (Player p : all) {
                Integer k = mark.get(p.getUniqueId());
                if (k == null) {
                    continue; // 中途进场的不算
                }
                owners[k] = true;
                if (flat(p.getLocation(), c[k]) <= s.radius() + 0.3) {
                    manned[k] = true;
                } else {
                    wrong.add(p);
                }
            }
            f.boss.getWorld().playSound(f.boss.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 2f, 0.7f);
            log(f, "双印 站错 " + wrong.size() + " 人，光圈" + (manned[0] ? "有人" : "没人") + " 暗圈" + (manned[1] ? "有人" : "没人"));
            if ((manned[0] || !owners[0]) && (manned[1] || !owners[1])) {
                wrong.forEach(p -> hurt(p, s.damage(), f));
                if (wrong.isEmpty() && manned[0] && manned[1]) {
                    double st = s.raw().getDouble("stun", 4);
                    stun(f, st, s.raw().getDouble("stun-mult", 1.3));
                    tell(f, "&a&l光暗归位！", "&f" + f.def.name() + " 瘫痪 " + trim(st) + " 秒，快打");
                }
                return;
            }
            tell(f, "&4&l双印失衡！", "&c两个圈都要有对应印记的人");
            for (Player p : all) {
                double d = s.raw().getDouble("empty-damage", 0.6);
                if (wrong.contains(p)) {
                    hurtBy(p, d, f, s);
                } else {
                    hurtSafe(p, d, f, s); // 站对的人不会死在队友的失误上
                }
            }
        });
    }

    /** 囚笼：关住一个人，队友要在时限内把笼子打碎。 */
    private void cage(Fight f, Skill s, List<Player> ps) {
        if (s.mobs().isEmpty()) {
            return;
        }
        List<Player> cand = new ArrayList<>(ps);
        if (cand.size() > 2 && f.boss instanceof Mob m && m.getTarget() instanceof Player tank) {
            cand.remove(tank);
        }
        Player v = cand.get(rnd.nextInt(cand.size()));
        Location at = ground(v.getLocation());
        UUID u = spawnAdd(f, s.mobs().get(0), at, false);
        if (u == null) {
            return;
        }
        f.cages.put(u, v.getUniqueId());
        f.boss.setAI(false); // 被关的人动不了，首领也站着，别过去白打
        for (Player p : ps) {
            title(p, p == v ? "&c&l你被关进圣光囚笼！" : "&c&l快救 " + v.getName() + "！",
                    p == v ? "&f等队友打碎笼子" : "&f" + s.warn() / 20 + " 秒内打碎发光的笼子", Math.min(60, s.warn()));
            p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 1.5f, 0.5f);
        }
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                Entity cage = Bukkit.getEntity(u);
                boolean broken = cage == null || !cage.isValid() || cage.isDead();
                boolean gone = !v.isValid() || v.isDead() || v.getWorld() != at.getWorld() || !fights.containsKey(f.boss.getUniqueId());
                if (broken || gone || t >= s.warn()) {
                    cancel();
                    unroot(f);
                    if (f.def.raid() != null && f.def.raid().sequential()) {
                        f.busyUntil = Math.min(f.busyUntil, now + f.def.raid().gap());
                    }
                    f.cages.remove(u);
                    addOwner.remove(u);
                    f.minions.remove(u);
                    if (cage != null && cage.isValid()) {
                        cage.remove();
                    }
                    log(f, "囚笼 " + (gone ? "取消" : broken ? "被打碎" : "没救出来"));
                    if (gone) {
                        return;
                    }
                    if (broken) {
                        v.sendActionBar(PvePlugin.c("&a得救了！"));
                    } else {
                        at.getWorld().spawnParticle(Particle.EXPLOSION, at.clone().add(0, 1, 0), 3, 0.5, 0.5, 0.5, 0, null, true);
                        hurtSafe(v, s.damage(), f, s);
                    }
                    return;
                }
                Location l = v.getLocation();
                if (l.distanceSquared(at) > 0.36) {
                    Location back = at.clone();
                    back.setYaw(l.getYaw());
                    back.setPitch(l.getPitch());
                    v.teleport(back);
                }
                if (t % 10 == 0) {
                    ring(at, 1.6, color("gold"), 1.3f);
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** 祷言：首领站着念，全队要在时限内打出一定伤害来打断。 */
    private void channel(Fight f, Skill s) {
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 1000 : mh.getValue();
        f.channelNeed = max * s.raw().getDouble("need", 0.016);
        f.channelDealt = 0;
        f.boss.setAI(false);
        double heal = s.raw().getDouble("heal", 0.05);
        tell(f, s.title().isEmpty() ? "&5&l堕落祷言！" : s.title(), "&f全员集火打断，否则他会回血");
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!f.boss.isValid() || f.boss.isDead() || f.shielded() || !fights.containsKey(f.boss.getUniqueId())) {
                    cancel();
                    return;
                }
                if (f.channelDealt >= f.channelNeed) {
                    cancel();
                    double st = s.raw().getDouble("stun", 5);
                    stun(f, st, s.raw().getDouble("stun-mult", 1.3));
                    f.busyUntil = now;
                    log(f, "祷言 被打断");
                    tell(f, "&a&l打断了！", "&f" + f.def.name() + " 瘫痪 " + trim(st) + " 秒");
                    return;
                }
                if (t >= s.warn()) {
                    cancel();
                    unroot(f);
                    log(f, "祷言 没打断，只打了 " + Math.round(f.channelDealt) + "/" + Math.round(f.channelNeed));
                    f.boss.setHealth(Math.min(max, f.boss.getHealth() + max * heal));
                    tell(f, "&4&l祷言完成了", "&c" + f.def.name() + " 回复了 " + Math.round(heal * 100) + "% 生命");
                    for (Player p : players(f)) {
                        hurt(p, s.damage(), f);
                    }
                    return;
                }
                if (t % 4 == 0) {
                    int bars = (int) Math.min(20, 20 * f.channelDealt / f.channelNeed);
                    String bar = "&5打断进度 &a" + "|".repeat(bars) + "&7" + "|".repeat(20 - bars) + " &f" + (s.warn() - t + 19) / 20 + " 秒";
                    for (Player p : players(f)) {
                        p.sendActionBar(PvePlugin.c(bar));
                    }
                    f.boss.getWorld().spawnParticle(Particle.WITCH, f.boss.getLocation().add(0, 2, 0), 20, 1, 1.5, 1, 0.1, null, true);
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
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
        f.lastHit.put(p.getUniqueId(), f.last);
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
        if (e instanceof EntityDamageByEntityEvent be && attacker(be.getDamager()) instanceof Player p
                && f.blessed.getOrDefault(p.getUniqueId(), 0L) > now) {
            e.setDamage(e.getDamage() * f.blessMult);
        }
        if (!f.wards.isEmpty()) {
            e.setDamage(e.getDamage() * (1 - f.wardReduce));
        }
        if (f.def.raid() != null) {
            double m = f.hpFactor * (f.raiders < 2 ? f.def.raid().soloMult() : 1);
            if (m != 1) {
                e.setDamage(e.getDamage() * m);
            }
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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossDamagedDone(EntityDamageByEntityEvent e) {
        Fight f = fights.get(e.getEntity().getUniqueId());
        if (f == null || !(attacker(e.getDamager()) instanceof Player p)) {
            return;
        }
        double d = e.getFinalDamage();
        f.channelDealt += d;
        f.mirrorDealt += d;
        if (f.noise != null) {
            f.noise.merge(p.getUniqueId(), 3.0, Double::sum);
        }
        Raid r = f.def.raid();
        if (r == null) {
            return;
        }
        if (f.dealt.isEmpty()) {
            f.start = now; // 狂暴倒计时从第一刀算起
        }
        double sum = f.dealt.merge(p.getUniqueId(), d, Double::sum);
        if (sum >= r.joinDamage() && sum - d < r.joinDamage()) {
            f.raiders++;
            if (f.raiders > r.minPlayers()) {
                // 等这一刀结算完再改血量，避免和本次扣血冲突
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (f.boss.isValid() && !f.boss.isDead()) {
                        applyHealth(f);
                    }
                });
            }
        }
    }

    private final Map<UUID, Integer> lastSwing = new HashMap<>();

    /** 讨伐首领没有共用的受击间隔，这里按人限制：同一个人 10 tick 内只能砍中一次。 */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMelee(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e) {
        UUID id = e.getAttacked().getUniqueId();
        Fight f = fights.get(addOwner.getOrDefault(id, id));
        if (f == null || f.def.raid() == null) {
            return;
        }
        int t = Bukkit.getCurrentTick();
        Integer last = lastSwing.get(e.getPlayer().getUniqueId());
        if (last != null && t - last < 10) {
            e.setCancelled(true);
            return;
        }
        lastSwing.put(e.getPlayer().getUniqueId(), t);
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        lastSwing.remove(e.getPlayer().getUniqueId());
    }

    /** 被关的人不能自己打笼子，要靠队友。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCageHit(EntityDamageEvent e) {
        UUID owner = addOwner.get(e.getEntity().getUniqueId());
        Fight f = owner == null ? null : fights.get(owner);
        UUID victim = f == null ? null : f.cages.get(e.getEntity().getUniqueId());
        if (victim == null) {
            return;
        }
        if (!(e instanceof EntityDamageByEntityEvent be) || !(attacker(be.getDamager()) instanceof Player p)) {
            e.setCancelled(true);
        } else if (p.getUniqueId().equals(victim)) {
            e.setCancelled(true);
            p.sendActionBar(PvePlugin.c("&c从里面打不破，等队友来救！"));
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

    /** 打到假身：假身炸开，伤到打它的人和旁边的人。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCloneHit(EntityDamageEvent e) {
        UUID id = e.getEntity().getUniqueId();
        UUID owner = addOwner.get(id);
        Fight f = owner == null ? null : fights.get(owner);
        if (f == null || !f.clones.contains(id)) {
            return;
        }
        e.setCancelled(true);
        if (!(e instanceof EntityDamageByEntityEvent be) || !(attacker(be.getDamager()) instanceof Player p)) {
            return;
        }
        f.clones.remove(id);
        addOwner.remove(id);
        Location c = e.getEntity().getLocation();
        e.getEntity().remove();
        c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c.clone().add(0, 1, 0), 1, 0, 0, 0, 0, null, true);
        c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 2f, 1.2f);
        p.sendActionBar(PvePlugin.c("&c打错了，这是假的！真身脚下有金圈"));
        String was = f.last;
        f.last = "打错分身";
        for (Player o : players(f)) {
            if (o == p || o.getLocation().distance(c) <= 5) {
                hurt(o, f.mirrorHurt, f);
            }
        }
        f.last = was;
    }

    /** 倒下的人化成亡魂，慢慢飘向首领；到了就给首领回血、加伤害，路上可以打散。 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        Player p = e.getEntity();
        for (Fight f : fights.values()) {
            Raid r = f.def.raid();
            Location l = p.getLocation();
            if (r == null || l.getWorld() != f.home.getWorld() || flat(l, f.home) > f.def.arena()
                    || Math.abs(l.getY() - f.home.getY()) > f.def.height()) {
                continue;
            }
            f.deaths.merge(p.getLastDamageCause() instanceof EntityDamageByEntityEvent be && be.getCause() != EntityDamageEvent.DamageCause.MAGIC
                    ? "普攻和小怪" : f.lastHit.getOrDefault(p.getUniqueId(), "其他"), 1, Integer::sum);
            if (!r.soulMob().isEmpty() && f.souls.size() < 4 && f.eaten + f.souls.size() < r.soulMax() && !f.boss.isDead()) { // 吸满就不再出
                soul(f, r, ground(l), p.getName());
            }
            return;
        }
    }

    private void soul(Fight f, Raid r, Location at, String name) {
        UUID u = spawnAdd(f, r.soulMob(), at.add(0, 0.6, 0), false);
        if (u == null) {
            return;
        }
        f.minions.remove(u);
        f.souls.add(u);
        for (Player p : players(f)) {
            p.sendMessage(PvePlugin.c("&6&l[" + f.def.name() + "] &d" + name + " 的亡魂正飘向首领，&f半路打散它，不然首领会回血、变强"));
        }
        new BukkitRunnable() {
            @Override
            public void run() {
                Entity s = Bukkit.getEntity(u);
                if (s == null || !s.isValid() || s.isDead() || !live(f)) {
                    f.souls.remove(u);
                    addOwner.remove(u);
                    cancel();
                    return;
                }
                Location l = s.getLocation();
                Location b = f.boss.getLocation();
                l.getWorld().spawnParticle(Particle.SOUL, l.clone().add(0, 0.6, 0), 2, 0.2, 0.3, 0.2, 0.01, null, true);
                if (flat(l, b) > 2.2) {
                    Vector v = flatDir(l, b);
                    Location to = l.clone().add(v.clone().multiply(0.26));
                    to.setDirection(v);
                    s.teleport(to);
                    return;
                }
                cancel();
                f.souls.remove(u);
                addOwner.remove(u);
                s.remove();
                f.eaten = Math.min(r.soulMax(), f.eaten + 1);
                heal(f, r.soulHeal());
                log(f, "吸收亡魂 " + f.eaten);
                tell(f, "&5&l亡魂被吸收了", "&c" + f.def.name() + " 回了血，伤害提高到 ×" + String.format("%.2f", f.mult()));
            }
        }.runTaskTimer(plugin, 20L, 2L);
    }

    private static void heal(Fight f, double pct) {
        AttributeInstance mh = f.boss.getAttribute(Attribute.MAX_HEALTH);
        if (mh != null && !f.boss.isDead()) {
            f.boss.setHealth(Math.min(mh.getValue(), f.boss.getHealth() + mh.getValue() * pct));
        }
    }

    /** 讨伐首领倒下时在控制台留一行战报，方便以后调数值。 */
    private void report(Fight f) {
        if (f.def.raid() != null) {
            plugin.getLogger().info("[讨伐战报] " + f.def.name() + " 用时 " + (now - f.start) / 20 + " 秒，出力 " + f.raiders + " 人，吸收亡魂 " + f.eaten
                    + (f.enraged ? "，已狂暴" : "") + "，倒下 " + f.deaths.values().stream().mapToInt(Integer::intValue).sum() + " 次 " + f.deaths);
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
            org.bukkit.block.Block k = g.clone().subtract(0, 0.1, 0).getBlock();
            if (!k.isPassable()) {
                // 站到这个方块的顶面上（半砖只有半格高）。首领跳在半空时出招，按整格往下减会落进地板里
                double top = k.getCollisionShape().getBoundingBoxes().stream().mapToDouble(org.bukkit.util.BoundingBox::getMaxY).max().orElse(1);
                g.setY(k.getY() + top + 0.1);
                return g;
            }
            g.subtract(0, 1, 0);
        }
        g.setY(Math.floor(l.getY() + 0.05) + 0.1);
        return g;
    }

    /** 首领的身体放在这里会不会卡进方块。 */
    private static boolean blocked(LivingEntity boss, Location at) {
        Location now = boss.getLocation();
        return TowerContain.blocked(at.getWorld(), boss.getBoundingBox().shift(at.getX() - now.getX(), at.getY() - now.getY(), at.getZ() - now.getZ()));
    }

    /** 离 at 最近的能放下首领的地方；两格内都放不下就留在原地。 */
    private Location room(LivingEntity boss, Location at) {
        for (double d = 0; d <= 2; d += 0.5) {
            for (int i = 0; i < (d == 0 ? 1 : 8); i++) {
                Location l = ground(at.clone().add(Math.cos(i * Math.PI / 4) * d, 0.5, Math.sin(i * Math.PI / 4) * d));
                if (!blocked(boss, l)) {
                    return l;
                }
            }
        }
        return boss.getLocation();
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
