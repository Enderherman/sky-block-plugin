package pw.mc1800.sg.abyss;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** 一局：1~4 个人从某一层开始往上打，直到全部倒下或离开。 */
final class Run {

    enum State { MOVING, FIGHT, CHOOSE, ENDED }

    /** 塔里的一只怪。scale：真实血量 / 实体血量（血太多时实体血量封顶）。 */
    static final class Foe {
        final Mob mob;
        final Kind kind;
        final double damage;
        final double scale;
        final double maxHp;
        final boolean elite;
        final Set<Affix> affixes;
        /** 带雷霆词缀的怪用它放圈。 */
        BossFight skills;
        Member last;
        double burnDps;
        long burnUntil;
        Member burnBy;
        int shock;
        long shockUntil;
        long frozenUntil;

        Foe(Mob mob, Kind kind, double damage, double scale, double maxHp, boolean elite, Set<Affix> affixes) {
            this.mob = mob;
            this.kind = kind;
            this.damage = damage;
            this.scale = scale;
            this.maxHp = maxHp;
            this.elite = elite;
            this.affixes = affixes;
        }

        boolean has(Affix a) {
            return affixes.contains(a);
        }

        boolean slowed() {
            return mob.hasPotionEffect(PotionEffectType.SLOWNESS);
        }

        /** 防御端的修正：铁壁减伤、感电增伤。 */
        double armor() {
            double m = has(Affix.TIEBI) ? 0.65 : 1;
            return System.currentTimeMillis() < shockUntil ? m * (1 + shock / 100.0) : m;
        }
    }

    private static final double ENTITY_HP_CAP = 1000;
    /** 这么久没人打到怪，就把剩下的怪拉回空地。 */
    private static final long PULL_BACK_MS = 25_000;

    private final AbyssPlugin plugin;
    final int slot;
    final World world;
    /** 管理员从指定层开始的测试局：不发奖、不记纪录。 */
    final boolean test;
    /** 侵蚀等级：怪更强，碎片更多。 */
    final int heat;
    final int startFloor;
    final long startedAt = System.currentTimeMillis();
    private final Random rnd = new Random();
    private final Map<UUID, Foe> foes = new HashMap<>();
    private final List<Member> members = new ArrayList<>();
    /** 开局时的全部队员，上榜用；算单人还是组队也看它。 */
    final List<Player> team;
    private final BossBar bar = BossBar.bossBar(Text.c("&5深渊之塔"), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);

    private State state = State.MOVING;
    private int floor;
    private Room type = Room.FIGHT;
    private int cleared;
    private int room = -1;
    private int waves;
    private int wave;
    private int waveTotal = 1;
    private long fightStart;
    private long waveStart;
    /** 上次有人打到怪的时间。 */
    private long lastHit;
    private long chooseUntil;
    private boolean doors;
    private int quiet;
    private int vanished;
    private boolean first = true;
    /** 诅咒宝箱：下一场架怪的伤害倍数。 */
    private double curse = 1;
    private double curseNow = 1;
    private BossFight boss;
    /** 每层用时，结束时写进日志，调数值用。 */
    private final StringBuilder times = new StringBuilder();
    /** 自己发起的传送放行。 */
    boolean moving;
    /** 首领技能直接造成的伤害，0 = 普通攻击。 */
    double skillDamage;

    Run(AbyssPlugin plugin, List<Player> players, int slot, World world, int startFloor, int heat, boolean test) {
        this.plugin = plugin;
        this.slot = slot;
        this.world = world;
        this.test = test;
        this.heat = heat;
        this.startFloor = startFloor;
        for (Player p : players) {
            members.add(new Member(plugin, this, p));
        }
        this.team = List.copyOf(players);
    }

    List<Member> members() {
        return members;
    }

    Member member(Entity p) {
        for (Member m : members) {
            if (m.player.getUniqueId().equals(p.getUniqueId())) {
                return m;
            }
        }
        return null;
    }

    Member leader() {
        return members.isEmpty() ? null : members.getFirst();
    }

    List<Member> alive() {
        List<Member> l = new ArrayList<>();
        for (Member m : members) {
            if (m.alive()) {
                l.add(m);
            }
        }
        return l;
    }

    int floor() {
        return floor;
    }

    int room() {
        return room;
    }

    Room type() {
        return type;
    }

    State state() {
        return state;
    }

    String times() {
        return times.toString();
    }

    long waveAge() {
        return System.currentTimeMillis() - waveStart;
    }

    long chooseLeft() {
        return Math.max(0, (chooseUntil - System.currentTimeMillis() + 999) / 1000);
    }

    Collection<Foe> foes() {
        return new ArrayList<>(foes.values());
    }

    Foe foe(Entity e) {
        return foes.get(e.getUniqueId());
    }

    List<Foe> near(Location at, double r) {
        List<Foe> l = new ArrayList<>();
        for (Foe f : foes.values()) {
            if (f.mob.getLocation().distanceSquared(at) <= r * r) {
                l.add(f);
            }
        }
        return l;
    }

    boolean contains(Location l) {
        return room >= 0 && l.getWorld().equals(world) && Arena.inside(l, slot, room);
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    /** 前 late-floor 层按平时的倍率涨，之后换一档。 */
    private double grow(String key, double def, double late, int f) {
        int knee = cfg().getInt("difficulty.late-floor", 30);
        return cfg().getDouble("difficulty." + key, def)
                * Math.pow(cfg().getDouble("difficulty." + key + "-growth", 1.13), Math.min(f, knee) - 1)
                * Math.pow(cfg().getDouble("difficulty." + key + "-growth-late", late), Math.max(0, f - knee));
    }

    double baseHp(int f) {
        return grow("hp", 20, 1.16, f) * (1 + heat * cfg().getDouble("heat.hp", 0.08))
                * (1 + (alive().size() - 1) * cfg().getDouble("team.hp-per-player", 0.45));
    }

    double baseDamage(int f) {
        return grow("damage", 4, 1.12, f) * (1 + heat * cfg().getDouble("heat.damage", 0.06)) * curseNow;
    }

    static boolean isBoss(int f) {
        return f % 5 == 0;
    }

    void sayAll(String s) {
        for (Member m : members) {
            m.say(s);
        }
    }

    // ---------- 开始和换层 ----------

    void begin() {
        cleared = startFloor - 1;
        for (Member m : members) {
            Player p = m.player;
            m.cleared = cleared;
            plugin.store().saveReturn(p, p.getLocation(), p.getGameMode());
            p.closeInventory();
            p.leaveVehicle();
            p.eject();
            for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) {
                if (e.getType().equals(PotionEffectType.WITHER) || e.getType().equals(PotionEffectType.POISON)) {
                    p.removePotionEffect(e.getType());
                }
            }
            m.applyAttributes();
        }
        go(startFloor, isBoss(startFloor) ? Room.BOSS : Room.FIGHT, -1);
    }

    /** scene：指定场景，-1 = 随机。 */
    private void go(int next, Room t, int scene) {
        state = State.MOVING;
        doors = false;
        clearFoes();
        for (Member m : members) {
            m.current = null;
            if (m.player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menus.Page) {
                m.player.closeInventory();
            }
        }
        floor = next;
        type = t;
        if (next % 5 == 1) {
            quiet = 0;
        }
        if (t == Room.BOSS) {
            room = Arena.NORMAL + (next / 5 - 1) % Arena.SCENES.length;
        } else if (!t.fight()) {
            quiet++;
            room = Arena.UTIL + Arena.QUIET.indexOf(t);
        } else {
            int s = scene >= 0 ? scene : otherScene(-1);
            int last = room;
            do {
                room = s * Arena.LAYOUTS + rnd.nextInt(Arena.LAYOUTS);
            } while (room == last);
        }
        Location to = Arena.entry(world, slot, room);
        int target = room;
        // 先把整间房的区块生成好再传送
        List<CompletableFuture<?>> load = new ArrayList<>();
        Location mid = Arena.center(world, slot, room);
        for (int x = -24; x <= 24; x += 16) {
            for (int z = -24; z <= 24; z += 16) {
                load.add(world.getChunkAtAsync(mid.clone().add(x, 0, z)));
            }
        }
        CompletableFuture.allOf(load.toArray(new CompletableFuture[0]))
                .whenComplete((v, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (state != State.MOVING || room != target) {
                        return;
                    }
                    for (Member m : new ArrayList<>(members)) {
                        if (err != null || !move(m, to)) {
                            plugin.getLogger().warning("传送失败：" + m.player.getName() + " 第 " + floor + " 层 " + err);
                            plugin.leave(m, AbyssPlugin.End.LEAVE);
                        }
                    }
                    if (!members.isEmpty() && state == State.MOVING) {
                        arrive();
                    }
                }));
    }

    private int otherScene(int not) {
        int now = room >= 0 && room < Arena.NORMAL ? Arena.scene(room) : -1;
        int s;
        do {
            s = rnd.nextInt(Arena.SCENES.length);
        } while (s == now || s == not);
        return s;
    }

    private boolean move(Member m, Location to) {
        moving = true;
        try {
            return m.player.teleport(to.clone().add(rnd.nextDouble() - 0.5, 0, rnd.nextDouble() - 0.5),
                    PlayerTeleportEvent.TeleportCause.PLUGIN);
        } finally {
            moving = false;
        }
    }

    private void arrive() {
        sweep();
        for (Member m : members) {
            Player p = m.player;
            if (m.down) {
                m.down = false;
                p.setGameMode(GameMode.ADVENTURE);
                p.setHealth(Math.max(1, m.maxHealth() * 0.4));
                m.say("&a队友清完了上一层，你站起来了");
            }
            enforce(m);
            p.setFallDistance(0);
            p.setVelocity(new org.bukkit.util.Vector());
            if (first) {
                p.setHealth(m.maxHealth());
                p.setFoodLevel(20);
                p.setSaturation(10);
                p.setFireTicks(0);
            }
            p.showBossBar(bar);
        }
        boolean b = type == Room.BOSS;
        String name = b ? bossKind().title : type.fight() ? Arena.SCENES[Arena.scene(room)] : type.title;
        String sub = b ? "&f首领 · &c" + name : type == Room.ELITE ? "&f精英 · &6" + name : "&f" + name;
        bar.name(Text.c("&5第 " + floor + " 层 &7· &f" + name));
        bar.progress(1f);
        bar.color(b ? BossBar.Color.RED : type == Room.ELITE ? BossBar.Color.YELLOW
                : type.fight() ? BossBar.Color.PURPLE : BossBar.Color.GREEN);
        for (Member m : members) {
            m.player.showTitle(Title.title(Text.c((b ? "&c" : "&5") + "第 " + floor + " 层"), Text.c(sub),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1400), Duration.ofMillis(300))));
            m.player.playSound(m.player, b ? Sound.ENTITY_WITHER_SPAWN : Sound.BLOCK_END_PORTAL_FRAME_FILL, 0.6f, 0.8f);
        }
        if (first) {
            first = false;
            for (Member m : members) {
                Rewards.opening(this, m);
            }
            if (members.stream().anyMatch(m -> !m.queue.isEmpty())) {
                choose();   // 先手天赋、从高层开始的补偿，选完再开打
                return;
            }
        }
        enterRoom();
    }

    /** 真正开始这一层。 */
    private void enterRoom() {
        state = State.MOVING;
        int f = floor;
        if (!type.fight()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (state == State.MOVING && floor == f) {
                    cleared = floor;
                    for (Member m : members) {
                        m.cleared = cleared;
                        Rewards.quietRoom(this, m);
                    }
                    times.append(floor).append(type.title).append(' ');
                    choose();
                }
            }, 25);
            return;
        }
        curseNow = curse;
        curse = 1;
        waves = type != Room.FIGHT ? 1 : floor >= cfg().getInt("difficulty.third-wave-floor", 12) ? 3 : 2;
        wave = 0;
        for (Member m : members) {
            m.floorStart();
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (state == State.MOVING && floor == f && !members.isEmpty()) {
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

    private Player anyone() {
        List<Member> l = alive();
        return (l.isEmpty() ? members.getFirst() : l.get(rnd.nextInt(l.size()))).player;
    }

    private Set<Affix> affixes(int n, Affix... from) {
        List<Affix> l = new ArrayList<>(List.of(from));
        Collections.shuffle(l, rnd);
        Set<Affix> s = EnumSet.noneOf(Affix.class);
        s.addAll(l.subList(0, Math.min(n, l.size())));
        return s;
    }

    private void nextWave() {
        wave++;
        waveStart = System.currentTimeMillis();
        if (type == Room.BOSS) {
            // 打过一轮首领之后，再遇到会带词缀
            int n = floor > 60 ? 2 : floor > 30 ? 1 : 0;
            Foe f = spawn(bossKind(), Arena.center(world, slot, room).add(0, 0, 6), false,
                    affixes(n, Affix.KUANGBAO, Affix.TIEBI, Affix.LEITING, Affix.HANBING));
            boss = new BossFight(plugin, this, f);
            waveTotal = 1;
            if (n > 0) {
                sayAll("&c这个首领带着词缀：&f" + affixText(f.affixes));
            }
        } else {
            List<Kind> pool = new ArrayList<>();
            for (Kind k : Kind.values()) {
                if (k.scene == Arena.scene(room) && floor >= k.minFloor) {
                    for (int i = 0; i < k.weight; i++) {
                        pool.add(k);
                    }
                }
            }
            int team = alive().size();
            double n = Math.min(cfg().getInt("difficulty.wave-base", 3) + floor / Math.max(1, cfg().getInt("difficulty.wave-step", 4)),
                    cfg().getInt("difficulty.wave-max", 7));
            n *= 1 + (team - 1) * cfg().getDouble("team.count-per-player", 0.3);
            if (type == Room.ELITE) {
                n = Math.max(2, n * 0.5);
                for (int i = 0; i < (team >= 3 ? 2 : 1); i++) {
                    Kind k = pool.get(rnd.nextInt(pool.size()));
                    while (k.hp < 0.6) {
                        k = pool.get(rnd.nextInt(pool.size()));   // 小虫子不当精英
                    }
                    Foe f = spawn(k, Arena.randomSpot(world, slot, room, anyone().getLocation(), 9, rnd), true,
                            affixes(floor >= 25 ? 3 : floor >= 12 ? 2 : 1, Affix.values()));
                    sayAll("&6精英 " + k.title + " &f词缀：" + affixText(f.affixes));
                }
            }
            int blaze = 0;
            for (int i = 0; i < Math.round(n); i++) {
                Kind k = pool.get(rnd.nextInt(pool.size()));
                if (k == Kind.LIEYAN && ++blaze > 2) {
                    k = Kind.JIAOSHI;
                }
                spawn(k, Arena.randomSpot(world, slot, room, anyone().getLocation(), 7, rnd), false, Set.of());
            }
            waveTotal = foes.size();
        }
        for (Member m : members) {
            m.player.playSound(m.player, Sound.ENTITY_ZOMBIE_AMBIENT, 0.6f, 0.6f);
            m.waveStart();
        }
    }

    static String affixText(Set<Affix> s) {
        StringBuilder sb = new StringBuilder();
        for (Affix a : s) {
            sb.append(sb.isEmpty() ? "" : "&7；").append("&e").append(a.title).append("&7（").append(a.desc).append("）");
        }
        return sb.toString();
    }

    Foe spawn(Kind k, Location at) {
        return spawn(k, at, false, Set.of());
    }

    private Foe spawn(Kind k, Location at, boolean elite, Set<Affix> affixes) {
        double hp = baseHp(floor) * k.hp * (k.boss() ? cfg().getDouble("difficulty.boss-hp", 16) * (1 + (alive().size() - 1)
                * cfg().getDouble("team.boss-extra", 0.25)) : elite ? cfg().getDouble("difficulty.elite-hp", 5) : 1);
        double dmg = baseDamage(floor) * k.dmg * (k.boss() ? cfg().getDouble("difficulty.boss-damage", 1.4) : elite ? 1.25 : 1);
        boolean wild = affixes.contains(Affix.KUANGBAO);
        double damage = wild ? dmg * 1.3 : dmg;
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
                sp.setBaseValue(sp.getBaseValue() * k.speed * (wild ? 1.2 : 1));
                if (k.boss() || elite) {
                    x.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(k.boss() ? 0.9 : 0.5);
                }
                if (elite) {
                    AttributeInstance sc = x.getAttribute(Attribute.SCALE);
                    sc.setBaseValue(sc.getBaseValue() * 1.25);
                    x.setGlowing(true);
                }
                StringBuilder pre = new StringBuilder();
                affixes.forEach(a -> pre.append(a.title).append("·"));
                x.customName(Text.c((k.boss() ? "&c&l" : elite ? "&6&l" : "&f") + pre + k.title));
                x.setCustomNameVisible(k.boss() || elite);
            });
        } finally {
            plugin.spawning = false;
        }
        Foe f = new Foe(m, k, damage, hp / m.getAttribute(Attribute.MAX_HEALTH).getValue(), hp, elite, affixes);
        if (f.has(Affix.LEITING)) {
            f.skills = new BossFight(plugin, this, f);
        }
        foes.put(m.getUniqueId(), f);
        m.setTarget(anyone());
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
        for (Member m : members) {
            enforce(m);
        }
        if (state == State.CHOOSE) {
            tickChoose(n);
        } else if (state == State.FIGHT) {
            tickFight(n);
        }
    }

    /**
     * 名单上还有、世界里却没有的怪。正常死亡在 onFoeDeath 里就移出名单了，走到这里的是没有死亡事件就消失的
     * （被别的插件或原版清掉），不处理的话会一直显示剩一只，过不了层。
     * 血已经空了的算打死；还有血的按剩下的血补一只，不能白过一层。返回 false = 这局已经结算。
     */
    private boolean recover(Foe f) {
        foes.remove(f.mob.getUniqueId());
        double left = f.mob.getHealth();
        Location at = f.mob.getLocation();
        plugin.getLogger().warning("塔里的怪没有死亡就消失了：第 " + floor + " 层 " + f.kind.title + "，剩血 "
                + Math.round(left * f.scale) + "/" + Math.round(f.maxHp) + "，开打 " + waveAge() / 1000 + " 秒，位置 "
                + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ());
        if (left <= 0) {
            died(f, at);
            return true;
        }
        if (++vanished > 20) {
            sayAll("&c怪物刷不出来，这一局先结算，请告诉服主");
            for (Member m : new ArrayList<>(members)) {
                plugin.leave(m, AbyssPlugin.End.LEAVE);
            }
            return false;
        }
        Foe again = spawn(f.kind, Arena.randomSpot(world, slot, room, anyone().getLocation(), 5, rnd), f.elite, f.affixes);
        again.mob.setHealth(Math.clamp(left, 1, again.mob.getAttribute(Attribute.MAX_HEALTH).getValue()));
        if (f.kind.boss()) {
            boss = new BossFight(plugin, this, again);
        }
        return true;
    }

    /** 很久没人打到怪：多半是卡在墙里，或者客户端没显示。拉回空地，并让客户端重新加载。 */
    private void pullBack() {
        lastHit = System.currentTimeMillis();
        for (Foe f : foes()) {
            f.mob.teleport(Arena.randomSpot(world, slot, room, anyone().getLocation(), 3, rnd));
            f.mob.setGlowing(true);
            for (Member m : members) {
                m.player.hideEntity(plugin, f.mob);
                m.player.showEntity(plugin, f.mob);
            }
        }
        sayAll("&7剩下的怪被拉回了空地，正在发光");
    }

    private void tickFight(int n) {
        for (Foe f : foes()) {
            if (!f.mob.isValid() && !recover(f)) {
                return;
            }
        }
        long now = System.currentTimeMillis();
        for (Foe f : foes()) {
            if (!contains(f.mob.getLocation())) {
                f.mob.teleport(Arena.randomSpot(world, slot, room, anyone().getLocation(), 5, rnd));
            }
            if (!f.mob.isAware() && now >= f.frozenUntil) {
                f.mob.setAware(true);
            }
            if (n % 4 == 0) {
                target(f);
                if (now < f.burnUntil) {
                    raw(f, f.burnDps, f.burnBy);
                    if (f.burnBy != null && f.burnBy.has(Bless.FEIXUE)) {
                        f.burnBy.heal(Math.min(3, f.burnDps * 0.05));
                    }
                    world.spawnParticle(Particle.FLAME, f.mob.getLocation().add(0, 1, 0), 6, 0.25, 0.5, 0.25, 0.01);
                }
            }
            if (n % 24 == 0 && f.skills != null) {
                f.skills.strike();
            }
            // 一波拖太久就让剩下的怪发光，好找
            if (now - waveStart > 40_000) {
                f.mob.setGlowing(true);
            }
        }
        if (n % 4 == 0) {
            for (Member m : members) {
                m.second(n / 4);
            }
            if (!foes.isEmpty() && now - Math.max(lastHit, waveStart) > PULL_BACK_MS) {
                pullBack();
            }
        }
        String name = "&5第 " + floor + " 层 &7· ";
        if (boss != null) {
            Foe b = boss.foe();
            bar.name(Text.c(name + "&c&l" + b.kind.title + " &f"
                    + Math.max(0, Math.round(b.mob.getHealth() * b.scale)) + "/" + Math.round(b.maxHp)));
            bar.progress((float) Math.clamp(b.mob.getHealth() / b.mob.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
            if (b.mob.isValid() && !b.mob.isDead()) {
                boss.tick();
            } else {
                clearFoes();   // 首领倒了，召来的小怪一起消失
            }
        } else {
            bar.name(Text.c(name + "&f" + Arena.SCENES[Arena.scene(room)] + (type == Room.ELITE ? " &6精英"
                    : " &7· &f第 " + wave + "/" + waves + " 波") + " &7· &f剩 &c" + foes.size() + " &f只"));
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

    /** 追最近的、还站着的人。 */
    private void target(Foe f) {
        Player best = null;
        double d = Double.MAX_VALUE;
        for (Member m : alive()) {
            double q = m.player.getLocation().distanceSquared(f.mob.getLocation());
            if (q < d) {
                d = q;
                best = m.player;
            }
        }
        if (best != null && f.mob.getTarget() != best) {
            f.mob.setTarget(best);
        }
    }

    /** 塔里一律冒险模式、不能飞；倒下的人旁观，出不了这间房。 */
    private void enforce(Member m) {
        Player p = m.player;
        if (m.down) {
            if (p.getGameMode() != GameMode.SPECTATOR) {
                p.setGameMode(GameMode.SPECTATOR);
            }
            if (state != State.MOVING && !contains(p.getLocation())) {
                move(m, Arena.center(world, slot, room).add(0, 4, 0));
            }
            return;
        }
        if (p.getGameMode() != GameMode.ADVENTURE) {
            p.setGameMode(GameMode.ADVENTURE);
        }
        if (p.getAllowFlight() || p.isFlying()) {
            p.setFlying(false);
            p.setAllowFlight(false);
        }
        if (p.isGliding()) {
            p.setGliding(false);
        }
    }

    // ---------- 清层和选择 ----------

    private void floorCleared() {
        long sec = (System.currentTimeMillis() - fightStart) / 1000;
        times.append(floor).append(type == Room.FIGHT ? "" : type.title).append(':').append(sec).append(' ');
        cleared = floor;
        curseNow = 1;
        int skip = cfg().getInt("skip-seconds", 20);
        if (skip > 0 && members.stream().anyMatch(m -> m.has(Relic.SHALOU))) {
            skip += 8;
        }
        // 首领层和它前一层（一定有商人和营地）都不能跳过
        boolean jump = type == Room.FIGHT && sec < skip && !isBoss(floor + 1) && !isBoss(floor + 2);
        if (jump) {
            cleared = floor + 1;
        }
        sweep();
        int coin = cfg().getInt("coins.floor", 12) + floor / 2;
        for (Member m : members) {
            m.cleared = cleared;
            m.heal(m.maxHealth() * (cfg().getDouble("heal-per-floor", 0.15) + m.talent(Talent.YUHE) / 100.0
                    + (m.has(Relic.JIUHU) ? 0.1 : 0)));
            m.earn(coin);
            m.player.playSound(m.player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.3f);
            m.say("第 &d" + floor + " &f层已清，用时 " + sec + " 秒 &7· &f塔币 &e" + m.coins
                    + (jump ? "\n" + Text.TAG + "&a势如破竹！&f直接跳过第 " + (floor + 1) + " 层，祝福选两次" : ""));
            Rewards.fightRoom(this, m, jump ? 2 : 1);
            if (!test) {
                GuildHook.activity(m.player, "shenyuan", jump ? 2 : 1);
            }
        }
        choose();
    }

    private void choose() {
        state = State.CHOOSE;
        doors = false;
        restartClock();
        for (Member m : members) {
            nextChoice(m, true);
        }
    }

    private void restartClock() {
        chooseUntil = System.currentTimeMillis() + cfg().getInt("choose-seconds", 45) * 1000L;
    }

    /** 拿下一个选择给他看；都选完了就等队友。 */
    private void nextChoice(Member m, boolean delay) {
        m.current = null;
        while (m.current == null && !m.queue.isEmpty()) {
            m.current = m.queue.poll().get();
        }
        if (m.current == null) {
            return;
        }
        m.player.sendMessage(Text.c(Text.TAG + m.current.title + " &e&n[点这里打开]")
                .clickEvent(ClickEvent.runCommand("/shenyuan xuan")));
        Choice c = m.current;
        // 晚半秒弹，免得正在连点时误选
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (state == State.CHOOSE && m.current == c && m.player.isOnline()) {
                Menus.choice(m);
            }
        }, delay ? 10 : 3);
    }

    /** 玩家点了第 i 个。 */
    void pick(Member m, Choice c, int i) {
        if (state != State.CHOOSE || m.current != c || i < 0 || i >= c.options.size()) {
            return;
        }
        Choice.Option o = c.options.get(i);
        if (o.act == null) {
            return;
        }
        if (!o.act.getAsBoolean()) {
            if (state == State.CHOOSE && m.current == c) {
                Menus.choice(m);
            }
            return;
        }
        if (state != State.CHOOSE || m.current != c) {
            return;   // 选的是下一层，已经出发了
        }
        m.player.closeInventory();
        nextChoice(m, false);
        advance();
    }

    void reroll(Member m, Choice c) {
        if (state != State.CHOOSE || m.current != c || c.reroll == null || m.rerolls <= 0) {
            return;
        }
        m.rerolls--;
        m.current = c.reroll.get();
        m.player.playSound(m.player, Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.8f);
        Menus.choice(m);
    }

    /** 所有人都选完：开局的补偿选完就开打，否则队长挑下一层。 */
    void advance() {
        if (state != State.CHOOSE || members.isEmpty() || members.stream().anyMatch(m -> m.current != null)) {
            return;
        }
        if (cleared < floor) {
            enterRoom();
            return;
        }
        if (doors) {
            return;
        }
        doors = true;
        int next = cleared + 1;
        if (isBoss(next)) {
            go(next, Room.BOSS, -1);
            return;
        }
        Choice c = new Choice("&5第 " + next + " 层，往哪走？");
        for (Object[] d : doorsFor(next)) {
            Room t = (Room) d[0];
            int scene = (int) d[1];
            List<String> lore = new ArrayList<>();
            if (scene >= 0) {
                lore.add("&f场景：&b" + Arena.SCENES[scene]);
            }
            lore.add(t.desc);
            if (t == Room.SHOP) {
                lore.add("&f你现在有 &e" + leader().coins + " &f塔币");
            }
            lore.add("");
            lore.add("&e点击前往");
            c.add(t.icon, 1, (t == Room.ELITE ? "&6&l" : t.fight() ? "&c&l" : "&a&l") + t.title, lore, t == Room.ELITE, () -> {
                go(next, t, scene);
                return true;
            });
        }
        if (isBoss(next + 1)) {
            sayAll("&f再下一层就是首领，这层可以去&a商人&f花塔币，或去&a营地&f休整");
        }
        restartClock();
        Member lead = leader();
        lead.queue.add(() -> c);
        nextChoice(lead, false);
        if (members.size() > 1) {
            for (Member m : members) {
                if (m != lead) {
                    m.say("&7等 " + lead.player.getName() + " 挑下一层");
                }
            }
        }
    }

    /** 下一层的门：一定有战斗。首领前一层固定有商人和营地；其余层有几率出不打怪的门，每 5 层最多歇两次。 */
    private List<Object[]> doorsFor(int next) {
        List<Object[]> l = new ArrayList<>();
        int a = otherScene(-1);
        l.add(new Object[]{Room.FIGHT, a});
        if (next >= 3 && rnd.nextInt(100) < cfg().getInt("doors.elite", 55)) {
            l.add(new Object[]{Room.ELITE, otherScene(a)});
        }
        if (isBoss(next + 1)) {
            l.add(new Object[]{Room.SHOP, -1});
            l.add(new Object[]{Room.CAMP, -1});
        } else if (quiet < 2 && type.fight() && next > 2 && rnd.nextInt(100) < cfg().getInt("doors.quiet", 40)) {
            List<Room> q = List.of(Room.CHEST, Room.SHOP, Room.EVENT, Room.EVENT);
            l.add(new Object[]{q.get(rnd.nextInt(q.size())), -1});
        }
        if (l.size() == 1) {
            l.add(new Object[]{Room.FIGHT, otherScene(a)});
        }
        return l;
    }

    private void tickChoose(int n) {
        long left = chooseLeft();
        if (left <= 0) {
            restartClock();
            for (Member m : new ArrayList<>(members)) {
                Choice c = m.current;
                if (c == null || c.options.isEmpty() || state != State.CHOOSE) {
                    continue;
                }
                pick(m, c, c.fallback >= 0 ? c.fallback : rnd.nextInt(c.options.size()));
            }
            return;
        }
        if (n % 4 == 0) {
            int wait = 0;
            for (Member m : members) {
                wait += m.current != null ? 1 : 0;
            }
            bar.name(Text.c("&5第 " + floor + " 层 &7· &f" + (doors ? "挑下一层" : members.size() > 1 ? "还有 " + wait + " 人在选" : "做个选择")
                    + " &e" + left + " 秒"));
        }
    }

    /** 奇遇里的诅咒：下一场架怪更疼。 */
    void curse(double mult) {
        curse = Math.max(curse, mult);
    }

    // ---------- 战斗（Listener、Member 调过来） ----------

    void slow(Foe f) {
        f.mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, f.kind.boss() ? 0 : 2, false, false));
        world.spawnParticle(Particle.SNOWFLAKE, f.mob.getLocation().add(0, 1, 0), 15, 0.3, 0.6, 0.3, 0.02);
    }

    /** 冻住：不动也不打人。 */
    void freeze(Foe f, int ticks) {
        f.frozenUntil = System.currentTimeMillis() + ticks * 50L;
        f.mob.setAware(false);
        f.mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 9, false, false));
        world.spawnParticle(Particle.SNOWFLAKE, f.mob.getLocation().add(0, 1, 0), 25, 0.4, 0.8, 0.4, 0);
    }

    void ignite(Foe f, double dps, Member by) {
        igniteRaw(f, dps * by.burnScale(), by);
    }

    void igniteRaw(Foe f, double dps, Member by) {
        long now = System.currentTimeMillis();
        // 不叠加，只留更疼的那一份
        if (now >= f.burnUntil || dps >= f.burnDps) {
            f.burnDps = dps;
            f.burnBy = by;
        }
        f.burnUntil = now + 4000;
    }

    /** 祝福打出来的伤害，不再触发攻击类祝福和装备加成。 */
    void raw(Foe f, double real, Member by) {
        if (state != State.FIGHT || real <= 0 || !f.mob.isValid() || f.mob.isDead()) {
            return;
        }
        if (by != null) {
            hit(f, by);
        }
        int keep = f.mob.getNoDamageTicks();
        f.mob.setNoDamageTicks(0);
        f.mob.damage(real);
        f.mob.setNoDamageTicks(keep);
    }

    /** 记下谁打到了这只怪。 */
    void hit(Foe f, Member by) {
        f.last = by;
        lastHit = System.currentTimeMillis();
    }

    void onFoeDeath(LivingEntity e) {
        Foe f = foes.remove(e.getUniqueId());
        if (f != null) {
            died(f, e.getLocation());
        }
    }

    private void died(Foe f, Location at) {
        if (state != State.FIGHT) {
            return;
        }
        int coin = f.kind.boss() ? cfg().getInt("coins.boss", 40) : f.elite ? cfg().getInt("coins.elite", 25) : cfg().getInt("coins.kill", 2);
        for (Member m : members) {
            m.earn(coin);
        }
        if (f.has(Affix.FENLIE)) {
            for (int i = 0; i < 2; i++) {
                spawn(f.kind, at);
            }
        }
        if (f.last != null && f.last.alive()) {
            f.last.onKill(f, at.clone().add(0, 0.8, 0));
        }
    }

    /** 倒下。返回 true = 全队都倒了。 */
    boolean down(Member m) {
        m.down = true;
        m.player.playSound(m.player, Sound.ENTITY_WITHER_DEATH, 0.5f, 0.7f);
        if (!alive().isEmpty()) {
            sayAll("&c" + m.player.getName() + " 倒下了！&f清完这一层就能站起来");
            return false;
        }
        state = State.MOVING;
        clearFoes();
        return true;
    }

    void hint(String s) {
        for (Member m : members) {
            m.player.sendActionBar(Text.c(s));
        }
    }

    boolean live(int f) {
        return state == State.FIGHT && floor == f;
    }

    /** 这局到此为止：不再刷怪、不再等人选。关服时先调它，再逐个结算。 */
    void close() {
        state = State.ENDED;
        clearFoes();
    }

    /** 一个人离队。 */
    void remove(Member m) {
        members.remove(m);
        m.current = null;
        m.queue.clear();
        Player p = m.player;
        p.hideBossBar(bar);
        if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menus.Page) {
            p.closeInventory();
        }
        m.clearAttributes();
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setFreezeTicks(0);
        for (PotionEffectType t : List.of(PotionEffectType.SLOWNESS, PotionEffectType.WITHER, PotionEffectType.POISON)) {
            p.removePotionEffect(t);
        }
        for (Foe f : foes.values()) {
            f.last = f.last == m ? null : f.last;
            f.burnBy = f.burnBy == m ? null : f.burnBy;
        }
        if (members.isEmpty()) {
            close();
        } else if (state == State.CHOOSE) {
            if (doors) {
                doors = false;   // 走的可能是正在挑门的队长，换人重新挑
                members.forEach(x -> x.current = null);
            }
            Bukkit.getScheduler().runTask(plugin, this::advance);
        }
    }

    static Particle.DustOptions dust(int rgb) {
        return new Particle.DustOptions(Color.fromRGB(rgb), 1.4f);
    }
}
