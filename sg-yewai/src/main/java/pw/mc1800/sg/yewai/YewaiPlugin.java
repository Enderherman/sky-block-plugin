package pw.mc1800.sg.yewai;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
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
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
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
    private final Set<UUID> viewers = new HashSet<>();
    private boolean aura;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        aura = Bukkit.getPluginManager().getPlugin("AuraSkills") != null;
        Bukkit.getPluginManager().registerEvents(this, this);
        scheduleEvent();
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
            for (List<String> w : waves(t)) {
                w.forEach(s -> mobs.add(s.split("\\s+")[0]));
            }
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

    private static Component c(String s) {
        return LEGACY.deserialize(s);
    }

    private void msg(CommandSender s, String text) {
        s.sendMessage(c(getConfig().getString("prefix", "") + text));
    }

    private ConfigurationSection section(String path) {
        ConfigurationSection s = getConfig().getConfigurationSection(path);
        return s != null ? s : getConfig().createSection(path);
    }

    private long between(List<Integer> range, long def) {
        if (range.size() < 2) {
            return def;
        }
        return range.get(0) + rnd.nextInt(Math.max(1, range.get(1) - range.get(0) + 1));
    }

    private boolean allowed(World w) {
        return w != null && getConfig().getStringList("worlds").contains(w.getName());
    }

    private List<Player> players() {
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
        List<Location> spots = SpotFinder.find(at, d.get(0), d.get(1), mobs.getInt(id + ".height", 3), mobs.getBoolean(id + ".wide"), 1, rnd);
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
        msg(p, "&f附近出现了 " + (tag.isEmpty() ? "&e" : tag + "&e") + name + "&f！打倒它有杀戮尖塔的战利品");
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
        ConfigurationSection t = types.getConfigurationSection(key);
        boolean hunt = !waves(key).isEmpty();
        if (hunt) {
            List<Integer> d = getConfig().getIntegerList("event.distance");
            List<Location> s = SpotFinder.find(p.getLocation(), d.get(0), d.get(1), 3, true, 1, rnd);
            if (s.isEmpty()) {
                return false;
            }
            eventAt = s.get(0);
        } else {
            eventAt = null;
        }
        event = key;
        wave = 0;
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
        int near = 0;
        for (Player p : eventAt.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(eventAt) < 64 * 64) {
                near++;
            }
        }
        double hp = 1 + Math.max(0, near - 1) * getConfig().getDouble("event.hp-per-extra-player", 0.5);
        Player target = nearest(eventAt, 64);
        int made = 0;
        for (String spec : ws.get(wave)) {
            String[] a = spec.trim().split("\\s+");
            int n = a.length > 1 ? Integer.parseInt(a[1]) : 1;
            List<Location> spots = SpotFinder.find(eventAt, 0, 6, 3, a[0].equals("SG_Y_JieLue"), n, rnd);
            for (int i = 0; i < n; i++) {
                if (spawn(a[0], i < spots.size() ? spots.get(i) : eventAt, null, hp, true, target) != null) {
                    made++;
                }
            }
        }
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
        if (eventAt == null) {
            if (now >= eventEnd) {
                endEvent(name + " &f结束了。");
                return;
            }
        } else {
            int alive = eventAlive();
            if (alive == 0) {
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

    private void updateBar(long now, String name) {
        bar.progress((float) Math.max(0, Math.min(1, (eventEnd - now) / (double) (eventEnd - eventStart))));
        long left = Math.max(0, (eventEnd - now) / 1000);
        bar.name(c(name + (eventAt == null ? "" : " &f第 " + wave + "/" + waves(event).size() + " 波  剩 " + eventAlive() + " 只  &7" + eventAt.getBlockX() + ", " + eventAt.getBlockZ())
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
        List<String> names = payout(eventDamage, t, 1, "&f完成 " + name);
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
        payout(w.damage, m, mult, "&f打倒 &e" + m.getString("name", w.id)).forEach(YewaiPlugin::guildActivity);
    }

    /** 给 SG-Guild 的公会周目标报一只精英；没装或版本低于 1.2（不认识这个指令）就跳过。 */
    private static void guildActivity(String player) {
        if (Bukkit.getPluginManager().isPluginEnabled("SG-Guild") && Bukkit.getCommandMap().getCommand("sgguild") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgguild activity " + player + " jingying 1");
        }
    }

    /** 按伤害占比给参与者各发一份，返回名单。 */
    private List<String> payout(Map<UUID, Double> dmg, ConfigurationSection r, double mult, String name) {
        double total = dmg.values().stream().mapToDouble(Double::doubleValue).sum();
        List<String> names = new ArrayList<>();
        for (var en : dmg.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || total <= 0 || en.getValue() / total < getConfig().getDouble("share-threshold", 0.1)) {
                continue;
            }
            names.add(p.getName());
            Component got = c(getConfig().getString("prefix", "") + name + "&f，获得：");
            boolean first = true;
            for (String spec : r.getStringList("loot")) {
                ItemStack it = item(spec, mult);
                if (it == null) {
                    continue;
                }
                Component label = it.getItemMeta() != null && it.getItemMeta().hasDisplayName() ? it.getItemMeta().displayName() : Component.translatable(it);
                got = got.append(c(first ? "" : "&7、")).append(label).append(c(" &f×" + it.getAmount()));
                first = false;
                for (ItemStack left : p.getInventory().addItem(it).values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), left);
                }
            }
            int rank = r.getInt("rank-exp");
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
    private ItemStack item(String spec, double mult) {
        String[] a = spec.trim().split("\\s+");
        if (a.length > 2 && rnd.nextDouble() >= Double.parseDouble(a[2])) {
            return null;
        }
        int n = 1;
        if (a.length > 1) {
            String[] r = a[1].split("-");
            int lo = Integer.parseInt(r[0]);
            n = r.length > 1 ? lo + rnd.nextInt(Integer.parseInt(r[1]) - lo + 1) : lo;
        }
        return MythicBukkit.inst().getItemManager().getItemStack(a[0], Math.max(1, (int) Math.round(n * mult)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        viewers.remove(e.getPlayer().getUniqueId());
        Walker w = walkers.get(e.getPlayer().getUniqueId());
        if (w != null) { // 留着计时，重进不会重新抽
            w.lastPos = null;
        }
    }

    // ------------------------------------------------------------------ 指令

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        if (command.getName().equals("yewai")) {
            msg(s, "&f在资源世界走动、挖矿时，每隔几分钟会遇到一只野外精英；还会不时发生随机事件。掉的是杀戮尖塔的战利品，&e/dh &f能换装备。");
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
                        + Math.max(0, (nextEvent - System.currentTimeMillis()) / 60_000L) + " 分钟后");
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
