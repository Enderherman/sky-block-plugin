package pw.mc1800.sg.abyss;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** 一局：一个玩家从第 1 层开始往上打，直到倒下或离开。 */
final class Run {

    enum State { MOVING, FIGHT, CHOOSE, ENDED }

    /** 塔里的一只怪。scale：真实血量 / 实体血量（血太多时实体血量封顶）。 */
    static final class Foe {
        final Mob mob;
        final Kind kind;
        final double damage;
        final double scale;
        final double maxHp;

        Foe(Mob mob, Kind kind, double damage, double scale, double maxHp) {
            this.mob = mob;
            this.kind = kind;
            this.damage = damage;
            this.scale = scale;
            this.maxHp = maxHp;
        }
    }

    private static final double ENTITY_HP_CAP = 1000;
    private static final NamespacedKey K_SPEED = new NamespacedKey("sgabyss", "speed");
    private static final NamespacedKey K_ATTACK = new NamespacedKey("sgabyss", "attack_speed");
    private static final NamespacedKey K_HEALTH = new NamespacedKey("sgabyss", "health");

    private final AbyssPlugin plugin;
    final Player player;
    final int slot;
    final World world;
    /** 管理员从指定层开始的测试局：不发奖、不记纪录。 */
    final boolean test;
    private final Random rnd = new Random();
    private final Map<UUID, Foe> foes = new HashMap<>();
    private final Map<Bless, Integer> bless = new EnumMap<>(Bless.class);
    private final BossBar bar = BossBar.bossBar(Text.c("&5深渊之塔"), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);

    private State state = State.MOVING;
    private int floor;
    private int cleared;
    private int room = -1;
    private int waves;
    private int wave;
    private int waveTotal = 1;
    private long fightStart;
    private long waveStart;
    private long chooseUntil;
    private int picks;
    private List<Bless> offer = List.of();
    private int hits;
    private int vanished;
    private boolean first = true;
    private BossFight boss;
    /** 自己发起的传送放行。 */
    boolean moving;
    /** 首领技能直接造成的伤害，0 = 普通攻击。 */
    double skillDamage;

    Run(AbyssPlugin plugin, Player player, int slot, World world, boolean test) {
        this.plugin = plugin;
        this.player = player;
        this.slot = slot;
        this.world = world;
        this.test = test;
    }

    int floor() {
        return floor;
    }

    int room() {
        return room;
    }

    State state() {
        return state;
    }

    List<Bless> offer() {
        return offer;
    }

    int level(Bless b) {
        return bless.getOrDefault(b, 0);
    }

    int value(Bless b) {
        return b.value(level(b));
    }

    Foe foe(Entity e) {
        return foes.get(e.getUniqueId());
    }

    boolean contains(Location l) {
        return room >= 0 && l.getWorld().equals(world) && Arena.inside(l, slot, room);
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    double baseHp(int f) {
        return cfg().getDouble("difficulty.hp", 20) * Math.pow(cfg().getDouble("difficulty.hp-growth", 1.13), f - 1);
    }

    double baseDamage(int f) {
        return cfg().getDouble("difficulty.damage", 4) * Math.pow(cfg().getDouble("difficulty.damage-growth", 1.15), f - 1);
    }

    static boolean isBoss(int f) {
        return f % 5 == 0;
    }

    // ---------- 开始和换层 ----------

    void begin(int startFloor) {
        cleared = startFloor - 1;
        plugin.store().saveReturn(player, player.getLocation(), player.getGameMode());
        player.closeInventory();
        player.leaveVehicle();
        player.eject();
        for (PotionEffect e : new ArrayList<>(player.getActivePotionEffects())) {
            if (e.getType().equals(PotionEffectType.WITHER) || e.getType().equals(PotionEffectType.POISON)) {
                player.removePotionEffect(e.getType());
            }
        }
        go(startFloor);
    }

    private void go(int next) {
        state = State.MOVING;
        clearFoes();
        floor = next;
        if (isBoss(next)) {
            room = Arena.NORMAL + (next / 5 - 1) % 3;
        } else {
            int last = room;
            do {
                room = rnd.nextInt(Arena.NORMAL);
            } while (last >= 0 && last < Arena.NORMAL && Arena.scene(room) == Arena.scene(last));
        }
        Location to = Arena.entry(world, slot, room);
        int target = room;
        // 先把整间房的区块生成好再传送
        List<java.util.concurrent.CompletableFuture<?>> load = new ArrayList<>();
        for (int x = -20; x <= 28; x += 16) {
            for (int z = -8; z <= 40; z += 16) {
                load.add(world.getChunkAtAsync(to.clone().add(x, 0, z)));
            }
        }
        java.util.concurrent.CompletableFuture.allOf(load.toArray(new java.util.concurrent.CompletableFuture[0]))
                .whenComplete((v, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (state != State.MOVING || room != target || !player.isOnline()) {
                        return;
                    }
                    if (err != null || !move(to)) {
                        plugin.getLogger().warning("传送失败：" + player.getName() + " 第 " + floor + " 层 " + err);
                        plugin.finish(this, AbyssPlugin.End.LEAVE);
                        return;
                    }
                    arrive();
                }));
    }

    private boolean move(Location to) {
        moving = true;
        try {
            return player.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN);
        } finally {
            moving = false;
        }
    }

    private void arrive() {
        sweep();
        enforce();
        player.setFallDistance(0);
        if (first) {
            first = false;
            player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
            player.setFoodLevel(20);
            player.setSaturation(10);
            player.setFireTicks(0);
        }
        player.showBossBar(bar);
        boolean b = isBoss(floor);
        waves = b ? 1 : floor >= cfg().getInt("difficulty.third-wave-floor", 8) ? 3 : 2;
        wave = 0;
        String name = b ? bossKind().title : Arena.SCENES[Arena.scene(room)];
        bar.name(Text.c("&5第 " + floor + " 层 &7· &f" + name));
        bar.progress(1f);
        bar.color(b ? BossBar.Color.RED : BossBar.Color.PURPLE);
        player.showTitle(Title.title(Text.c((b ? "&c" : "&5") + "第 " + floor + " 层"),
                Text.c(b ? "&f首领 · &c" + name : "&f" + name),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1400), Duration.ofMillis(300))));
        player.playSound(player, b ? Sound.ENTITY_WITHER_SPAWN : Sound.BLOCK_END_PORTAL_FRAME_FILL, 0.6f, 0.8f);
        int f = floor;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (state == State.MOVING && floor == f) {
                state = State.FIGHT;
                fightStart = System.currentTimeMillis();
                nextWave();
            }
        }, 40);
    }

    private Kind bossKind() {
        return Kind.values()[Kind.BOSS_JUEMU.ordinal() + room - Arena.NORMAL];
    }

    // ---------- 刷怪 ----------

    private void nextWave() {
        wave++;
        waveStart = System.currentTimeMillis();
        if (isBoss(floor)) {
            Foe f = spawn(bossKind(), Arena.center(world, slot, room).add(0, 0, 6));
            boss = new BossFight(plugin, this, f);
            waveTotal = 1;
            return;
        }
        int n = Math.min(cfg().getInt("difficulty.wave-base", 3) + floor / Math.max(1, cfg().getInt("difficulty.wave-step", 3)),
                cfg().getInt("difficulty.wave-max", 7));
        List<Kind> pool = new ArrayList<>();
        for (Kind k : Kind.values()) {
            if (k.scene == Arena.scene(room) && floor >= k.minFloor) {
                for (int i = 0; i < k.weight; i++) {
                    pool.add(k);
                }
            }
        }
        int blaze = 0;
        for (int i = 0; i < n; i++) {
            Kind k = pool.get(rnd.nextInt(pool.size()));
            if (k == Kind.LIEYAN && ++blaze > 2) {
                k = Kind.JIAOSHI;
            }
            spawn(k, Arena.randomSpot(world, slot, room, player.getLocation(), 7, rnd));
        }
        waveTotal = foes.size();
        player.playSound(player, Sound.ENTITY_ZOMBIE_AMBIENT, 0.6f, 0.6f);
    }

    Foe spawn(Kind k, Location at) {
        double hp = baseHp(floor) * k.hp * (k.boss() ? cfg().getDouble("difficulty.boss-hp", 12) : 1);
        double dmg = baseDamage(floor) * k.dmg * (k.boss() ? cfg().getDouble("difficulty.boss-damage", 1.4) : 1);
        double ent = Math.min(hp, ENTITY_HP_CAP);
        plugin.spawning = true;
        Mob m;
        try {
            m = (Mob) world.spawn(at, k.type.getEntityClass(), false, e -> {
                Mob x = (Mob) e;
                k.dress(x);
                x.setPersistent(false);
                x.setRemoveWhenFarAway(false);
                x.setCanPickupItems(false);
                x.addScoreboardTag(AbyssPlugin.TAG);
                x.getAttribute(Attribute.MAX_HEALTH).setBaseValue(ent);
                x.setHealth(Math.min(ent, x.getAttribute(Attribute.MAX_HEALTH).getValue()));
                x.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(48);
                AttributeInstance sp = x.getAttribute(Attribute.MOVEMENT_SPEED);
                sp.setBaseValue(sp.getBaseValue() * k.speed);
                if (k.boss()) {
                    x.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(0.9);
                }
                x.customName(Text.c((k.boss() ? "&c&l" : "&f") + k.title));
                x.setCustomNameVisible(k.boss());
            });
        } finally {
            plugin.spawning = false;
        }
        Foe f = new Foe(m, k, dmg, hp / m.getAttribute(Attribute.MAX_HEALTH).getValue(), hp);
        foes.put(m.getUniqueId(), f);
        m.setTarget(player);
        world.spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 12, 0.3, 0.6, 0.3, 0.02);
        return f;
    }

    private void clearFoes() {
        boss = null;
        for (Foe f : foes.values()) {
            f.mob.remove();
        }
        foes.clear();
    }

    /** 清掉这间房里残留的箭、火球、经验球。 */
    private void sweep() {
        for (Entity e : world.getNearbyEntities(Arena.center(world, slot, room), 24, 16, 24)) {
            if (!(e instanceof Player) && !foes.containsKey(e.getUniqueId())) {
                e.remove();
            }
        }
    }

    // ---------- 每 5 tick ----------

    void tick(int n) {
        if (state == State.ENDED) {
            return;
        }
        enforce();
        if (state == State.CHOOSE) {
            long left = (chooseUntil - System.currentTimeMillis() + 999) / 1000;
            if (left <= 0) {
                pick(rnd.nextInt(offer.size()));
            } else if (n % 4 == 0) {
                bar.name(Text.c("&5第 " + floor + " 层已清 &7· &f选一个祝福 &e" + left + " 秒"));
            }
            return;
        }
        if (state != State.FIGHT) {
            return;
        }
        // 正常死亡在 onFoeDeath 里移除；没死却不见了（被别的插件清掉）就补一只，不能白过一层
        for (Foe f : new ArrayList<>(foes.values())) {
            if (!f.mob.isValid() && !f.mob.isDead()) {
                foes.remove(f.mob.getUniqueId());
                if (++vanished > 20) {
                    plugin.getLogger().warning("塔里的怪老是消失，检查刷怪限制：" + f.kind);
                    player.sendMessage(Text.c(Text.TAG + "&c怪物刷不出来，这一局先结算，请告诉服主"));
                    plugin.finish(this, AbyssPlugin.End.LEAVE);
                    return;
                }
                Foe again = spawn(f.kind, Arena.randomSpot(world, slot, room, player.getLocation(), 5, rnd));
                if (f.kind.boss()) {
                    boss = new BossFight(plugin, this, again);
                }
            }
        }
        for (Foe f : foes.values()) {
            if (!contains(f.mob.getLocation())) {
                f.mob.teleport(Arena.randomSpot(world, slot, room, player.getLocation(), 5, rnd));
            }
            if (n % 4 == 0 && f.mob.getTarget() != player) {
                f.mob.setTarget(player);
            }
            // 一波拖太久就让剩下的怪发光，好找
            if (System.currentTimeMillis() - waveStart > 40_000) {
                f.mob.setGlowing(true);
            }
        }
        if (boss != null) {
            Foe b = boss.foe();
            bar.name(Text.c("&5第 " + floor + " 层 &7· &c&l" + b.kind.title + " &f"
                    + Math.max(0, Math.round(b.mob.getHealth() * b.scale)) + "/" + Math.round(b.maxHp)));
            bar.progress((float) Math.clamp(b.mob.getHealth() / b.mob.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
            if (b.mob.isValid() && !b.mob.isDead()) {
                boss.tick();
            } else {
                clearFoes();   // 首领倒了，召来的小怪一起消失
            }
        } else {
            bar.name(Text.c("&5第 " + floor + " 层 &7· &f" + Arena.SCENES[Arena.scene(room)]
                    + " &7· &f第 " + wave + "/" + waves + " 波 &7· &f剩 &c" + foes.size() + " &f只"));
            bar.progress((float) Math.clamp((double) foes.size() / Math.max(1, waveTotal), 0, 1));
        }
        if (foes.isEmpty()) {
            if (wave < waves) {
                nextWave();
            } else {
                floorCleared();
            }
        }
    }

    /** 塔里一律冒险模式、不能飞。 */
    private void enforce() {
        if (player.getGameMode() != GameMode.ADVENTURE) {
            player.setGameMode(GameMode.ADVENTURE);
        }
        if (player.getAllowFlight() || player.isFlying()) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
        if (player.isGliding()) {
            player.setGliding(false);
        }
    }

    // ---------- 清层和祝福 ----------

    private void floorCleared() {
        long sec = (System.currentTimeMillis() - fightStart) / 1000;
        int skip = cfg().getInt("skip-seconds", 20);
        cleared = floor;
        picks = 1;
        boolean jump = skip > 0 && sec < skip && !isBoss(floor) && !isBoss(floor + 1);
        if (jump) {
            cleared = floor + 1;
            picks = 2;
        }
        sweep();
        heal(player.getAttribute(Attribute.MAX_HEALTH).getValue() * cfg().getDouble("heal-per-floor", 0.15));
        player.playSound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.3f);
        player.sendMessage(Text.c(Text.TAG + "第 &d" + floor + " &f层已清，用时 " + sec + " 秒"
                + (jump ? "，&a势如破竹！&f直接跳过第 " + (floor + 1) + " 层，祝福选两次" : "")));
        bar.progress(1f);
        offerNext();
    }

    private void offerNext() {
        List<Bless> l = new ArrayList<>();
        for (Bless b : Bless.values()) {
            if (level(b) < Bless.MAX) {
                l.add(b);
            }
        }
        if (picks <= 0 || l.isEmpty()) {
            if (l.isEmpty()) {
                heal(player.getAttribute(Attribute.MAX_HEALTH).getValue());
                player.sendMessage(Text.c(Text.TAG + "祝福已经全满，生命回满"));
            }
            go(cleared + 1);
            return;
        }
        Collections.shuffle(l, rnd);
        offer = List.copyOf(l.subList(0, Math.min(3, l.size())));
        state = State.CHOOSE;
        chooseUntil = System.currentTimeMillis() + cfg().getInt("choose-seconds", 45) * 1000L;
        player.sendMessage(Text.c(Text.TAG + "选一个祝福 &e&n[点这里打开]")
                .clickEvent(ClickEvent.runCommand("/shenyuan zhufu")));
        // 晚半秒弹，免得正在连点时误选
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (state == State.CHOOSE && player.isOnline()) {
                Menus.choose(this, player);
            }
        }, 10);
    }

    void pick(int i) {
        if (state != State.CHOOSE || i < 0 || i >= offer.size()) {
            return;
        }
        Bless b = offer.get(i);
        bless.merge(b, 1, Integer::sum);
        picks--;
        state = State.MOVING;
        applyAttributes();
        if (b == Bless.SHENGJI) {
            heal(4);
        }
        player.closeInventory();
        player.playSound(player, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
        player.sendMessage(Text.c(Text.TAG + "获得祝福 " + b.title + " " + level(b) + " 级&7：" + b.describe(level(b))));
        offerNext();
    }

    /** 管理员测试用：直接给祝福。 */
    void grant(Bless b, int level) {
        bless.put(b, Math.clamp(level, 1, Bless.MAX));
        applyAttributes();
    }

    private void applyAttributes() {
        set(Attribute.MOVEMENT_SPEED, K_SPEED, value(Bless.JIFENG) / 100.0, AttributeModifier.Operation.ADD_SCALAR);
        set(Attribute.ATTACK_SPEED, K_ATTACK, value(Bless.JIFENG) / 100.0, AttributeModifier.Operation.ADD_SCALAR);
        set(Attribute.MAX_HEALTH, K_HEALTH, value(Bless.SHENGJI), AttributeModifier.Operation.ADD_NUMBER);
    }

    private void set(Attribute a, NamespacedKey key, double v, AttributeModifier.Operation op) {
        AttributeInstance in = player.getAttribute(a);
        in.removeModifier(key);
        if (v > 0) {
            // transient：不写进存档，崩服也不会留在玩家身上
            in.addTransientModifier(new AttributeModifier(key, v, op, EquipmentSlotGroup.ANY));
        }
    }

    void heal(double v) {
        if (v > 0 && !player.isDead()) {
            player.setHealth(Math.min(player.getAttribute(Attribute.MAX_HEALTH).getValue(), player.getHealth() + v));
        }
    }

    // ---------- 战斗（Listener 调过来） ----------

    /** 玩家打怪：返回算上祝福的真实伤害。 */
    double onHit(Foe f, double dmg, boolean sweepAttack) {
        double hpLeft = f.mob.getHealth() * f.scale;
        if (level(Bless.KUANGZHAN) > 0 && player.getHealth() < player.getAttribute(Attribute.MAX_HEALTH).getValue() / 2) {
            dmg *= 1 + value(Bless.KUANGZHAN) / 100.0;
        }
        if (level(Bless.HANSHUANG) > 0) {
            if (f.mob.hasPotionEffect(PotionEffectType.SLOWNESS)) {
                dmg *= 1.2;
            } else if (rnd.nextInt(100) < value(Bless.HANSHUANG)) {
                f.mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, f.kind.boss() ? 0 : 2, false, false));
                world.spawnParticle(Particle.SNOWFLAKE, f.mob.getLocation().add(0, 1, 0), 15, 0.3, 0.6, 0.3, 0.02);
            }
        }
        int line = value(Bless.CHUJUE);
        if (line > 0) {
            if (f.kind.boss()) {
                if (hpLeft < f.maxHp * 0.3) {
                    dmg *= 1 + line / 100.0;
                }
            } else if (hpLeft - dmg < f.maxHp * line / 100.0) {
                dmg = Math.max(dmg, f.maxHp * 10);
                world.spawnParticle(Particle.SWEEP_ATTACK, f.mob.getLocation().add(0, 1, 0), 1);
            }
        }
        if (!sweepAttack && level(Bless.LIANSUO) > 0 && ++hits % 5 == 0) {
            chain(f, dmg * value(Bless.LIANSUO) / 100.0);
        }
        return dmg;
    }

    /** 实际造成伤害之后回血。 */
    void lifesteal(double real) {
        heal(Math.min(3, real * value(Bless.SHIXUE) / 100.0));
    }

    private void chain(Foe from, double dmg) {
        Location a = from.mob.getLocation().add(0, 1, 0);
        List<Foe> near = new ArrayList<>(foes.values());
        near.removeIf(f -> f == from || f.mob.getLocation().distanceSquared(a) > 64);
        near.sort(java.util.Comparator.comparingDouble(f -> f.mob.getLocation().distanceSquared(a)));
        List<Foe> hit = new ArrayList<>(near.subList(0, Math.min(3, near.size())));
        if (hit.isEmpty()) {
            hit.add(from);   // 旁边没别的怪就再劈它自己（单挑首领也有用）
        }
        world.playSound(a, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.4f, 1.6f);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Foe f : hit) {
                BossFight.line(world, a, f.mob.getLocation().add(0, 1, 0), Particle.ELECTRIC_SPARK);
                raw(f, dmg);
            }
        });
    }

    /** 不带来源的伤害（祝福打出来的），不再触发祝福和装备加成。 */
    void raw(Foe f, double real) {
        if (state != State.FIGHT || !f.mob.isValid() || f.mob.isDead()) {
            return;
        }
        int keep = f.mob.getNoDamageTicks();
        f.mob.setNoDamageTicks(0);
        f.mob.damage(real);
        f.mob.setNoDamageTicks(keep);
    }

    void onFoeDeath(LivingEntity e) {
        Foe f = foes.remove(e.getUniqueId());
        if (f == null || state != State.FIGHT || level(Bless.YUJIN) <= 0 || f.kind.boss()) {
            return;
        }
        double dmg = f.maxHp * value(Bless.YUJIN) / 100.0;
        Location at = e.getLocation().add(0, 0.8, 0);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            world.spawnParticle(Particle.FLAME, at, 40, 1.2, 0.6, 1.2, 0.05);
            world.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.4f, 1.5f);
            for (Foe o : new ArrayList<>(foes.values())) {
                if (o.mob.getLocation().distanceSquared(at) <= 3.5 * 3.5) {
                    raw(o, dmg);
                }
            }
        }, 2);
    }

    /** 被怪打到：荆棘反弹。 */
    void thorns(Foe f) {
        if (level(Bless.JINGJI) > 0) {
            double d = f.damage * value(Bless.JINGJI) / 100.0;
            Bukkit.getScheduler().runTask(plugin, () -> raw(f, d));
        }
    }

    /** 倒下：这一刻起不再受伤，下一 tick 结算。 */
    void down() {
        state = State.MOVING;
        clearFoes();
        player.playSound(player, Sound.ENTITY_WITHER_DEATH, 0.5f, 0.7f);
    }

    void hint(String s) {
        player.sendActionBar(Text.c(s));
    }

    boolean live(int f) {
        return state == State.FIGHT && floor == f && player.isOnline();
    }

    int cleared() {
        return cleared;
    }

    String blessText() {
        if (bless.isEmpty()) {
            return "&7无";
        }
        StringBuilder sb = new StringBuilder();
        bless.forEach((b, l) -> sb.append(sb.isEmpty() ? "" : "&7、").append(b.title).append(' ').append(l));
        return sb.toString();
    }

    /** 收尾：清怪、清祝福、去掉血条。传送和发奖由 AbyssPlugin.finish 做。 */
    void end() {
        state = State.ENDED;
        clearFoes();
        bless.clear();
        applyAttributes();
        player.hideBossBar(bar);
        if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menus.Choose) {
            player.closeInventory();
        }
        player.setFireTicks(0);
        player.setFallDistance(0);
        player.setFreezeTicks(0);
        AttributeInstance max = player.getAttribute(Attribute.MAX_HEALTH);
        if (!player.isDead() && player.getHealth() > max.getValue()) {
            player.setHealth(max.getValue());
        }
        for (PotionEffectType t : List.of(PotionEffectType.SLOWNESS, PotionEffectType.WITHER, PotionEffectType.POISON)) {
            player.removePotionEffect(t);
        }
    }

    static Particle.DustOptions dust(int rgb) {
        return new Particle.DustOptions(Color.fromRGB(rgb), 1.4f);
    }
}
