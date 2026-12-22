package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import io.lumine.mythic.core.mobs.ActiveMob;
import io.lumine.mythic.core.spawning.spawners.MythicSpawner;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** C 随机事件：每 40~60 分钟一次，持续 5 分钟，Boss 条倒计时。 */
final class EventManager implements Listener {

    static final String GOBLIN = "SG_T_GeBuLin";

    private final PvePlugin plugin;
    private final Random rnd = new Random();
    private boolean enabled;
    private int minInterval, maxInterval, durationMin, minOnline;
    private long nextAt;
    private String current;
    private long startAt, endAt;
    private String currentTitle = "";
    private BossBar bar;
    private final Set<UUID> viewers = new HashSet<>();
    // 哥布林
    private UUID goblin;
    private Location goblinHome;
    private long goblinDeadline;
    private int goblinFloor;
    // 狂潮
    private final Map<String, Integer> savedCooldown = new HashMap<>();

    EventManager(PvePlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        var c = plugin.getConfig();
        enabled = c.getBoolean("events.enabled", true);
        minInterval = c.getInt("events.interval-min", 40);
        maxInterval = Math.max(minInterval, c.getInt("events.interval-max", 60));
        durationMin = c.getInt("events.duration-minutes", 5);
        minOnline = c.getInt("events.min-online", 1);
        if (nextAt == 0) {
            scheduleNext();
        }
    }

    private void scheduleNext() {
        nextAt = System.currentTimeMillis() + (minInterval + rnd.nextInt(maxInterval - minInterval + 1)) * 60_000L;
    }

    private ConfigurationSection type(String key) {
        return plugin.getConfig().getConfigurationSection("events.types." + key);
    }

    String currentName() {
        return current == null ? "无" : currentTitle;
    }

    int lootMult() {
        if ("xueyue".equals(current)) {
            return type("xueyue").getInt("loot-mult", 2);
        }
        return 1;
    }

    double expBonus() {
        if ("jingyan".equals(current)) {
            return type("jingyan").getDouble("exp-bonus", 1.0);
        }
        return 0;
    }

    void tick() {
        long now = System.currentTimeMillis();
        if (current != null) {
            if (now >= endAt) {
                stopCurrent();
                return;
            }
            updateBar(now);
            tickGoblin(now);
            return;
        }
        if (enabled && now >= nextAt) {
            scheduleNext();
            if (Bukkit.getOnlinePlayers().size() >= minOnline) {
                start(pickType());
            }
        }
    }

    private String pickType() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("events.types");
        if (s == null) {
            return null;
        }
        List<String> keys = new ArrayList<>(s.getKeys(false));
        int total = 0;
        for (String k : keys) {
            total += s.getInt(k + ".weight", 1);
        }
        int r = rnd.nextInt(Math.max(1, total));
        for (String k : keys) {
            r -= s.getInt(k + ".weight", 1);
            if (r < 0) {
                return k;
            }
        }
        return keys.isEmpty() ? null : keys.get(0);
    }

    /** 挑一个有人的层（没人就挑 1~4 层）和随机房间。 */
    private int pickFloor() {
        List<Integer> fl = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            int f = plugin.tower.floorOf(p.getLocation());
            if (f > 0) {
                fl.add(f);
            }
        }
        return fl.isEmpty() ? 1 + rnd.nextInt(4) : fl.get(rnd.nextInt(fl.size()));
    }

    boolean start(String key) {
        if (key == null || current != null || type(key) == null) {
            return false;
        }
        ConfigurationSection t = type(key);
        World w = Bukkit.getWorld(plugin.tower.world);
        if (w == null) {
            return false;
        }
        String desc = t.getString("desc", "");
        long dur = durationMin * 60_000L;
        switch (key) {
            case "gebulin" -> {
                int f = pickFloor();
                String room = randomRoom();
                Location l = roomLoc(w, f, room);
                ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(GOBLIN, l);
                if (am == null || !(am.getEntity().getBukkitEntity() instanceof LivingEntity le)) {
                    plugin.getLogger().warning("宝藏哥布林刷不出来：MythicMobs 里有没有 " + GOBLIN + "？");
                    return false;
                }
                double hp = t.contains("health") ? t.getDouble("health") : t.getDouble("health-base", 0) + t.getDouble("health-per-floor", 40) * f;
                AttributeInstance mh = le.getAttribute(Attribute.MAX_HEALTH);
                if (mh != null) {
                    mh.setBaseValue(hp);
                    le.setHealth(hp);
                }
                goblin = le.getUniqueId();
                goblinHome = l;
                goblinFloor = f;
                long secs = t.getLong("seconds", 30);
                goblinDeadline = System.currentTimeMillis() + secs * 1000L;
                dur = secs * 1000L;
                desc = desc.replace("{floor}", String.valueOf(f)).replace("{room}", Tower.roomName(room));
            }
            case "ruqin" -> {
                int f = pickFloor();
                String room = randomRoom();
                Location l = roomLoc(w, f, room);
                int cnt = t.getInt("count", 3);
                for (int i = 0; i < cnt; i++) {
                    MythicBukkit.inst().getMobManager().spawnMob("SG_T" + f + "_JY_" + room, l.clone().add(rnd.nextInt(5) - 2, 0, rnd.nextInt(5) - 2));
                }
                desc = desc.replace("{floor}", String.valueOf(f)).replace("{room}", Tower.roomName(room));
            }
            case "kuangchao" -> {
                double m = t.getDouble("cooldown-mult", 0.5);
                savedCooldown.clear();
                for (MythicSpawner s : MythicBukkit.inst().getSpawnerManager().getSpawners()) {
                    if (s.getName().startsWith("sg_t") && !s.getName().endsWith("_jy") && !s.getName().endsWith("_boss")) {
                        savedCooldown.put(s.getName(), s.getCooldownSeconds());
                        s.setCooldownSeconds(Math.max(3, (int) Math.round(s.getCooldownSeconds() * m)));
                    }
                }
            }
            default -> {
            }
        }
        current = key;
        startAt = System.currentTimeMillis();
        endAt = startAt + dur;
        currentTitle = t.getString("name", key);
        bar = BossBar.bossBar(PvePlugin.c(currentTitle + " &f" + desc), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        plugin.broadcast("&6&l[杀戮尖塔事件] " + currentTitle + " &f开始了！" + desc + "&7（" + (dur / 60000 > 0 ? dur / 60000 + " 分钟" : dur / 1000 + " 秒") + "）");
        updateBar(startAt);
        return true;
    }

    private String randomRoom() {
        List<String> rooms = new ArrayList<>(plugin.tower.rooms.keySet());
        return rooms.get(rnd.nextInt(rooms.size()));
    }

    private Location roomLoc(World w, int floor, String room) {
        int[] xz = plugin.tower.rooms.get(room);
        return new Location(w, xz[0] + 0.5, plugin.tower.floors.get(floor).y(), xz[1] + 0.5);
    }

    private void updateBar(long now) {
        if (bar == null) {
            return;
        }
        bar.progress((float) Math.max(0, Math.min(1, (endAt - now) / (double) (endAt - startAt))));
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean in = plugin.inWorld(p.getLocation());
            if (in && viewers.add(p.getUniqueId())) {
                p.showBossBar(bar);
            } else if (!in && viewers.remove(p.getUniqueId())) {
                p.hideBossBar(bar);
            }
        }
    }

    private void tickGoblin(long now) {
        if (goblin == null) {
            return;
        }
        Entity g = Bukkit.getEntity(goblin);
        if (g == null || !g.isValid()) {
            return;
        }
        if (now >= goblinDeadline) {
            g.remove();
            goblin = null;
            plugin.broadcast("&6&l[杀戮尖塔事件] &f宝藏哥布林逃走了……");
            stopCurrent();
            return;
        }
        if (g.getLocation().distanceSquared(goblinHome) > 15 * 15) {
            g.teleport(goblinHome);
        }
    }

    void onMobDeath(MythicMobDeathEvent e, Entity ent) {
        if (goblin == null || !ent.getUniqueId().equals(goblin)) {
            return;
        }
        goblin = null;
        Location at = ent.getLocation();
        for (String spec : plugin.getConfig().getStringList("events.goblin-loot." + goblinFloor)) {
            ItemStack it = plugin.mythicItem(spec, rnd);
            if (it != null && it.getAmount() > 0) {
                at.getWorld().dropItemNaturally(at, it);
            }
        }
        String who = e.getKiller() instanceof Player p ? p.getName() : "有人";
        plugin.broadcast("&6&l[杀戮尖塔事件] &e" + who + " &f打倒了宝藏哥布林，战利品撒了一地！");
        stopCurrent();
    }

    /** 血月：怪物打玩家伤害提高。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHurt(EntityDamageByEntityEvent e) {
        if (!"xueyue".equals(current) || !(e.getEntity() instanceof Player p) || !plugin.inWorld(p.getLocation())) {
            return;
        }
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) {
            d = s;
        }
        if (d instanceof Player || !MythicBukkit.inst().getMobManager().isActiveMob(d.getUniqueId())) {
            return;
        }
        e.setDamage(e.getDamage() * type("xueyue").getDouble("damage-mult", 1.3));
    }

    void stopCurrent() {
        if (current == null) {
            return;
        }
        if ("kuangchao".equals(current)) {
            for (var en : savedCooldown.entrySet()) {
                MythicSpawner s = MythicBukkit.inst().getSpawnerManager().getSpawnerByName(en.getKey());
                if (s != null) {
                    s.setCooldownSeconds(en.getValue());
                }
            }
            savedCooldown.clear();
        }
        if (goblin != null) {
            Entity g = Bukkit.getEntity(goblin);
            if (g != null) {
                g.remove();
            }
            goblin = null;
        }
        if (bar != null) {
            for (UUID u : viewers) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) {
                    p.hideBossBar(bar);
                }
            }
        }
        viewers.clear();
        bar = null;
        if (System.currentTimeMillis() >= endAt) {
            plugin.broadcast("&6&l[杀戮尖塔事件] " + currentTitle + " &f结束了。");
        }
        current = null;
    }
}
