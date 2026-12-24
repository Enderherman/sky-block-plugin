package pw.mc1800.sg.yewai;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** 资源世界野外奇遇：每个玩家各自遇到的野外精英 + 全资源世界轮流发生的随机事件。 */
public final class YewaiPlugin extends JavaPlugin implements Listener {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    /** 本插件刷出来、还活着的怪。 */
    private static final class Wild {
        final String id;
        final String affix;
        final boolean event;
        final long bornAt = System.currentTimeMillis();
        long lonelySince;
        final Map<UUID, Double> damage = new HashMap<>();

        Wild(String id, String affix, boolean event) {
            this.id = id;
            this.affix = affix;
            this.event = event;
        }
    }

    private static final class Walker {
        long nextElite;
        Location lastPos;
        long lastMove;
    }

    private final Random rnd = new Random();
    private final Map<UUID, Wild> wilds = new HashMap<>();
    private final Map<UUID, Walker> walkers = new HashMap<>();

    // 当前事件
    private String event;
    private Location eventAt;
    private int wave;
    private long eventStart, eventEnd, nextEvent, eventLonely;
    private final Map<UUID, Double> eventDamage = new HashMap<>();
    private BossBar bar;
    /** 没被打死就不见了的事件怪（区块卸载、被清理），清完场前要补回来，不能当成打赢。 */
    private final List<String> lost = new ArrayList<>();
    // 陨石和空投
    private long nextBig;
    /** 正在异步找陨石落点的截止时间；过了就当没找到，世界中途重置时不会一直卡着。 */
    private long searchUntil;
    private int coreHits, coreNeed;
    private final Set<UUID> travelled = new HashSet<>();
    private final Map<UUID, Long> lastHurt = new HashMap<>();
    private Landing landing;
    private Codex codex;
    private Ruins ruins;
    private final Set<UUID> viewers = new HashSet<>();
    private boolean aura;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        aura = Bukkit.getPluginManager().getPlugin("AuraSkills") != null;
        landing = new Landing(this);
        codex = new Codex(this);
        ruins = new Ruins(this);
        for (Listener l : List.of(this, landing, codex, ruins)) {
            Bukkit.getPluginManager().registerEvents(l, this);
        }
        if (Bukkit.getPluginManager().isPluginEnabled("BetterStructures")) {
            Bukkit.getPluginManager().registerEvents(new RuinHook(this), this);
            getLogger().info("已接上 BetterStructures 的野外遗迹");
        }
        Bukkit.getScheduler().runTaskLater(this, landing::recover, 200L); // 资源世界可能由别的插件晚一点加载
        Bukkit.getScheduler().runTask(this, ruins::cleanLoaded);
        Bukkit.getScheduler().runTaskTimer(this, ruins::hint, 100L, 100L);
        scheduleEvent();
        scheduleBig();
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 40L, 20L);
        Bukkit.getScheduler().runTask(this, this::check);
    }

    @Override
    public void onDisable() {
        endEvent(null);
        for (UUID u : new ArrayList<>(wilds.keySet())) {
            remove(u);
        }
        wilds.clear();
    }

    /** 启动和重载时核对：怪和物品在 MythicMobs 里都要有。 */
    private int check() {
        int bad = 0;
        Set<String> mobs = new HashSet<>(section("mobs").getKeys(false));
        List<String> loot = new ArrayList<>();
        for (String m : section("mobs").getKeys(false)) {
            loot.addAll(section("mobs").getStringList(m + ".loot"));
        }
        ConfigurationSection types = section("event.types");
        for (String t : types.getKeys(false)) {
            loot.addAll(types.getStringList(t + ".loot"));
            loot.addAll(types.getStringList(t + ".drip"));
            loot.addAll(types.getStringList(t + ".pool"));
            for (List<String> w : waves(t)) {
                w.forEach(s -> mobs.add(s.split("\\s+")[0]));
            }
        }
        for (String k : section("ruins.kinds").getKeys(false)) {
            loot.addAll(section("ruins.kinds").getStringList(k + ".loot"));
        }
        for (String m : mobs) {
            if (MythicBukkit.inst().getMobManager().getMythicMob(m).isEmpty()) {
                getLogger().warning("MythicMobs 里没有怪物 " + m);
                bad++;
            }
        }
        for (String s : new HashSet<>(loot.stream().map(x -> x.split("\\s+")[0]).toList())) {
            if (MythicBukkit.inst().getItemManager().getItemStack(s) == null) {
                getLogger().warning("MythicMobs 里没有物品 " + s);
                bad++;
            }
        }
        getLogger().info("野外奇遇：世界 " + getConfig().getStringList("worlds") + "，精英 " + section("mobs").getKeys(false).size()
                + " 种，事件 " + types.getKeys(false).size() + " 种，缺少的怪物或物品 " + bad + " 个");
        return bad;
    }

    // ------------------------------------------------------------------ 小工具

    Random rnd() {
        return rnd;
    }

    Codex codex() {
        return codex;
    }

    Ruins ruins() {
        return ruins;
    }

    static Component c(String s) {
        return LEGACY.deserialize(s);
    }

    void msg(CommandSender s, String text) {
        s.sendMessage(c(getConfig().getString("prefix", "") + text));
    }

    ConfigurationSection section(String path) {
        ConfigurationSection s = getConfig().getConfigurationSection(path);
        return s != null ? s : getConfig().createSection(path);
    }

    private long between(List<Integer> range, long def) {
        if (range.size() < 2) {
            return def;
        }
        return range.get(0) + rnd.nextInt(Math.max(1, range.get(1) - range.get(0) + 1));
    }

    boolean allowed(World w) {
        return w != null && getConfig().getStringList("worlds").contains(w.getName());
    }

    List<Player> players() {
        List<Player> l = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (allowed(p.getWorld())) {
                l.add(p);
            }
        }
        return l;
    }

    private String envOf(Location l) {
        World w = l.getWorld();
        switch (w.getEnvironment()) {
            case NETHER -> {
                return "nether";
            }
            case THE_END -> {
                return "end";
            }
            default -> {
                int top = w.getHighestBlockYAt(l.getBlockX(), l.getBlockZ(), HeightMap.MOTION_BLOCKING_NO_LEAVES);
                if (l.getBlockY() >= top - 4) {
                    return "surface";
                }
                return l.getBlockY() < 0 ? "deep" : "cave";
            }
        }
    }

    private void scheduleEvent() {
        nextEvent = System.currentTimeMillis() + between(getConfig().getIntegerList("event.interval-minutes"), 45) * 60_000L;
    }

    private void scheduleBig() {
        nextBig = System.currentTimeMillis() + between(getConfig().getIntegerList("event.big.interval-minutes"), 90) * 60_000L;
    }

    /** 陨石、空投返回 yunshi / kongtou，普通事件返回空。 */
    private String kind(String type) {
        return section("event.types." + type).getString("kind", "");
    }

    private void scheduleElite(Walker w) {
        long secs = between(getConfig().getIntegerList("elite.interval-minutes"), 9) * 60 + rnd.nextInt(60);
        if (event != null && section("event.types." + event).contains("elite-interval-seconds")) {
            secs = between(section("event.types." + event).getIntegerList("elite-interval-seconds"), 120);
        }
        w.nextElite = System.currentTimeMillis() + secs * 1000L;
    }

    // ------------------------------------------------------------------ 每秒

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Walker w = walkers.get(p.getUniqueId());
            if (!allowed(p.getWorld())) {
                if (w != null) {
                    w.lastPos = null; // 离开资源世界时计时停住，不会一回来就刷
                    w.nextElite += 1000L;
                }
                continue;
            }
            if (w == null) {
                w = new Walker();
                walkers.put(p.getUniqueId(), w);
                scheduleElite(w);
            }
            if (w.lastPos == null || w.lastPos.getWorld() != p.getWorld() || w.lastPos.distanceSquared(p.getLocation()) > 36) {
                w.lastPos = p.getLocation();
                w.lastMove = now;
            }
            if (now - w.lastMove > getConfig().getLong("elite.afk-minutes", 3) * 60_000L) {
                w.nextElite += 1000L;
                continue;
            }
            if (getConfig().getBoolean("elite.enabled", true) && now >= w.nextElite) {
                if (ready(p) && trySpawnElite(p, null)) {
                    scheduleElite(w);
                } else {
                    w.nextElite = now + 30_000L;
                }
            }
        }
        tickWilds(now);
        tickEvent(now);
        if (event == null && now >= searchUntil && now >= nextBig && getConfig().getBoolean("event.big.enabled", true)) {
            nextBig = now + 60_000L; // 没找到落点或没人在，一分钟后再试；成功开场时会重排
            startBig(null, null, null);
        }
    }

    private boolean ready(Player p) {
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE || p.isDead() || p.isFlying() || p.isGliding()) {
            return false;
        }
        if (p.getHealth() < maxHealth(p) * getConfig().getDouble("elite.min-health", 0.5)) {
            return false;
        }
        for (UUID u : wilds.keySet()) { // 身边还有没打完的就先不刷
            Entity e = Bukkit.getEntity(u);
            if (e != null && e.getWorld() == p.getWorld() && e.getLocation().distanceSquared(p.getLocation()) < 48 * 48) {
                return false;
            }
        }
        return true;
    }

    private static double maxHealth(LivingEntity e) {
        AttributeInstance a = e.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    private void tickWilds(long now) {
        long life = getConfig().getLong("elite.lifetime-minutes", 6) * 60_000L;
        for (var it = wilds.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            Entity e = Bukkit.getEntity(en.getKey());
            Wild w = en.getValue();
            if (e == null || !e.isValid()) {
                if (w.event && event != null) {
                    lost.add(w.id + " 1");
                }
                it.remove();
                continue;
            }
            boolean near = nearest(e.getLocation(), 64) != null;
            w.lonelySince = near ? 0 : w.lonelySince == 0 ? now : w.lonelySince;
            boolean lonely = w.lonelySince > 0 && now - w.lonelySince > 60_000L;
            if (!allowed(e.getWorld()) || !w.event && (lonely || now - w.bornAt > life)) {
                e.getWorld().spawnParticle(Particle.LARGE_SMOKE, e.getLocation().add(0, 1, 0), 20, 0.4, 0.8, 0.4, 0.01);
                it.remove();
                e.remove();
            }
        }
    }

    private Player nearest(Location l, double r) {
        Player best = null;
        double bd = r * r;
        for (Player p : l.getWorld().getPlayers()) {
            double d = p.getLocation().distanceSquared(l);
            if (d <= bd && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    private void remove(UUID u) {
        wilds.remove(u);
        Entity e = Bukkit.getEntity(u);
        if (e != null) {
            e.remove();
        }
    }

    // ------------------------------------------------------------------ 刷怪

    private boolean trySpawnElite(Player p, String force) {
        Location at = p.getLocation();
        String env = envOf(at);
        ConfigurationSection mobs = section("mobs");
        if (force == null && env.equals("surface") && at.getWorld().isDayTime()
                && rnd.nextDouble() > getConfig().getDouble("elite.day-surface-chance", 0.5)) {
            return false;
        }
        String biome = at.getBlock().getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
        List<String> pool = new ArrayList<>();
        for (String id : mobs.getKeys(false)) {
            List<String> bs = mobs.getStringList(id + ".biomes");
            if (!mobs.getStringList(id + ".env").contains(env) || !bs.isEmpty() && bs.stream().noneMatch(biome::contains)) {
                continue;
            }
            for (int i = 0; i < mobs.getInt(id + ".weight", 1); i++) {
                pool.add(id);
            }
        }
        String id = force != null ? force : pool.isEmpty() ? null : pool.get(rnd.nextInt(pool.size()));
        if (id == null) {
            return false;
        }
        List<Integer> d = getConfig().getIntegerList("elite.distance");
        return spawnElite(p, id, at, d.get(0), d.get(1), "&f附近出现了 ");
    }

    /** 开遗迹宝箱时冒出来的守卫：按箱子所在的地方挑一种精英，出在箱子旁边。 */
    void guard(Player p, Location chest) {
        if (!p.isOnline() || p.getWorld() != chest.getWorld()) {
            return;
        }
        ConfigurationSection mobs = section("mobs");
        String env = envOf(chest);
        List<String> pool = mobs.getKeys(false).stream().filter(m -> mobs.getStringList(m + ".env").contains(env)
                && mobs.getStringList(m + ".biomes").isEmpty()).toList();
        for (int i = 0; i < 4 && !pool.isEmpty(); i++) { // 地方太矮就换一种矮的
            if (spawnElite(p, pool.get(rnd.nextInt(pool.size())), p.getLocation(), 2, 10, "&f宝箱惊动了守卫 ")) {
                return;
            }
        }
    }

    private boolean spawnElite(Player p, String id, Location at, int min, int max, String lead) {
        ConfigurationSection mobs = section("mobs");
        List<Location> spots = SpotFinder.find(at, min, max, mobs.getInt(id + ".height", 3), mobs.getBoolean(id + ".wide"), 1, rnd);
        if (spots.isEmpty()) {
            return false;
        }
        String affix = null;
        if (rnd.nextDouble() < getConfig().getDouble("affix.chance", 0.3)) {
            List<String> ks = new ArrayList<>(section("affix.types").getKeys(false));
            affix = ks.isEmpty() ? null : ks.get(rnd.nextInt(ks.size()));
        }
        double hp = 1;
        if (aura) {
            hp += AuraHook.fightingLevel(p) * getConfig().getDouble("elite.hp-per-fighting-level", 0.01);
        }
        LivingEntity le = spawn(id, spots.get(0), affix, hp, false, p);
        if (le == null) {
            return false;
        }
        String name = mobs.getString(id + ".name", id);
        String tag = affix == null ? "" : getConfig().getString("affix.types." + affix + ".name", "") + "·";
        msg(p, lead + (tag.isEmpty() ? "&e" : tag + "&e") + name + "&f！打倒它有杀戮尖塔的战利品");
        p.playSound(p.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 0.7f, 0.9f);
        return true;
    }

    private LivingEntity spawn(String id, Location at, String affix, double hpMult, boolean isEvent, Player target) {
        ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(id, at);
        if (am == null || am.getEntity() == null || !(am.getEntity().getBukkitEntity() instanceof LivingEntity le)) {
            getLogger().warning("刷不出怪物 " + id);
            return null;
        }
        le.setPersistent(false);
        wilds.put(le.getUniqueId(), new Wild(id, affix, isEvent));
        if (affix != null) {
            ConfigurationSection a = section("affix.types." + affix);
            hpMult *= a.getDouble("hp", 1);
            scale(le, Attribute.MOVEMENT_SPEED, a.getDouble("speed", 1));
            scale(le, Attribute.ATTACK_DAMAGE, a.getDouble("damage", 1));
            Component n = le.customName();
            le.customName(c(a.getString("name", "") + "·").append(n == null ? c(id) : n));
        }
        scale(le, Attribute.MAX_HEALTH, hpMult);
        le.setHealth(maxHealth(le));
        at.getWorld().spawnParticle(Particle.LARGE_SMOKE, at.clone().add(0, 1, 0), 30, 0.5, 1, 0.5, 0.02);
        if (target != null && le instanceof Mob m && !id.equals("SG_Y_GeBuLin")) {
            m.setTarget(target);
        }
        return le;
    }

    private static void scale(LivingEntity e, Attribute a, double mult) {
        AttributeInstance i = e.getAttribute(a);
        if (i != null && mult != 1) {
            i.setBaseValue(i.getBaseValue() * mult);
        }
    }

    // ------------------------------------------------------------------ 事件

    private List<List<String>> waves(String type) {
        List<List<String>> out = new ArrayList<>();
        for (Object o : section("event.types." + type).getList("waves", List.of())) {
            if (o instanceof List<?> l) {
                out.add(l.stream().map(String::valueOf).toList());
            }
        }
        return out;
    }

    private boolean startEvent(String force, Player only) {
        if (event != null) {
            return false;
        }
        List<Player> ps = new ArrayList<>();
        for (Player p : only != null ? List.of(only) : players()) {
            Walker w = walkers.get(p.getUniqueId());
            boolean active = only != null || w != null && System.currentTimeMillis() - w.lastMove < getConfig().getLong("elite.afk-minutes", 3) * 60_000L;
            if (active && allowed(p.getWorld()) && (only != null || ready(p))) {
                ps.add(p);
            }
        }
        if (ps.isEmpty()) {
            return false;
        }
        Player p = ps.get(rnd.nextInt(ps.size()));
        String env = envOf(p.getLocation());
        ConfigurationSection types = section("event.types");
        List<String> pool = new ArrayList<>();
        for (String t : types.getKeys(false)) {
            List<String> es = types.getStringList(t + ".env");
            if (!kind(t).isEmpty()) {
                continue; // 陨石和空投另外排时间
            }
            if (es.isEmpty() || es.contains(env)) {
                for (int i = 0; i < types.getInt(t + ".weight", 1); i++) {
                    pool.add(t);
                }
            }
        }
        String key = force != null ? force : pool.isEmpty() ? null : pool.get(rnd.nextInt(pool.size()));
        if (key == null || !types.contains(key)) {
            return false;
        }
        boolean hunt = !waves(key).isEmpty();
        if (hunt) {
            List<Integer> d = getConfig().getIntegerList("event.distance");
            List<Location> s = SpotFinder.find(p.getLocation(), d.get(0), d.get(1), 3, true, 1, rnd);
            if (s.isEmpty()) {
                return false;
            }
            begin(key, s.get(0));
        } else {
            begin(key, null);
        }
        if (!hunt) { // 血月：把已经排好的精英时间提前
            players().forEach(q -> {
                Walker w = walkers.get(q.getUniqueId());
                if (w != null) {
                    scheduleElite(w);
                }
            });
        } else if (!nextWave()) {
            endEvent(null);
            return false;
        }
        return true;
    }

    /** 陨石、空投：在资源主世界某个玩家附近找一块平地落下。要异步读区块，结果晚一点才有。 */
    private void startBig(String force, Player only, CommandSender report) {
        List<Player> ps = only != null ? List.of(only) : players().stream().filter(p -> p.getWorld().getEnvironment() == World.Environment.NORMAL).toList();
        List<String> pool = new ArrayList<>();
        for (String t : section("event.types").getKeys(false)) {
            if (force != null ? t.equals(force) : !kind(t).isEmpty()) {
                for (int i = 0; i < section("event.types").getInt(t + ".weight", 1); i++) {
                    pool.add(t);
                }
            }
        }
        if (event != null || System.currentTimeMillis() < searchUntil || ps.isEmpty() || pool.isEmpty()) {
            if (report != null) {
                msg(report, "&c没开成：已有事件，或正在找落点");
            }
            return;
        }
        String key = pool.get(rnd.nextInt(pool.size()));
        List<Integer> d = getConfig().getIntegerList("event.big.distance");
        long until = System.currentTimeMillis() + 60_000L;
        searchUntil = until;
        landing.find(ps.get(rnd.nextInt(ps.size())).getLocation(), d.get(0), d.get(1), 10, at -> {
            if (searchUntil != until) {
                return; // 等太久，已经重新找过了
            }
            searchUntil = 0;
            if (!isEnabled() || at == null || event != null) {
                if (report != null) {
                    msg(report, "&c附近没有合适的平地");
                }
                return;
            }
            scheduleBig();
            begin(key, at);
            travelled.clear();
            coreHits = 0;
            coreNeed = section("event.types." + key).getInt("core-hits", 24);
            if (kind(key).equals("yunshi")) {
                landing.meteor(at);
                at.getWorld().strikeLightningEffect(at);
                at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 6f, 0.6f);
                at.getWorld().spawnParticle(Particle.EXPLOSION, at, 10, 3, 1, 3);
            } else {
                landing.crate(at);
                at.getWorld().playSound(at, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 6f, 0.8f);
            }
            for (Player q : Bukkit.getOnlinePlayers()) {
                q.sendMessage(c(getConfig().getString("prefix", "") + "&e&n点这里前往&r &7或输入 /yewai go，每次只能传一回")
                        .clickEvent(ClickEvent.runCommand("/yewai go")));
            }
        });
    }

    private void begin(String key, Location at) {
        ConfigurationSection t = section("event.types." + key);
        eventAt = at;
        event = key;
        wave = 0;
        lost.clear();
        eventDamage.clear();
        eventLonely = 0;
        eventStart = System.currentTimeMillis();
        eventEnd = eventStart + t.getLong("seconds", 300) * 1000L;
        bar = BossBar.bossBar(c(t.getString("name", key)), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        String where = eventAt == null ? "" : "&7（" + worldName(eventAt.getWorld()) + " " + eventAt.getBlockX() + ", " + eventAt.getBlockY() + ", " + eventAt.getBlockZ() + "）";
        String text = t.getString("name", key) + " &f" + t.getString("desc", "") + where;
        for (Player q : t.getBoolean("broadcast") ? new ArrayList<Player>(Bukkit.getOnlinePlayers()) : players()) {
            msg(q, text);
            if (allowed(q.getWorld())) {
                q.playSound(q.getLocation(), Sound.EVENT_RAID_HORN, 60f, 1f);
            }
        }
    }

    private String worldName(World w) {
        return switch (w.getEnvironment()) {
            case NETHER -> "资源下界";
            case THE_END -> "资源末地";
            default -> "资源世界";
        };
    }

    private boolean nextWave() {
        List<List<String>> ws = waves(event);
        if (wave >= ws.size()) {
            return false;
        }
        int made = spawnGroup(ws.get(wave));
        wave++;
        if (wave > 1) {
            for (Player p : eventAt.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(eventAt) < 64 * 64) {
                    msg(p, "&f第 &e" + wave + "/" + ws.size() + " &f波来了！");
                }
            }
        }
        return made > 0;
    }

    private int nearCount() {
        int near = 0;
        for (Player p : eventAt.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(eventAt) < 64 * 64) {
                near++;
            }
        }
        return near;
    }

    private int spawnGroup(List<String> specs) {
        int near = nearCount();
        double hp = 1 + Math.max(0, near - 1) * getConfig().getDouble("event.hp-per-extra-player", 0.5);
        Player target = nearest(eventAt, 64);
        int made = 0;
        for (String spec : specs) {
            String[] a = spec.trim().split("\\s+");
            int n = a.length > 1 ? Integer.parseInt(a[1]) : 1;
            List<Location> spots = SpotFinder.find(eventAt, 0, 6, 3, a[0].equals("SG_Y_JieLue"), n, rnd);
            for (int i = 0; i < n; i++) {
                if (spawn(a[0], i < spots.size() ? spots.get(i) : eventAt, null, hp, true, target) != null) {
                    made++;
                }
            }
        }
        return made;
    }

    private int eventAlive() {
        int n = 0;
        for (Wild w : wilds.values()) {
            if (w.event) {
                n++;
            }
        }
        return n;
    }

    private void tickEvent(long now) {
        if (event == null) {
            if (getConfig().getBoolean("event.enabled", true) && now >= nextEvent) {
                if (startEvent(null, null)) {
                    scheduleEvent();
                } else {
                    nextEvent = now + 60_000L;
                }
            }
            return;
        }
        ConfigurationSection t = section("event.types." + event);
        String name = t.getString("name", event);
        if (eventAt != null && !eventAt.isWorldLoaded()) { // 资源世界正在重置
            endEvent(null);
            return;
        }
        if (eventAt != null && eventAlive() == 0 && !lost.isEmpty() && nearest(eventAt, 48) != null) {
            List<String> back = new ArrayList<>(lost);
            lost.clear();
            if (spawnGroup(back) == 0) {
                endEvent(name + " &f散去了。");
                return;
            }
        }
        if (!kind(event).isEmpty()) {
            tickBig(now, name);
            return;
        }
        if (eventAt == null) {
            if (now >= eventEnd) {
                endEvent(name + " &f结束了。");
                return;
            }
        } else {
            int alive = eventAlive();
            if (alive == 0 && lost.isEmpty()) {
                if (wave >= waves(event).size()) {
                    reward(t, name);
                    return;
                }
                if (!nextWave()) {
                    endEvent(name + " &f散去了。");
                    return;
                }
            }
            eventLonely = nearest(eventAt, 80) != null ? 0 : eventLonely == 0 ? now : eventLonely;
            if (now >= eventEnd || eventLonely > 0 && now - eventLonely > 60_000L) {
                endEvent(name + " &f没人拦住，散去了。");
                return;
            }
        }
        updateBar(now, name);
    }

    /** 守卫都打完了没有（还没出场也算没打完）。 */
    private boolean guardsDown() {
        return wave >= waves(event).size() && eventAlive() == 0 && lost.isEmpty();
    }

    private void tickBig(long now, String name) {
        if (now >= eventEnd) {
            endEvent(name + " &f没人来拿，消失了。");
            return;
        }
        // 有人走近才出守卫，前一波打完出下一波
        if (eventAlive() == 0 && lost.isEmpty() && wave < waves(event).size() && nearest(eventAt, 32) != null) {
            if (!nextWave()) {
                endEvent(name + " &f消失了。");
                return;
            }
        }
        if (now / 1000 % 2 == 0) { // 光柱指路
            for (int y = 3; y < 40; y += 2) {
                eventAt.getWorld().spawnParticle(Particle.END_ROD, eventAt.clone().add(0, y, 0), 2, 0.1, 0.5, 0.1, 0, null, true);
            }
        }
        updateBar(now, name);
    }

    /** 陨石核心挖一下记一下，挖够了到场出过力的人各拿一份。 */
    void coreHit(Player p) {
        if (event == null || !kind(event).equals("yunshi")) {
            return;
        }
        if (!guardsDown()) {
            p.sendActionBar(c("&c先打倒守着陨石的怪"));
            return;
        }
        coreHits++;
        eventDamage.merge(p.getUniqueId(), 1.0, Double::sum);
        eventAt.getWorld().playSound(eventAt, Sound.BLOCK_ANVIL_LAND, 0.4f, 1.6f);
        eventAt.getWorld().spawnParticle(Particle.LAVA, eventAt.clone().add(0, 1.5, 0), 6, 0.6, 0.6, 0.6);
        if (coreHits >= coreNeed) {
            finishBig(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCrate(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || !landing.isCore(e.getClickedBlock())
                || event == null || !kind(event).equals("kongtou")) {
            return;
        }
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!guardsDown()) {
            e.getPlayer().sendActionBar(c("&c先打倒守着空投的怪"));
        } else {
            finishBig(e.getPlayer());
        }
    }

    /** 写了 pool 的按伤害占比分；没写的，到场（48 格内）并且出过力的人各拿一份。 */
    private void finishBig(Player opener) {
        ConfigurationSection t = section("event.types." + event);
        String name = t.getString("name", event);
        if (t.contains("pool")) {
            finishShared(t, name, opener);
            return;
        }
        Map<UUID, Double> here = new HashMap<>();
        for (UUID u : eventDamage.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.getWorld() == eventAt.getWorld() && p.getLocation().distanceSquared(eventAt) < 48 * 48) {
                here.put(u, 1.0);
            }
        }
        List<String> names = payout(here, t, 1, "&f拿下 " + name, 0, Map.of());
        endEvent(name + " &f被拿下了！到场的人：&a" + String.join("、", names));
    }

    /** loot 和 rank-exp 是每个参与者的保底，pool 和 rank-pool 按伤害占比分。中途死了、跑远了也算；下线的人那份不发，也不分给别人。 */
    private void finishShared(ConfigurationSection t, String name, Player opener) {
        double min = t.getDouble("min-damage", 10);
        Map<UUID, Double> dmg = new HashMap<>();
        eventDamage.forEach((u, d) -> {
            if (d >= min) {
                dmg.put(u, d);
            }
        });
        Map<UUID, List<ItemStack>> parts = new HashMap<>();
        if (dmg.keySet().stream().noneMatch(u -> Bukkit.getPlayer(u) != null)) { // 打守卫的人都下线了，留着等他们回来
            msg(opener, "&c打过守卫的人才能开这箱。");
            return;
        }
        double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
        split(dmg, t, parts);
        payout(dmg, t, 1, "&f拿下 " + name, 0, parts);
        String who = String.join("、", dmg.entrySet().stream().filter(en -> Bukkit.getPlayer(en.getKey()) != null).sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .map(en -> Bukkit.getPlayer(en.getKey()).getName() + " " + Math.max(1, Math.round(en.getValue() / total * 100)) + "%").toList());
        endEvent(name + " &f被拿下了！按伤害分：&a" + who);
    }

    /** 把 pool 里每样东西按占比分开：先给整数部分，剩下的零头按各人的零头大小抽签，总数不多不少。 */
    private void split(Map<UUID, Double> dmg, ConfigurationSection t, Map<UUID, List<ItemStack>> out) {
        double mult = 1 + (dmg.size() - 1) * t.getDouble("pool-per-extra-player", 0);
        for (String spec : t.getStringList("pool")) {
            ItemStack all = item(spec, mult);
            if (all == null) {
                continue;
            }
            Map<UUID, Integer> got = Shares.split(all.getAmount(), dmg, rnd);
            got.forEach((u, n) -> {
                ItemStack it = all.clone();
                it.setAmount(n);
                out.computeIfAbsent(u, k -> new ArrayList<>()).add(it);
            });
        }
    }

    private void go(Player p) {
        if (event == null || kind(event).isEmpty()) {
            msg(p, "&7现在没有陨石或空投。");
            return;
        }
        if (travelled.contains(p.getUniqueId())) {
            msg(p, "&c这次已经传过一回了，坐标 &f" + eventAt.getBlockX() + ", " + eventAt.getBlockY() + ", " + eventAt.getBlockZ());
            return;
        }
        if (p.isDead() || System.currentTimeMillis() - lastHurt.getOrDefault(p.getUniqueId(), 0L) < 10_000L) {
            msg(p, "&c刚受过伤，等 10 秒再传。");
            return;
        }
        Location to = eventAt.clone();
        travelled.add(p.getUniqueId()); // 先占名额，连点不会重复找落点
        landing.find(to, 18, 36, 12, at -> {
            if (at == null || event == null || eventAt == null || !to.equals(eventAt) || !p.isOnline() || p.isDead()) {
                travelled.remove(p.getUniqueId());
                msg(p, "&c没找到安全的落脚点，再试一次。");
                return;
            }
            p.teleportAsync(at.setDirection(to.toVector().subtract(at.toVector()))).thenAccept(ok -> {
                if (ok) {
                    msg(p, "&a已到附近，顺着光柱走。");
                } else {
                    travelled.remove(p.getUniqueId());
                }
            });
        });
    }

    /** 资源世界重置前先收场，趁世界还在把摆的方块收掉。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUnload(WorldUnloadEvent e) {
        if (eventAt != null && eventAt.isWorldLoaded() && eventAt.getWorld().equals(e.getWorld())) {
            endEvent(null);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            lastHurt.put(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    private void updateBar(long now, String name) {
        bar.progress((float) Math.max(0, Math.min(1, (eventEnd - now) / (double) (eventEnd - eventStart))));
        long left = Math.max(0, (eventEnd - now) / 1000);
        String doing = " &f第 " + wave + "/" + waves(event).size() + " 波  剩 " + eventAlive() + " 只";
        if (!kind(event).isEmpty() && (wave == 0 || guardsDown())) {
            doing = wave == 0 ? " &f等人来拿" : kind(event).equals("yunshi") ? " &f挖核心 " + coreHits + "/" + coreNeed : " &a守卫已清，快开箱";
        }
        bar.name(c(name + (eventAt == null ? "" : doing + "  &7" + eventAt.getBlockX() + ", " + eventAt.getBlockZ())
                + "  &f" + left / 60 + ":" + String.format("%02d", left % 60)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean see = allowed(p.getWorld()) && (eventAt == null || p.getWorld() == eventAt.getWorld() && p.getLocation().distanceSquared(eventAt) < 160 * 160);
            if (see && viewers.add(p.getUniqueId())) {
                p.showBossBar(bar);
            } else if (!see && viewers.remove(p.getUniqueId())) {
                p.hideBossBar(bar);
            }
        }
    }

    private void reward(ConfigurationSection t, String name) {
        List<String> names = payout(eventDamage, t, 1, "&f完成 " + name, getConfig().getDouble("share-threshold", 0.1), Map.of());
        endEvent(names.isEmpty() ? name + " &f结束了。" : name + " &f被打退了！参与者：&a" + String.join("、", names));
    }

    private void endEvent(String text) {
        if (event == null) {
            return;
        }
        for (var en : new ArrayList<>(wilds.entrySet())) {
            if (en.getValue().event) {
                remove(en.getKey());
            }
        }
        for (UUID u : viewers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                p.hideBossBar(bar);
            }
        }
        viewers.clear();
        if (text != null) {
            boolean all = section("event.types." + event).getBoolean("broadcast");
            for (Player p : all ? new ArrayList<Player>(Bukkit.getOnlinePlayers()) : players()) {
                msg(p, text);
            }
        }
        landing.clear();
        lost.clear();
        event = null;
        eventAt = null;
        bar = null;
    }

    // ------------------------------------------------------------------ 伤害与奖励

    private static Player attacker(Entity d) {
        if (d instanceof Player p) {
            return p;
        }
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        if (d instanceof Tameable t && t.getOwner() instanceof Player p) {
            return p;
        }
        return null;
    }

    private static Entity source(Entity d) {
        return d instanceof Projectile pr && pr.getShooter() instanceof Entity s ? s : d;
    }

    /** 自己人不打自己人。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFriendly(EntityDamageByEntityEvent e) {
        if (wilds.containsKey(e.getEntity().getUniqueId()) && wilds.containsKey(source(e.getDamager()).getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Wild hurt = wilds.get(e.getEntity().getUniqueId());
        if (hurt != null && e.getEntity() instanceof LivingEntity le) {
            Player p = attacker(e.getDamager());
            double dealt = Math.min(e.getFinalDamage(), Math.max(0, le.getHealth()));
            if (p == null || dealt <= 0) {
                return;
            }
            (hurt.event ? eventDamage : hurt.damage).merge(p.getUniqueId(), dealt, Double::sum);
            if (hurt.event && event != null) {
                List<String> drip = section("event.types." + event).getStringList("drip");
                if (!drip.isEmpty() && dealt >= 1) {
                    ItemStack it = item(drip.get(rnd.nextInt(drip.size())), 1);
                    if (it != null && rnd.nextDouble() < 0.5) {
                        le.getWorld().dropItemNaturally(le.getLocation(), it);
                    }
                }
            }
            return;
        }
        Wild w = wilds.get(source(e.getDamager()).getUniqueId());
        if (w != null && w.affix != null && source(e.getDamager()) instanceof LivingEntity le) {
            double ls = getConfig().getDouble("affix.types." + w.affix + ".lifesteal", 0);
            if (ls > 0 && !le.isDead()) {
                le.setHealth(Math.min(maxHealth(le), le.getHealth() + e.getFinalDamage() * ls));
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onGrief(EntityChangeBlockEvent e) {
        if (wilds.containsKey(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(EntityDeathEvent e) {
        Wild w = wilds.remove(e.getEntity().getUniqueId());
        if (w == null) {
            return;
        }
        e.getDrops().clear();
        ConfigurationSection m = section("mobs." + w.id);
        e.setDroppedExp(w.event ? 5 : m.getInt("exp", 20));
        Location at = e.getEntity().getLocation();
        if (w.affix != null) {
            double boom = getConfig().getDouble("affix.types." + w.affix + ".explode", 0);
            if (boom > 0) {
                at.getWorld().spawnParticle(Particle.EXPLOSION, at.clone().add(0, 1, 0), 6, 1.5, 0.5, 1.5);
                at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1f);
                for (Player p : at.getWorld().getPlayers()) {
                    if (p.getLocation().distanceSquared(at) < 16) {
                        p.damage(boom);
                    }
                }
            }
        }
        if (w.event) {
            return; // 事件怪不单独给，打完一起发
        }
        double mult = w.affix == null ? 1 : getConfig().getDouble("affix.loot-mult", 1.5);
        if (event != null) {
            mult *= section("event.types." + event).getDouble("loot-mult", 1);
        }
        for (String n : payout(w.damage, m, mult, "&f打倒 &e" + m.getString("name", w.id), getConfig().getDouble("share-threshold", 0.1), Map.of())) {
            guildActivity(n);
            codex.light(Bukkit.getPlayerExact(n), w.id);
        }
    }

    /** 给 SG-Guild 的公会周目标报一只精英；没装或版本低于 1.2（不认识这个指令）就跳过。 */
    private static void guildActivity(String player) {
        if (Bukkit.getPluginManager().isPluginEnabled("SG-Guild") && Bukkit.getCommandMap().getCommand("sgguild") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgguild activity " + player + " jingying 1");
        }
    }

    /** 按伤害占比给参与者各发一份，返回名单。 */
    private List<String> payout(Map<UUID, Double> dmg, ConfigurationSection r, double mult, String name, double share, Map<UUID, List<ItemStack>> extra) {
        double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
        List<String> names = new ArrayList<>();
        for (var en : dmg.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || total <= 0 || en.getValue() / total < share) {
                continue;
            }
            names.add(p.getName());
            Component got = c(getConfig().getString("prefix", "") + name + "&f，获得：");
            boolean first = true;
            List<ItemStack> items = new ArrayList<>();
            for (String spec : r.getStringList("loot")) {
                ItemStack it = item(spec, mult);
                if (it != null) {
                    items.add(it);
                }
            }
            for (ItemStack it : extra.getOrDefault(en.getKey(), List.of())) { // 同样的东西并成一摞，消息里不重复
                ItemStack same = items.stream().filter(x -> x.isSimilar(it)).findFirst().orElse(null);
                if (same == null) {
                    items.add(it);
                } else {
                    same.setAmount(same.getAmount() + it.getAmount());
                }
            }
            for (ItemStack it : items) {
                Component label = it.getItemMeta() != null && it.getItemMeta().hasDisplayName() ? it.getItemMeta().displayName() : Component.translatable(it);
                got = got.append(c(first ? "" : "&7、")).append(label).append(c(" &f×" + it.getAmount()));
                first = false;
                for (ItemStack left : p.getInventory().addItem(it).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            }
            int rank = r.getInt("rank-exp") + (int) Math.round(r.getInt("rank-pool") * en.getValue() / total);
            double xp = r.getDouble("fighting-xp");
            if (rank > 0 && Bukkit.getPluginManager().isPluginEnabled("SG-Rank")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), getConfig().getString("rank-command", "")
                        .replace("{player}", p.getName()).replace("{exp}", String.valueOf(rank)));
                got = got.append(c("&7、&a军衔经验 +" + rank));
            }
            if (xp > 0 && aura) {
                AuraHook.addFighting(p, xp);
            }
            p.sendMessage(got);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        }
        return names;
    }

    /** 「物品 数量或最少-最多 概率」，没掉返回 null。 */
    ItemStack item(String spec, double mult) {
        String[] a = spec.trim().split("\\s+");
        if (a.length > 2 && rnd.nextDouble() >= Double.parseDouble(a[2])) {
            return null;
        }
        int n = a.length > 1 ? amount(a[1], rnd) : 1;
        return MythicBukkit.inst().getItemManager().getItemStack(a[0], Math.max(1, (int) Math.round(n * mult)));
    }

    /** 「3」或「3-5」。 */
    static int amount(String s, Random rnd) {
        String[] r = s.split("-");
        int lo = Integer.parseInt(r[0]);
        return r.length > 1 ? lo + rnd.nextInt(Integer.parseInt(r[1]) - lo + 1) : lo;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        viewers.remove(e.getPlayer().getUniqueId());
        lastHurt.remove(e.getPlayer().getUniqueId());
        ruins.forget(e.getPlayer().getUniqueId());
        Walker w = walkers.get(e.getPlayer().getUniqueId());
        if (w != null) { // 留着计时，重进不会重新抽
            w.lastPos = null;
        }
    }

    // ------------------------------------------------------------------ 指令

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        if (command.getName().equals("yewai")) {
            if (args.length > 0 && s instanceof Player p) {
                if (args[0].equalsIgnoreCase("tujian")) {
                    codex.open(p);
                    return true;
                }
                if (args[0].equalsIgnoreCase("go")) {
                    go(p);
                    return true;
                }
            }
            msg(s, "&f在资源世界走动、挖矿时，每隔几分钟会遇到一只野外精英；还会不时发生随机事件。掉的是杀戮尖塔的战利品，&e/dh &f能换装备。");
            msg(s, "&f野外的遗迹宝箱、陨石和空投也出这些。&e/yewai tujian &f看探索图鉴，&e/yewai go &f去陨石或空投那里。");
            if (event == null) {
                msg(s, "&7现在没有随机事件。");
            } else {
                String at = eventAt == null ? "" : " &7" + worldName(eventAt.getWorld()) + " " + eventAt.getBlockX() + ", " + eventAt.getBlockY() + ", " + eventAt.getBlockZ();
                msg(s, "&f正在发生：" + section("event.types." + event).getString("name", event) + at);
            }
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        Player to = args.length > 2 ? Bukkit.getPlayerExact(args[2]) : s instanceof Player p ? p : null;
        switch (sub) {
            case "reload" -> {
                endEvent(null);
                reloadConfig();
                int bad = check();
                msg(s, bad == 0 ? "&a已重载" : "&c已重载，但缺 " + bad + " 个怪物或物品，看后台日志");
            }
            case "event" -> {
                if (args.length < 2 || to == null || !allowed(to.getWorld())) {
                    msg(s, "&e/sgyewai event <" + String.join("|", section("event.types").getKeys(false)) + "> [玩家]（人要在资源世界）");
                } else if (!kind(args[1]).isEmpty()) {
                    startBig(args[1], to, s);
                } else {
                    msg(s, startEvent(args[1], to) ? "&a已开始" : "&c没开成：可能已有事件、名字不对，或附近没有合适的空地");
                }
            }
            case "elite" -> {
                if (args.length < 2 || to == null || !allowed(to.getWorld()) || !section("mobs").contains(args[1])) {
                    msg(s, "&e/sgyewai elite <" + String.join("|", section("mobs").getKeys(false)) + "> [玩家]（人要在资源世界）");
                } else {
                    msg(s, trySpawnElite(to, args[1]) ? "&a已刷出" : "&c附近没有合适的位置");
                }
            }
            case "stop" -> {
                endEvent(null);
                msg(s, "&a已结束当前事件");
            }
            case "status" -> {
                msg(s, "&f本插件的怪 " + wilds.size() + " 只，事件 " + (event == null ? "无" : event) + "，下次事件约 "
                        + Math.max(0, (nextEvent - System.currentTimeMillis()) / 60_000L) + " 分钟后，下次陨石或空投约 " + Math.max(0, (nextBig - System.currentTimeMillis()) / 60_000L) + " 分钟后");
                msg(s, ruins.status());
                for (var en : wilds.entrySet()) {
                    Entity e = Bukkit.getEntity(en.getKey());
                    if (e != null) {
                        msg(s, "&7- " + en.getValue().id + " " + e.getWorld().getName() + " " + e.getLocation().getBlockX() + "," + e.getLocation().getBlockY() + "," + e.getLocation().getBlockZ());
                    }
                }
            }
            default -> msg(s, "&e/sgyewai reload | status | event <事件> [玩家] | elite <怪> [玩家] | stop");
        }
        return true;
    }
}
