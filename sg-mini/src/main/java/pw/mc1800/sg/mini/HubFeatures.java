package pw.mc1800.sg.mini;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 主城：传送门（站进区域就执行玩家指令）、圣诞彩蛋（找礼物，记在玩家身上）、弹跳垫。
 */
public final class HubFeatures {

    record Box(String world, double x0, double y0, double z0, double x1, double y1, double z1) {
        boolean has(Location l) {
            return l.getWorld() != null && l.getWorld().getName().equals(world)
                    && l.getX() >= x0 && l.getX() < x1 + 1 && l.getY() >= y0 && l.getY() < y1 + 1
                    && l.getZ() >= z0 && l.getZ() < z1 + 1;
        }
    }

    record Portal(String id, Box box, String command, String message) {}

    record Egg(String id, String world, double x, double y, double z, String name) {}

    record Plate(String world, int x, int y, int z, String message) {}

    private final MiniPlugin plugin;
    private final List<Portal> portals = new ArrayList<>();
    private final List<Egg> eggs = new ArrayList<>();
    private final List<Box> pads = new ArrayList<>();
    private final List<Plate> plates = new ArrayList<>();
    private final Map<UUID, Long> plateCd = new HashMap<>();
    // 台球厅：进来自动发球杆，出去收走
    private Box poolHall;
    private String cueCommand = "dummypool cue get default";
    private final Set<UUID> inHall = new HashSet<>();
    private static final NamespacedKey CUE_KEY = new NamespacedKey("dummypool", "dummypool_cue");
    private static final org.bukkit.Color[] FW_COLORS = {org.bukkit.Color.RED, org.bukkit.Color.LIME, org.bukkit.Color.AQUA,
            org.bukkit.Color.YELLOW, org.bukkit.Color.FUCHSIA, org.bukkit.Color.ORANGE, org.bukkit.Color.WHITE};
    private double padPower = 1.6;
    private final Map<UUID, String> inPortal = new HashMap<>();
    private final NamespacedKey eggKey;

    public HubFeatures(MiniPlugin plugin) {
        this.plugin = plugin;
        this.eggKey = new NamespacedKey(plugin, "eggs");
    }

    private static Box box(String world, String a, String b) {
        String[] p = a.split("[ ,]+"), q = b.split("[ ,]+");
        double x0 = Double.parseDouble(p[0]), y0 = Double.parseDouble(p[1]), z0 = Double.parseDouble(p[2]);
        double x1 = Double.parseDouble(q[0]), y1 = Double.parseDouble(q[1]), z1 = Double.parseDouble(q[2]);
        return new Box(world, Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1), Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1));
    }

    public void load() {
        portals.clear();
        eggs.clear();
        pads.clear();
        plates.clear();
        String world = plugin.getConfig().getString("hub.world", "zhucheng");
        ConfigurationSection ps = plugin.getConfig().getConfigurationSection("hub.portals");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                ConfigurationSection s = ps.getConfigurationSection(id);
                portals.add(new Portal(id, box(world, s.getString("from"), s.getString("to")),
                        s.getString("command", ""), s.getString("message", "")));
            }
        }
        ConfigurationSection es = plugin.getConfig().getConfigurationSection("hub.eggs");
        if (es != null) {
            for (String id : es.getKeys(false)) {
                String[] p = es.getString(id + ".at", "0 0 0").split("[ ,]+");
                eggs.add(new Egg(id, world, Double.parseDouble(p[0]) + 0.5, Double.parseDouble(p[1]), Double.parseDouble(p[2]) + 0.5,
                        es.getString(id + ".name", id)));
            }
        }
        for (String s : plugin.getConfig().getStringList("hub.pads")) {
            String[] a = s.split(";");
            pads.add(box(world, a[0], a[1]));
        }
        padPower = plugin.getConfig().getDouble("hub.pad-power", 1.6);
        poolHall = null;
        ConfigurationSection ph = plugin.getConfig().getConfigurationSection("hub.pool-hall");
        if (ph != null && ph.getBoolean("enabled", true)) {
            poolHall = box(world, ph.getString("from"), ph.getString("to"));
            cueCommand = ph.getString("cue-command", cueCommand);
        }
        ConfigurationSection fs = plugin.getConfig().getConfigurationSection("hub.firework-plates");
        if (fs != null) {
            for (String id : fs.getKeys(false)) {
                String[] p = fs.getString(id + ".at", "0 0 0").split("[ ,]+");
                plates.add(new Plate(world, (int) Math.floor(Double.parseDouble(p[0])), (int) Math.floor(Double.parseDouble(p[1])),
                        (int) Math.floor(Double.parseDouble(p[2])), fs.getString(id + ".message", "")));
            }
        }
    }

    private static boolean isCue(org.bukkit.inventory.ItemStack it) {
        if (it == null || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(CUE_KEY, PersistentDataType.BOOLEAN);
    }

    private static boolean hasCue(Player p) {
        for (org.bukkit.inventory.ItemStack it : p.getInventory().getContents()) if (isCue(it)) return true;
        return false;
    }

    /** 收走球杆（离开台球厅 / 换世界 / 下线） */
    public void takeCue(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        boolean took = false;
        for (int i = 0; i < inv.getSize(); i++) {
            if (isCue(inv.getItem(i))) { inv.setItem(i, null); took = true; }
        }
        if (took) p.sendMessage(Text.c(plugin.prefix() + "&f离开台球厅，球杆已收回~"));
    }

    public void forget(Player p) { inHall.remove(p.getUniqueId()); }

    /** 让玩家退出台球对局（对局中则本局结束），避免离开后回合提示一直挂着 */
    public void leavePool(Player p, String why) {
        if (Bukkit.getPluginManager().getPlugin("DummyPool") == null) return;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "dummypool sgleave " + p.getUniqueId() + " " + p.getName() + why);
    }

    private void fireworks(Location l) {
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        for (int i = 0; i < 4; i++) {
            Location at = l.clone().add(r.nextDouble(-2.5, 2.5), 0.5, r.nextDouble(-2.5, 2.5));
            org.bukkit.entity.Firework fw = l.getWorld().spawn(at, org.bukkit.entity.Firework.class);
            org.bukkit.inventory.meta.FireworkMeta m = fw.getFireworkMeta();
            org.bukkit.FireworkEffect.Type[] types = org.bukkit.FireworkEffect.Type.values();
            m.addEffect(org.bukkit.FireworkEffect.builder().with(types[r.nextInt(types.length)])
                    .withColor(FW_COLORS[r.nextInt(FW_COLORS.length)], FW_COLORS[r.nextInt(FW_COLORS.length)])
                    .withFade(org.bukkit.Color.WHITE).flicker(r.nextBoolean()).trail(true).build());
            m.setPower(1);
            fw.setFireworkMeta(m);
        }
        l.getWorld().playSound(l, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
    }

    /** 主城出生点 */
    public Location spawn() {
        String world = plugin.getConfig().getString("hub.world", "zhucheng");
        String[] a = plugin.getConfig().getString("hub.spawn", "0.5 65 0.5 0 0").split("[ ,]+");
        org.bukkit.World w = Bukkit.getWorld(world);
        if (w == null) w = Bukkit.getWorlds().get(0);
        return new Location(w, Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2]),
                a.length > 3 ? Float.parseFloat(a[3]) : 0f, a.length > 4 ? Float.parseFloat(a[4]) : 0f);
    }

    public boolean isHub(org.bukkit.World w) {
        return w != null && w.getName().equals(plugin.getConfig().getString("hub.world", "zhucheng"));
    }

    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location l = p.getLocation();
            if (isHub(l.getWorld()) && l.getY() < plugin.getConfig().getDouble("hub.void-y", 0)) {
                p.teleport(spawn());
                p.setFallDistance(0);
                continue;
            }
            // 传送门：进入时触发一次
            String now = null;
            for (Portal po : portals) {
                if (po.box().has(l)) {
                    now = po.id();
                    if (!po.id().equals(inPortal.get(p.getUniqueId()))) {
                        if (!po.message().isEmpty()) p.sendMessage(Text.c(plugin.prefix() + po.message()));
                        p.playSound(l, Sound.BLOCK_PORTAL_TRAVEL, 0.25f, 1.8f);
                        if (!po.command().isEmpty()) p.performCommand(po.command());
                    }
                    break;
                }
            }
            if (now == null) inPortal.remove(p.getUniqueId());
            else inPortal.put(p.getUniqueId(), now);
            // 弹跳垫
            for (Box b : pads) {
                if (b.has(l) && p.isOnGround()) {
                    p.setVelocity(p.getLocation().getDirection().setY(0).normalize().multiply(0.4).setY(padPower));
                    p.playSound(l, Sound.BLOCK_SLIME_BLOCK_FALL, 1f, 1.5f);
                    p.getWorld().spawnParticle(Particle.SNOWFLAKE, l, 20, 0.4, 0.2, 0.4, 0.05);
                    break;
                }
            }
            // 台球厅
            if (poolHall != null) {
                boolean in = poolHall.has(l);
                boolean was = inHall.contains(p.getUniqueId());
                if (in && !was) {
                    inHall.add(p.getUniqueId());
                    if (!hasCue(p)) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "execute as " + p.getUniqueId() + " run " + cueCommand);
                        p.sendMessage(Text.c(plugin.prefix() + "&a欢迎来到台球厅！已发放球杆，&e右键点球桌上方的字 &a开局（左键和 AI 练习）"));
                    }
                } else if (!in && was) {
                    inHall.remove(p.getUniqueId());
                    takeCue(p);
                    leavePool(p, " 离开了台球厅，本局结束");
                }
            }
            // 烟花压力板：站上去放一轮烟花（每人 4 秒冷却）
            for (Plate pl : plates) {
                if (l.getBlockX() == pl.x() && l.getBlockY() == pl.y() && l.getBlockZ() == pl.z()
                        && l.getWorld().getName().equals(pl.world())) {
                    long t = System.currentTimeMillis();
                    Long last = plateCd.get(p.getUniqueId());
                    if (last == null || t - last > 4000) {
                        plateCd.put(p.getUniqueId(), t);
                        fireworks(l);
                        if (!pl.message().isEmpty()) p.sendMessage(Text.c(plugin.prefix() + pl.message()));
                    }
                    break;
                }
            }
            // 彩蛋
            for (Egg e : eggs) {
                if (!l.getWorld().getName().equals(e.world())) break;
                double dx = l.getX() - e.x(), dy = l.getY() - e.y(), dz = l.getZ() - e.z();
                if (dx * dx + dz * dz <= 1.44 && dy > -1 && dy < 2) found(p, e);
            }
        }
    }

    private Set<String> foundSet(Player p) {
        String s = p.getPersistentDataContainer().getOrDefault(eggKey, PersistentDataType.STRING, "");
        Set<String> set = new HashSet<>();
        for (String x : s.split(",")) if (!x.isEmpty()) set.add(x);
        return set;
    }

    public int foundCount(Player p) {
        return foundSet(p).size();
    }

    public int eggTotal() {
        return eggs.size();
    }

    private void found(Player p, Egg e) {
        Set<String> set = foundSet(p);
        if (!set.add(e.id())) return;
        p.getPersistentDataContainer().set(eggKey, PersistentDataType.STRING, String.join(",", set));
        int n = set.size(), total = eggs.size();
        p.showTitle(Title.title(Text.c("&c&l✦ &f圣诞彩蛋 &a&l✦"), Text.c("&e" + e.name() + " &f(" + n + "/" + total + ")"),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2000), Duration.ofMillis(500))));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.2f);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 30, 0.5, 0.6, 0.5, 0);
        if (n == total) {
            Bukkit.broadcast(Text.c(plugin.prefix() + "&e" + p.getName() + " &f找齐了主城全部 &c" + total + " &f个圣诞彩蛋！&a🎄"));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        } else {
            p.sendMessage(Text.c(plugin.prefix() + "&f找到圣诞彩蛋「&e" + e.name() + "&f」，还差 &c" + (total - n) + " &f个，继续找找吧~"));
        }
    }
}
