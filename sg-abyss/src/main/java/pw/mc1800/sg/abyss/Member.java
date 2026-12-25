package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** 一局里的一个玩家：祝福、遗物、塔币，以及它们在战斗里的效果。 */
final class Member {

    private static final NamespacedKey K_SPEED = new NamespacedKey("sgabyss", "speed");
    private static final NamespacedKey K_ATTACK = new NamespacedKey("sgabyss", "attack_speed");
    private static final NamespacedKey K_HEALTH = new NamespacedKey("sgabyss", "health");
    private static final NamespacedKey K_ABSORB = new NamespacedKey("sgabyss", "absorption");
    private static final double SHIELD_MAX = 40;

    private final AbyssPlugin plugin;
    final Run run;
    final Player player;
    private final Random rnd = new Random();
    private final Map<Bless, Integer> bless = new EnumMap<>(Bless.class);
    private final Set<Relic> relics = EnumSet.noneOf(Relic.class);
    private final Map<Talent, Integer> talents;
    /** 已在图鉴里解锁的遗物。 */
    final Set<Relic> unlocked;

    int coins;
    int rerolls;
    /** 还能原地站起几次，存的是恢复生命的百分比。 */
    final Deque<Integer> revives = new ArrayDeque<>();
    final Deque<Supplier<Choice>> queue = new ArrayDeque<>();
    Choice current;
    /** 倒下了，等队友清完这一层。 */
    boolean down;
    /** 这一局用掉的不死图腾。 */
    int totems;
    int kills;
    int cleared;

    /** 平时一击的伤害（不含暴击），火环和陨火按它算。 */
    private double power = 6;
    private int hits;
    private int rage;
    private long chargedAt;
    private long iceReadyAt;
    private long shadowUntil;
    private boolean critNext;
    private boolean savedThisFloor;
    private boolean catEye;
    private long stillSince;
    private Location last;

    Member(AbyssPlugin plugin, Run run, Player player) {
        this.plugin = plugin;
        this.run = run;
        this.player = player;
        UUID id = player.getUniqueId();
        this.talents = plugin.store().talents(id);
        this.unlocked = plugin.store().unlocked(id);
        coins = talent(Talent.XINGNANG);
        rerolls = talent(Talent.HUIYAN);
        if (talent(Talent.JIANREN) > 0) {
            revives.add(30);
        }
    }

    // ---------- 取值 ----------

    int level(Bless b) {
        return bless.getOrDefault(b, 0);
    }

    int value(Bless b) {
        return b.value(level(b));
    }

    boolean has(Bless b) {
        return level(b) > 0;
    }

    boolean has(Relic r) {
        return relics.contains(r);
    }

    int talent(Talent t) {
        return t.value(talents.getOrDefault(t, 0));
    }

    Set<Relic> relics() {
        return relics;
    }

    Map<Bless, Integer> blessings() {
        return bless;
    }

    int points(School s) {
        int n = 0;
        for (Map.Entry<Bless, Integer> e : bless.entrySet()) {
            if (!e.getKey().fusion() && e.getKey().school == s) {
                n += e.getValue();
            }
        }
        return n;
    }

    /** 共鸣等级 0~2。 */
    int resonance(School s) {
        int n = points(s) + (has(Relic.GONGMING) ? 1 : 0);
        return points(s) == 0 ? 0 : n >= School.NEED_2 ? 2 : n >= School.NEED_1 ? 1 : 0;
    }

    double maxHealth() {
        return player.getAttribute(Attribute.MAX_HEALTH).getValue();
    }

    boolean alive() {
        return !down && player.isOnline() && !player.isDead();
    }

    void say(String s) {
        player.sendMessage(Text.c(Text.TAG + s));
    }

    // ---------- 得到东西 ----------

    void gain(Bless b, int levels) {
        School s = b.school;
        int before = resonance(s);
        int now = Math.min(b.max(), level(b) + levels);
        int hp = value(Bless.SHENGJI);
        bless.put(b, now);
        applyAttributes();
        if (b == Bless.SHENGJI) {
            heal(value(Bless.SHENGJI) - hp);
        }
        if (b == Bless.BINGDUN) {
            iceReadyAt = 0;
        }
        player.playSound(player, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
        say("获得祝福 " + b.title + (b.fusion() ? "" : " " + now + " 级") + "&7：" + b.describe(now));
        if (!b.fusion() && resonance(s) > before) {
            announce(s);
        }
    }

    private void announce(School s) {
        int r = resonance(s);
        player.playSound(player, Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.4f);
        say(s.title + "派共鸣 " + (r == 2 ? "II" : "I") + "！&f" + (r == 2 ? s.two : s.one));
    }

    void gain(Relic r) {
        Map<School, Integer> before = new EnumMap<>(School.class);
        for (School s : School.values()) {
            before.put(s, resonance(s));
        }
        relics.add(r);
        if (r == Relic.HUFU) {
            revives.addFirst(40);
        } else if (r == Relic.TOUZI) {
            rerolls += 3;
        }
        applyAttributes();
        if (r == Relic.LVYE) {
            heal(8);
        }
        player.playSound(player, Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.8f, 1.2f);
        say("获得遗物 " + r.title + "&7：" + r.desc);
        for (School s : School.values()) {
            if (resonance(s) > before.get(s)) {
                announce(s);
            }
        }
    }

    void lose(Bless b) {
        int l = level(b) - 1;
        if (l <= 0) {
            bless.remove(b);
        } else {
            bless.put(b, l);
        }
        applyAttributes();
    }

    /** 管理员测试用。 */
    void grant(Bless b, int level) {
        bless.put(b, Math.clamp(level, 1, b.max()));
        applyAttributes();
    }

    void earn(int n) {
        coins += Math.round(n * (has(Relic.TANLAN) ? 1.4f : 1f));
    }

    // ---------- 属性 ----------

    void applyAttributes() {
        double speed = value(Bless.JIFENG) + talent(Talent.XUNJIE) + (has(Relic.PIXUE) ? 12 : 0) - (has(Relic.TIEZHEN) ? 10 : 0);
        set(Attribute.MOVEMENT_SPEED, K_SPEED, speed / 100.0, AttributeModifier.Operation.ADD_SCALAR);
        set(Attribute.ATTACK_SPEED, K_ATTACK, value(Bless.JIFENG) / 100.0, AttributeModifier.Operation.ADD_SCALAR);
        set(Attribute.MAX_HEALTH, K_HEALTH, value(Bless.SHENGJI) + talent(Talent.TIPO) + (has(Relic.LVYE) ? 8 : 0),
                AttributeModifier.Operation.ADD_NUMBER);
        set(Attribute.MAX_ABSORPTION, K_ABSORB, SHIELD_MAX, AttributeModifier.Operation.ADD_NUMBER);
        if (!player.isDead() && player.getHealth() > maxHealth()) {
            player.setHealth(maxHealth());
        }
    }

    private void set(Attribute a, NamespacedKey key, double v, AttributeModifier.Operation op) {
        AttributeInstance in = player.getAttribute(a);
        in.removeModifier(key);
        if (v != 0) {
            // transient：不写进存档，崩服也不会留在玩家身上
            in.addTransientModifier(new AttributeModifier(key, v, op, EquipmentSlotGroup.ANY));
        }
    }

    void clearAttributes() {
        player.setAbsorptionAmount(0);
        player.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(K_SPEED);
        player.getAttribute(Attribute.ATTACK_SPEED).removeModifier(K_ATTACK);
        player.getAttribute(Attribute.MAX_HEALTH).removeModifier(K_HEALTH);
        player.getAttribute(Attribute.MAX_ABSORPTION).removeModifier(K_ABSORB);
        if (!player.isDead() && player.getHealth() > maxHealth()) {
            player.setHealth(maxHealth());
        }
    }

    void heal(double v) {
        if (v > 0 && alive()) {
            player.setHealth(Math.min(maxHealth(), player.getHealth() + v));
        }
    }

    void shield(double v) {
        if (v > 0 && alive()) {
            player.setAbsorptionAmount(Math.min(player.getAttribute(Attribute.MAX_ABSORPTION).getValue(),
                    Math.max(player.getAbsorptionAmount(), v)));
        }
    }

    // ---------- 一层、一波开始 ----------

    void floorStart() {
        rage = 0;
        savedThisFloor = false;
        chargedAt = 0;
        shield(value(Bless.PANSHI) + (has(Bless.BAOLEI) ? 6 : 0));
    }

    void waveStart() {
        catEye = has(Relic.MAOYAN);
        if (resonance(School.BING) >= 2) {
            for (Run.Foe f : run.foes()) {
                if (!f.kind.boss()) {
                    run.freeze(f, 60);
                }
            }
        }
    }

    /** 每秒一次，只在打的时候。 */
    void second(int sec) {
        if (!alive()) {
            return;
        }
        Location l = player.getLocation();
        if (last == null || last.distanceSquared(l) > 0.04) {
            stillSince = System.currentTimeMillis();
        }
        last = l;
        double fire = resonance(School.HUO) >= 1 ? 1.5 : 1;
        if (has(Bless.HUOHUAN) && sec % 2 == 0) {
            double d = power * value(Bless.HUOHUAN) / 100.0 * fire * (boil() ? 2 : 1);
            boolean any = false;
            for (Run.Foe f : run.near(l, 4)) {
                run.raw(f, d, this);
                heal(has(Bless.FEIXUE) ? d * 0.05 : 0);
                any = true;
            }
            if (any) {
                run.world.spawnParticle(Particle.FLAME, l.clone().add(0, 0.3, 0), 30, 2, 0.1, 2, 0.01);
            }
        }
        if (has(Bless.YUNHUO) && sec % 10 == 0) {
            Run.Foe t = null;
            int most = -1;
            for (Run.Foe f : run.foes()) {
                int n = run.near(f.mob.getLocation(), 3.5).size();
                if (n > most) {
                    most = n;
                    t = f;
                }
            }
            if (t != null) {
                Location at = t.mob.getLocation();
                run.world.spawnParticle(Particle.LAVA, at, 25, 1, 0.3, 1, 0);
                run.world.spawnParticle(Particle.EXPLOSION, at, 2, 0.6, 0.2, 0.6, 0);
                run.world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.2f);
                for (Run.Foe f : run.near(at, 3.5)) {
                    run.raw(f, power * value(Bless.YUNHUO) / 100.0 * fire, this);
                }
            }
        }
        if (resonance(School.YAN) >= 2 && sec % 15 == 0) {
            shield(6);
        }
    }

    private boolean boil() {
        return has(Bless.FEIXUE) && player.getHealth() < maxHealth() / 2;
    }

    // ---------- 打怪 ----------

    /** 玩家打怪：返回算上祝福、遗物、天赋的真实伤害。 */
    double onHit(Run.Foe f, double base, boolean sweep) {
        long now = System.currentTimeMillis();
        double left = f.mob.getHealth() * f.scale;
        boolean slowed = f.slowed();
        // 加成先相加再乘，免得越叠越离谱
        double add = talent(Talent.FENGRUI);
        add += has(Relic.TIEZHEN) ? 20 : 0;
        add += has(Relic.BOLI) ? 40 : 0;
        add += has(Relic.WANGYUAN) && (f.elite || f.kind.boss()) ? 20 : 0;
        add += has(Relic.LANGYA) && run.waveAge() < 8000 ? 30 : 0;
        add += player.getHealth() < maxHealth() / 2 ? value(Bless.KUANGZHAN) : 0;
        add += (double) rage * value(Bless.XUENU);
        add += now < f.burnUntil ? value(Bless.BAORAN) : 0;
        add += slowed && has(Bless.HANSHUANG) ? 20 : 0;
        add += slowed && resonance(School.BING) >= 1 ? 15 : 0;
        add += now < shadowUntil ? value(Bless.YINGBU) : 0;
        add += left >= f.maxHp * 0.99 ? value(Bless.ANXI) : 0;
        if (has(Bless.JINGDIAN) && !sweep && now - chargedAt >= 4000) {
            chargedAt = now;
            add += value(Bless.JINGDIAN);
            run.world.spawnParticle(Particle.ELECTRIC_SPARK, f.mob.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.1);
        }
        double dmg = base * (1 + add / 100.0);
        if (!sweep) {
            power = power * 0.8 + dmg * 0.2;
        }

        int crit = value(Bless.ZHIMING) + (resonance(School.YING) >= 1 ? 10 : 0) + (has(Bless.XINGHONG) ? 10 : 0);
        if (critNext || rnd.nextInt(100) < crit) {
            critNext = false;
            dmg *= resonance(School.YING) >= 1 ? 2.2 : 1.75;
            run.world.spawnParticle(Particle.CRIT, f.mob.getLocation().add(0, 1.2, 0), 14, 0.3, 0.4, 0.3, 0.2);
            player.playSound(player, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.7f, 1.2f);
            heal(has(Bless.XINGHONG) ? 2 : 0);
        }

        if (!slowed && rnd.nextInt(100) < value(Bless.HANSHUANG)) {
            run.slow(f);
        }
        if (!f.kind.boss() && rnd.nextInt(100) < value(Bless.JIHAN)) {
            run.freeze(f, 40);
        }
        if (has(Bless.ZHUOSHAO)) {
            run.ignite(f, dmg * value(Bless.ZHUOSHAO) / 100.0, this);
        }

        int line = value(Bless.CHUJUE);
        if (line > 0) {
            if (f.kind.boss() || f.elite) {
                if (left < f.maxHp * 0.3) {
                    dmg *= 1 + line / 100.0;
                }
            } else if (left - dmg < f.maxHp * line / 100.0) {
                dmg = Math.max(dmg, f.maxHp * 10);
                run.world.spawnParticle(Particle.SWEEP_ATTACK, f.mob.getLocation().add(0, 1, 0), 1);
            }
        }
        if (!sweep) {
            hits++;
            if (has(Bless.LIANSUO) && hits % (resonance(School.LEI) >= 1 ? 4 : 5) == 0) {
                lightning(f, Math.min(dmg, f.maxHp) * value(Bless.LIANSUO) / 100.0, 3);
            }
            if (has(Bless.ZHENDI) && hits % 6 == 0) {
                double q = Math.min(dmg, f.maxHp) * value(Bless.ZHENDI) / 100.0;
                Location at = f.mob.getLocation();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    run.world.spawnParticle(Particle.EXPLOSION, at, 3, 1.5, 0.1, 1.5, 0);
                    run.world.playSound(at, Sound.BLOCK_ANVIL_LAND, 0.3f, 0.6f);
                    for (Run.Foe o : run.near(at, 4)) {
                        run.raw(o, q, this);
                    }
                });
            }
        }
        return dmg;
    }

    /** 闪电：从 from 跳到附近的怪，旁边没有就再劈它自己。 */
    private void lightning(Run.Foe from, double base, int targets) {
        Location a = from.mob.getLocation().add(0, 1, 0);
        boolean two = resonance(School.LEI) >= 2;
        double dmg = base * (two ? 1.5 : 1);
        List<Run.Foe> near = run.near(a, 8);
        near.remove(from);
        near.sort(java.util.Comparator.comparingDouble(f -> f.mob.getLocation().distanceSquared(a)));
        List<Run.Foe> hit = new ArrayList<>(near.subList(0, Math.min(targets + (two ? 2 : 0), near.size())));
        if (hit.isEmpty() && from.mob.isValid() && !from.mob.isDead()) {
            hit.add(from);
        }
        run.world.playSound(a, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.4f, 1.6f);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Run.Foe f : hit) {
                if (!f.mob.isValid()) {
                    continue;
                }
                BossFight.line(run.world, a, f.mob.getLocation().add(0, 1, 0), Particle.ELECTRIC_SPARK);
                double d = dmg;
                if (has(Bless.CHAODAO)) {
                    if (f.slowed()) {
                        d *= 2;
                    } else {
                        run.slow(f);
                    }
                }
                if (has(Bless.GANDIAN)) {
                    f.shock = value(Bless.GANDIAN);
                    f.shockUntil = System.currentTimeMillis() + 3000;
                }
                if (has(Bless.LEIHUO)) {
                    run.ignite(f, d * 0.3, this);
                }
                run.raw(f, d, this);
            }
        });
    }

    double burnScale() {
        return (resonance(School.HUO) >= 1 ? 1.5 : 1) * (boil() ? 2 : 1);
    }

    /** 实际造成伤害之后回血。 */
    void lifesteal(double real) {
        boolean r = resonance(School.XUE) >= 1;
        heal(Math.min(r ? 5 : 3, real * (value(Bless.SHIXUE) + (r ? 2 : 0)) / 100.0));
    }

    /** 自己打死了一只。 */
    void onKill(Run.Foe f, Location at) {
        kills++;
        rage = Math.min(8, rage + 1);
        heal(value(Bless.YUXUE));
        if (has(Bless.YINGBU)) {
            shadowUntil = System.currentTimeMillis() + 4000;
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 0, false, false));
        }
        if (resonance(School.YING) >= 2) {
            critNext = true;
        }
        if (f.elite && has(Relic.LIEQUAN)) {
            earn(60);
            heal(maxHealth() * 0.2);
        }
        if (rnd.nextInt(100) < value(Bless.LEIFA)) {
            lightning(f, power, 1);
        }
        // 余烬和碎冰：炸死的怪越肉越疼
        double boom = value(Bless.YUJIN) + (f.slowed() ? value(Bless.SUIBING) : 0);
        boolean spread = resonance(School.HUO) >= 2 && System.currentTimeMillis() < f.burnUntil;
        if (boom <= 0 && !spread || f.kind.boss()) {
            return;
        }
        double dmg = Math.min(f.maxHp, run.baseHp(run.floor()) * 2) * boom / 100.0;
        double dps = f.burnDps;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (boom > 0) {
                run.world.spawnParticle(has(Bless.YUJIN) ? Particle.FLAME : Particle.SNOWFLAKE, at, 40, 1.2, 0.6, 1.2, 0.05);
                run.world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 1.5f);
                for (Run.Foe o : run.near(at, 3.5)) {
                    run.raw(o, dmg, this);
                }
            }
            if (spread) {
                for (Run.Foe o : run.near(at, 5)) {
                    run.igniteRaw(o, dps, this);
                }
            }
        }, 2);
    }

    // ---------- 挨打 ----------

    /** 返回减伤之后的伤害，-1 = 完全躲开。f 可能是 null（中毒之类）。 */
    double onHurt(Run.Foe f, double dmg) {
        if (f != null) {
            if (rnd.nextInt(100) < value(Bless.SHANBI)) {
                critNext |= resonance(School.YING) >= 2;
                miss("&8闪避");
                return -1;
            }
            if (catEye) {
                catEye = false;
                miss("&6猫之眼");
                return -1;
            }
            long now = System.currentTimeMillis();
            if (has(Bless.BINGDUN) && now >= iceReadyAt) {
                iceReadyAt = now + value(Bless.BINGDUN) * 1000L;
                miss("&b冰盾挡下");
                run.world.spawnParticle(Particle.SNOWFLAKE, player.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.05);
                if (has(Bless.BAOLEI)) {
                    for (Run.Foe o : run.near(player.getLocation(), 5)) {
                        if (!o.kind.boss()) {
                            run.freeze(o, 40);
                        }
                    }
                }
                return -1;
            }
        }
        double cut = value(Bless.JIANJIA) + talent(Talent.HUTI) + (resonance(School.YAN) >= 1 ? 8 : 0);
        cut += f != null && f.slowed() ? value(Bless.BINGJIA) : 0;
        cut += System.currentTimeMillis() - stillSince > 1200 ? value(Bless.BUDONG) : 0;
        cut += has(Relic.ZHUHUO) && player.getHealth() < maxHealth() * 0.3 ? 30 : 0;
        dmg *= 1 - Math.min(65, cut) / 100.0;
        return has(Relic.BOLI) ? dmg * 1.2 : dmg;
    }

    private void miss(String s) {
        player.playSound(player, Sound.ITEM_SHIELD_BLOCK, 0.6f, 1.4f);
        player.sendActionBar(Text.c(s));
    }

    /** 真的被打到以后：荆棘、冰甲、熔岩之躯、精英词缀。 */
    void afterHurt(Run.Foe f) {
        if (has(Bless.JINGJI)) {
            // 反弹按怪的血量封顶，不然高层站着挨打就能磨死首领
            double cap = f.maxHp * (f.kind.boss() ? 0.01 : f.elite ? 0.03 : 0.12) * level(Bless.JINGJI);
            double d = Math.min(cap, f.damage * value(Bless.JINGJI) / 100.0) * (resonance(School.YAN) >= 1 ? 2 : 1);
            Bukkit.getScheduler().runTask(plugin, () -> run.raw(f, d, this));
        }
        if (has(Bless.BINGJIA)) {
            run.slow(f);
        }
        if (has(Bless.RONGYAN)) {
            for (Run.Foe o : run.near(player.getLocation(), 4)) {
                run.ignite(o, power * 0.25, this);
            }
        }
        if (f.has(Affix.XIXUE)) {
            f.mob.setHealth(Math.min(f.mob.getAttribute(Attribute.MAX_HEALTH).getValue(),
                    f.mob.getHealth() + f.mob.getAttribute(Attribute.MAX_HEALTH).getValue() * 0.04));
        }
        if (f.has(Affix.HANBING)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0));
        }
        if (f.has(Affix.JUDU)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
        }
    }

    /** 致命一击：能救回来就返回 true。 */
    boolean survive() {
        if (resonance(School.XUE) >= 2 && !savedThisFloor) {
            savedThisFloor = true;
            player.setHealth(Math.max(1, maxHealth() * 0.25));
            say("&c血派共鸣&f让你撑住了！这一层不会再有第二次");
        } else if (!revives.isEmpty()) {
            player.setHealth(Math.max(1, maxHealth() * revives.poll() / 100.0));
            say("&e你又站起来了！&f还能再站起 " + revives.size() + " 次");
        } else {
            return false;
        }
        player.setNoDamageTicks(30);
        run.world.spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 60, 0.5, 1, 0.5, 0.3);
        run.world.playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 0.6f, 1.1f);
        return true;
    }

    String blessText() {
        if (bless.isEmpty()) {
            return "&7无";
        }
        StringBuilder sb = new StringBuilder();
        bless.forEach((b, l) -> sb.append(sb.isEmpty() ? "" : "&7、").append(b.title).append(b.fusion() ? "&r" : " " + l));
        return sb.toString();
    }

    String relicText() {
        if (relics.isEmpty()) {
            return "&7无";
        }
        StringBuilder sb = new StringBuilder();
        relics.forEach(r -> sb.append(sb.isEmpty() ? "" : "&7、").append(r.title));
        return sb.toString();
    }
}
