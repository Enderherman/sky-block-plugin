package pw.mc1800.sg.thirst;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

/** 酸岛口渴值：水分 0~max，随时间下降，喝净化水补充；渴了减速，脱水掉血。 */
public final class ThirstPlugin extends JavaPlugin implements Listener {

    private static final NamespacedKey ACID_WATER_TYPE = new NamespacedKey("acidisland", "water_type");
    private NamespacedKey key;

    private Set<String> worlds = new HashSet<>();
    private int max;
    private double drainSeconds, sprintMult, netherMult, dehydrateDamage;
    private int dehydrateSeconds, thirstyAt, showBelow;
    private final Map<String, Integer> drinks = new HashMap<>();
    private final Map<UUID, Double> progress = new HashMap<>();
    private final Map<UUID, Integer> dryTicks = new HashMap<>();
    private final Map<UUID, Boolean> warned = new HashMap<>();

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "water");
        saveDefaultConfig();
        load();
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new ThirstExpansion(this).register();
        }
    }

    private void load() {
        reloadConfig();
        var c = getConfig();
        worlds = new HashSet<>(c.getStringList("worlds"));
        max = c.getInt("max", 20);
        drainSeconds = Math.max(1, c.getDouble("drain-seconds", 60));
        sprintMult = c.getDouble("sprint-multiplier", 1.5);
        netherMult = c.getDouble("nether-multiplier", 1.5);
        thirstyAt = c.getInt("thirsty-at", 6);
        dehydrateDamage = c.getDouble("dehydrate-damage", 1.0);
        dehydrateSeconds = Math.max(1, c.getInt("dehydrate-seconds", 8));
        showBelow = c.getInt("show-always-below", 10);
        drinks.clear();
        ConfigurationSection d = c.getConfigurationSection("drinks");
        if (d != null) {
            for (String k : d.getKeys(false)) {
                drinks.put(k.toUpperCase(), d.getInt(k));
            }
        }
    }

    // ---------- 数值 ----------
    public int get(Player p) {
        Integer v = p.getPersistentDataContainer().get(key, PersistentDataType.INTEGER);
        return v == null ? max : Math.max(0, Math.min(max, v));
    }

    private void set(Player p, int v) {
        p.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, Math.max(0, Math.min(max, v)));
    }

    public int getMax() {
        return max;
    }

    private boolean active(Player p) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        if (p.hasPermission("sgthirst.bypass")) {
            return false;
        }
        return worlds.contains(p.getWorld().getName());
    }

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!active(p) || p.isDead()) {
                continue;
            }
            UUID id = p.getUniqueId();
            double step = 1.0 / drainSeconds;
            if (p.isSprinting()) {
                step *= sprintMult;
            }
            if (p.getWorld().getEnvironment() == World.Environment.NETHER) {
                step *= netherMult;
            }
            double acc = progress.getOrDefault(id, 0.0) + step;
            int v = get(p);
            if (acc >= 1.0) {
                acc -= 1.0;
                v = Math.max(0, v - 1);
                set(p, v);
                showBar(p, v);
            } else if (v <= showBelow && (Bukkit.getCurrentTick() / 20) % 3 == 0) {
                showBar(p, v);
            }
            progress.put(id, acc);
            applyEffects(p, v);
        }
    }

    private void applyEffects(Player p, int v) {
        UUID id = p.getUniqueId();
        if (v <= 0) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1, true, false, true));
            p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 40, 0, true, false, true));
            int t = dryTicks.getOrDefault(id, 0) + 1;
            if (t >= dehydrateSeconds) {
                t = 0;
                p.damage(dehydrateDamage);
                msg(p, "dehydrated");
            }
            dryTicks.put(id, t);
        } else {
            dryTicks.remove(id);
            if (v <= thirstyAt) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, true, false, true));
                if (!warned.getOrDefault(id, false)) {
                    warned.put(id, true);
                    msg(p, "thirsty");
                }
            } else {
                warned.remove(id);
            }
        }
    }

    private void showBar(Player p, int v) {
        int full = (int) Math.round(v * 10.0 / max);
        StringBuilder bar = new StringBuilder();
        String col = v <= 0 ? "&4" : v <= thirstyAt ? "&c" : v <= showBelow ? "&e" : "&b";
        bar.append(col);
        for (int i = 0; i < 10; i++) {
            if (i == full) {
                bar.append("&8");
            }
            bar.append('▮');
        }
        String s = getConfig().getString("messages.bar", "&b水分 {bar} &f{value}/{max}")
                .replace("{bar}", bar.toString()).replace("{value}", String.valueOf(v)).replace("{max}", String.valueOf(max));
        p.sendActionBar(color(s));
    }

    // ---------- 喝水 ----------
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        if (!worlds.contains(p.getWorld().getName())) {
            return;
        }
        ItemStack it = e.getItem();
        int add;
        String note = null;
        if (it.getType() == Material.POTION) {
            String type = waterType(it);
            if (type == null) {
                return; // 其它药水不算喝水
            }
            if (type.equals("purified")) {
                add = drinks.getOrDefault("PURIFIED", 8);
                note = "drink-purified";
            } else {
                add = drinks.getOrDefault("ACID", 2);
                note = "drink-acid";
            }
        } else {
            add = drinks.getOrDefault(it.getType().name(), 0);
        }
        if (add <= 0) {
            return;
        }
        int v = Math.min(max, get(p) + add);
        set(p, v);
        warned.remove(p.getUniqueId());
        showBar(p, v);
        if (note != null) {
            msg(p, note);
        }
    }

    /** 返回 "purified"、"acid"（酸水或普通水瓶），不是水瓶返回 null。 */
    private static String waterType(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        if (!(m instanceof PotionMeta pm)) {
            return null;
        }
        String tag = pm.getPersistentDataContainer().get(ACID_WATER_TYPE, PersistentDataType.STRING);
        if ("purified".equals(tag)) {
            return "purified";
        }
        if ("acid".equals(tag)) {
            return "acid";
        }
        if (pm.getBasePotionType() == PotionType.WATER && !pm.hasCustomEffects()) {
            return "acid";
        }
        return null;
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        set(e.getPlayer(), max);
        progress.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        progress.remove(id);
        dryTicks.remove(id);
        warned.remove(id);
    }

    // ---------- 指令 ----------
    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("shuifen")) {
            if (s instanceof Player p) {
                s.sendMessage(color(getConfig().getString("messages.status", "&b你的水分：&f{value}/{max}")
                        .replace("{value}", String.valueOf(get(p))).replace("{max}", String.valueOf(max))));
            }
            return true;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("reload")) {
            load();
            s.sendMessage(color("&a[口渴] 配置已重载"));
            return true;
        }
        if (a.length >= 3 && a[0].equalsIgnoreCase("set")) {
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null) {
                s.sendMessage(color("&c玩家不在线"));
                return true;
            }
            try {
                set(t, Integer.parseInt(a[2]));
                s.sendMessage(color("&a[口渴] " + t.getName() + " 水分设为 " + get(t)));
            } catch (NumberFormatException ex) {
                s.sendMessage(color("&c数字不对"));
            }
            return true;
        }
        s.sendMessage(color("&e/sgthirst reload | /sgthirst set <玩家> <0-" + max + ">"));
        return true;
    }

    private void msg(Player p, String k) {
        String s = getConfig().getString("messages." + k, "");
        if (!s.isEmpty()) {
            p.sendMessage(color(s));
        }
    }

    @SuppressWarnings("deprecation")
    static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
