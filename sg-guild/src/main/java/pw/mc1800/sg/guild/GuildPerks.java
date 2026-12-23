package pw.mc1800.sg.guild;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 公会等级增益（1.2.0）：属性加成、公会地里的飞行/不饿/回血/作物加速、公会宴的急迫。
 * 技能经验在 {@link AuraXpListener}；远程手续费写进玩家元数据 {@link #FEE_KEY}，由 SG-Shop 读取。
 */
final class GuildPerks implements Listener {

    /** SG-Shop 读这个元数据：远程手续费要乘的倍数（0 = 免）。 */
    static final String FEE_KEY = "sgguild_fee";

    private static final int HASTE_TICKS = 15 * 20;
    private static final int SLOW_FALL_TICKS = 10 * 20;

    /** 某一级的增益，写的是总数，不和低等级相加。 */
    record Level(int level, double xp, double dig, double speed, double health, double fee) {
        static final Level NONE = new Level(0, 0, 0, 0, 0, 1);
    }

    /** config.yml 的 perks 段。 */
    record Config(boolean enabled, long joinHours, Set<String> disabledWorlds, List<String> disabledRegions,
                  List<Level> levels, int flyLevel, int noHungerLevel, int cropLevel, double cropBonus,
                  Set<Material> crops, int regenLevel, int islandNoHungerLevel, int islandCropLevel, double islandCropBonus,
                  String offText, double buddyXp, double buddyRadius,
                  double banquetCost, long banquetMillis) {

        static Config load(FileConfiguration c) {
            List<Level> levels = new ArrayList<>();
            for (Map<?, ?> m : c.getMapList("perks.levels")) {
                levels.add(new Level((int) num(m, "level", 0), num(m, "xp", 0), num(m, "dig", 0), num(m, "speed", 0),
                        num(m, "health", 0), num(m, "fee", 1)));
            }
            levels.sort(Comparator.comparingInt(Level::level));
            Set<Material> crops = EnumSet.noneOf(Material.class);
            for (String s : c.getStringList("perks.land.crops")) {
                Material mat = Material.matchMaterial(s);
                if (mat != null) {
                    crops.add(mat);
                }
            }
            return new Config(c.getBoolean("perks.enabled", false), c.getLong("perks.join-hours", 24),
                    Set.copyOf(c.getStringList("perks.disabled-worlds")), List.copyOf(c.getStringList("perks.disabled-regions")),
                    List.copyOf(levels),
                    c.getInt("perks.land.fly-level", 1), c.getInt("perks.land.no-hunger-level", 1),
                    c.getInt("perks.land.crop-level", 3), c.getDouble("perks.land.crop-bonus", 0.25), crops,
                    c.getInt("perks.land.regen-level", 5),
                    c.getInt("perks.island.no-hunger-level", 0), c.getInt("perks.island.crop-level", 0),
                    c.getDouble("perks.island.crop-bonus", 0.15),
                    c.getString("perks.disabled-text", "演武场和深渊之塔里不生效"),
                    c.getDouble("perks.buddy.xp", 0.05), c.getDouble("perks.buddy.radius", 32),
                    c.getDouble("perks.banquet.cost", 3000), c.getLong("perks.banquet.minutes", 30) * 60_000L);
        }

        private static double num(Map<?, ?> m, String key, double def) {
            return m.get(key) instanceof Number n ? n.doubleValue() : def;
        }

        Level level(int guildLevel) {
            Level r = Level.NONE;
            for (Level l : levels) {
                if (l.level() <= guildLevel) {
                    r = l;
                }
            }
            return r;
        }
    }

    private final GuildPlugin plugin;
    private final NamespacedKey key;
    /** 飞行是本插件给的玩家（别处给的飞行不碰）。 */
    private final Set<UUID> flying = new HashSet<>();
    private final Attribute dig = attribute("block_break_speed");
    private final Attribute speed = attribute("movement_speed");
    private final Attribute health = attribute("max_health");
    private int tick;

    GuildPerks(GuildPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "perk");
    }

    private static Attribute attribute(String name) {
        return Registry.ATTRIBUTE.get(NamespacedKey.minecraft(name));
    }

    private Config cfg() {
        return plugin.perkConfig();
    }

    /** 加入满 join-hours 才算数。 */
    boolean settled(Member m) {
        return Duration.between(m.joinedAt(), LocalDateTime.now()).toHours() >= cfg().joinHours();
    }

    /** 还要多少小时才有增益；已经有了返回 0。 */
    long hoursLeft(Member m) {
        long min = cfg().joinHours() * 60 - Duration.between(m.joinedAt(), LocalDateTime.now()).toMinutes();
        return min <= 0 ? 0 : (min + 59) / 60;
    }

    /** 玩家现在享受的公会；没公会、没开、加入不够久都返回 null。 */
    Guild activeGuild(UUID uuid) {
        if (!cfg().enabled()) {
            return null;
        }
        Member m = plugin.manager().member(uuid);
        return m == null || !settled(m) ? null : plugin.manager().guild(m.guildId());
    }

    /** 站在自己公会的地里时返回公会，否则 null。 */
    private Guild inOwnLand(Player p) {
        Guild g = activeGuild(p.getUniqueId());
        if (g == null) {
            return null;
        }
        Land land = plugin.manager().landAt(p.getLocation());
        return land != null && !land.frozen() && land.guildId() == g.id() ? g : null;
    }

    /** 演武场、深渊之塔等不生效的地方。 */
    boolean off(Player p) {
        Location l = p.getLocation();
        String w = l.getWorld().getName();
        if (cfg().disabledWorlds().contains(w)) {
            return true;
        }
        for (String s : cfg().disabledRegions()) { // 世界 x1 z1 x2 z2
            String[] a = s.trim().split("\\s+");
            if (a.length == 5 && a[0].equals(w) && l.getX() >= Double.parseDouble(a[1]) && l.getZ() >= Double.parseDouble(a[2])
                    && l.getX() < Double.parseDouble(a[3]) + 1 && l.getZ() < Double.parseDouble(a[4]) + 1) {
                return true;
            }
        }
        return false;
    }

    /** 技能经验要乘的倍数。combat = 打怪类技能，附近有同公会的人再加一点。 */
    double xpMultiplier(Player p, boolean combat) {
        Guild g = activeGuild(p.getUniqueId());
        if (g == null || off(p)) {
            return 1;
        }
        double bonus = cfg().level(g.level()).xp();
        if (combat && cfg().buddyXp() > 0 && buddyNear(p, g)) {
            bonus += cfg().buddyXp();
        }
        return 1 + bonus;
    }

    private boolean buddyNear(Player p, Guild g) {
        double r = cfg().buddyRadius();
        for (Player o : p.getWorld().getPlayers()) {
            if (o != p && !o.isDead() && g.members().containsKey(o.getUniqueId())
                    && o.getLocation().distanceSquared(p.getLocation()) <= r * r) {
                return true;
            }
        }
        return false;
    }

    // ---------- 每秒刷新 ----------

    void tick() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            refresh(p);
        }
    }

    /** 把加成对上现在的公会、等级和位置。 */
    void refresh(Player p) {
        Guild g = activeGuild(p.getUniqueId());
        Level lv = g == null ? Level.NONE : cfg().level(g.level());
        Level here = g == null || off(p) ? Level.NONE : lv;
        apply(p, dig, here.dig(), AttributeModifier.Operation.ADD_SCALAR);
        apply(p, speed, here.speed(), AttributeModifier.Operation.ADD_SCALAR);
        apply(p, health, here.health(), AttributeModifier.Operation.ADD_NUMBER);
        fee(p, lv.fee());
        Guild own = inOwnLand(p);
        fly(p, own != null && own.level() >= cfg().flyLevel());
        if (p.isDead()) {
            return;
        }
        if (own != null && own.level() >= cfg().regenLevel() && tick % 3 == 0) {
            double max = p.getAttribute(health).getValue();
            if (p.getHealth() < max) {
                p.setHealth(Math.min(max, p.getHealth() + 1));
            }
        }
        if (g != null && !off(p) && plugin.weekly().banquetUntil(g.id()) > System.currentTimeMillis()) {
            banquetHaste(p, plugin.weekly().banquetUntil(g.id()));
        }
    }

    private void apply(Player p, Attribute type, double amount, AttributeModifier.Operation op) {
        AttributeInstance in = p.getAttribute(type);
        if (in == null) {
            return;
        }
        AttributeModifier now = in.getModifier(key);
        if (now == null ? amount == 0 : now.getAmount() == amount) {
            return;
        }
        if (now != null) {
            in.removeModifier(key);
        }
        if (amount != 0) {
            in.addTransientModifier(new AttributeModifier(key, amount, op)); // 不存盘，下线就没了
        }
        if (type == health && !p.isDead() && p.getHealth() > in.getValue()) {
            p.setHealth(in.getValue());
        }
    }

    private void fee(Player p, double mult) {
        boolean has = p.hasMetadata(FEE_KEY);
        if (mult >= 1) {
            if (has) {
                p.removeMetadata(FEE_KEY, plugin);
            }
        } else if (!has || p.getMetadata(FEE_KEY).getFirst().asDouble() != mult) {
            p.setMetadata(FEE_KEY, new FixedMetadataValue(plugin, mult));
        }
    }

    private void fly(Player p, boolean want) {
        boolean normal = p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
        if (want) {
            if (normal && !p.getAllowFlight()) {
                p.setAllowFlight(true);
                if (flying.add(p.getUniqueId())) {
                    plugin.messages().actionBar(p, "perks.fly-on");
                }
            }
            return;
        }
        if (!flying.remove(p.getUniqueId()) || !normal) {
            return;
        }
        boolean air = p.isFlying();
        p.setFlying(false);
        p.setAllowFlight(false);
        if (air) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, SLOW_FALL_TICKS, 0, true, false, true));
            plugin.messages().actionBar(p, "perks.fly-off");
        }
    }

    private static void banquetHaste(Player p, long until) {
        PotionEffect now = p.getPotionEffect(PotionEffectType.HASTE);
        if (now != null && (now.getAmplifier() > 0 || now.isInfinite() || now.getDuration() > HASTE_TICKS / 3)) {
            return; // 自己买的、王者之镐给的更好
        }
        int ticks = (int) Math.min(HASTE_TICKS, (until - System.currentTimeMillis()) / 50);
        if (ticks > 0) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, ticks, 0, true, false, true));
        }
    }

    void clearAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            leave(p);
        }
    }

    private void leave(Player p) {
        fly(p, false);
        fee(p, 1);
        for (Attribute a : List.of(dig, speed, health)) {
            apply(p, a, 0, AttributeModifier.Operation.ADD_NUMBER);
        }
    }

    private double cropBonus(Config c, Location l) {
        Land land = plugin.manager().landAt(l);
        if (land != null) {
            Guild g = land.frozen() ? null : plugin.manager().guild(land.guildId());
            return g != null && g.level() >= c.cropLevel() ? c.cropBonus() : 0;
        }
        if (c.islandCropLevel() <= 0 || !Bukkit.getPluginManager().isPluginEnabled("BentoBox")) {
            return 0;
        }
        UUID owner = IslandHook.owner(l);
        return owner != null && has(c.islandCropLevel(), activeGuild(owner)) != null ? c.islandCropBonus() : 0;
    }

    // ---------- 事件 ----------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        refresh(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        refresh(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) {
                refresh(p);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        leave(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getFoodLevel() >= p.getFoodLevel()) {
            return;
        }
        Guild g = inOwnLand(p);
        if (g != null && g.level() >= cfg().noHungerLevel()) {
            e.setCancelled(true);
            return;
        }
        g = has(cfg().islandNoHungerLevel(), activeGuild(p.getUniqueId()));
        if (g != null && IslandHook.onOwn(p.getLocation(), p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    /** 公会够不够级享受岛上的增益；level 写 0 = 不开，没装 BentoBox 也不开。不够返回 null。 */
    private static Guild has(int level, Guild g) {
        return level > 0 && g != null && g.level() >= level && Bukkit.getPluginManager().isPluginEnabled("BentoBox") ? g : null;
    }

    /** 作物自然长一格时，有几率多长一格。看地属于哪个公会、岛主在哪个公会，不看谁站在旁边。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        Config c = cfg();
        if (!c.enabled() || !c.crops().contains(e.getNewState().getType())
                || !(e.getNewState().getBlockData() instanceof Ageable a) || a.getAge() >= a.getMaximumAge()) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() < cropBonus(c, e.getBlock().getLocation())) {
            a.setAge(a.getAge() + 1);
            e.getNewState().setBlockData(a);
        }
    }
}
