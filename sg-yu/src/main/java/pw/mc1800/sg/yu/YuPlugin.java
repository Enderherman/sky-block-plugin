package pw.mc1800.sg.yu;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/** 在哪种水域钓鱼，好处就不一样；钓到的普通鱼换成 40 种鱼之一，记进图鉴。宝藏和垃圾一概不碰。 */
public final class YuPlugin extends JavaPlugin implements Listener {

    private static final Set<Material> FISH = Set.of(Material.COD, Material.SALMON, Material.TROPICAL_FISH, Material.PUFFERFISH);

    static final class Gui implements InventoryHolder {
        final Map<Integer, String> commands = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** 一个人眼下在哪钓：鱼钩、水域、加成打几折。zone 空 = 鱼钩还没落水。 */
    private static final class Cast {
        FishHook hook;
        Zone zone;
        double factor;
    }

    private final Map<String, Zone> zones = new LinkedHashMap<>();
    private final Map<UUID, Cast> casts = new HashMap<>();
    /** 防挂机：站在哪、从什么时候起没挪过窝。 */
    private final Map<UUID, Location> spot = new HashMap<>();
    private final Map<UUID, Long> since = new HashMap<>();
    private final Map<UUID, String> told = new HashMap<>();
    private YamlConfiguration store;
    private Codex codex;
    private boolean dirty;
    private BukkitTask task;
    private TextDisplay board;
    private int boardPage;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = SafeYaml.load(new File(getDataFolder(), "codex.yml"), getLogger());
        codex = new Codex(store);
        load();
        getServer().getPluginManager().registerEvents(this, this);
        if (has("AuraSkills")) {
            getServer().getPluginManager().registerEvents(new AuraHook(this), this);
        }
        task = getServer().getScheduler().runTaskTimer(this, this::watchHooks, 5, 5);
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (dirty) {
                save();
            }
        }, 600, 600);
        getServer().getScheduler().runTaskTimer(this, this::boardTick, 200, 200);
        getLogger().info("水域 " + zones.size() + " 种，鱼 " + zones.values().stream().mapToInt(z -> z.fish().size()).sum() + " 种");
    }

    @Override
    public void onDisable() {
        if (task != null) {
            task.cancel();
        }
        if (board != null) {
            board.remove();
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Gui) {
                p.closeInventory();
            }
        }
        if (dirty) {
            save();
        }
    }

    private boolean has(String plugin) {
        return getServer().getPluginManager().isPluginEnabled(plugin);
    }

    private void load() {
        zones.clear();
        ConfigurationSection all = getConfig().getConfigurationSection("zones");
        for (String id : all == null ? List.<String>of() : all.getKeys(false)) {
            ConfigurationSection z = all.getConfigurationSection(id);
            List<Fish> fish = new ArrayList<>();
            ConfigurationSection fs = z.getConfigurationSection("fish");
            for (String f : fs.getKeys(false)) { // 名字 原版鱼 最小 最大 [档次] [时间]
                String[] a = fs.getString(f).trim().split("\\s+");
                try {
                    List<String> tail = List.of(a).subList(4, a.length);
                    Fish.Rank rank = tail.contains("king") ? Fish.Rank.KING : tail.contains("rare") ? Fish.Rank.RARE : Fish.Rank.COMMON;
                    fish.add(new Fish(f, a[0], Material.valueOf(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), rank,
                            tail.contains("night") ? "night" : tail.contains("rain") ? "rain" : "", rank == Fish.Rank.COMMON ? null : "SG_Yu_" + f));
                } catch (RuntimeException e) {
                    getLogger().warning("鱼 " + f + " 写错了，先不放：" + e.getMessage());
                }
            }
            zones.put(id, new Zone(id, z.getString("name", id), Material.valueOf(z.getString("icon", "COD")), z.getDouble("faster"), z.getDouble("twin"),
                    z.getDouble("xp"), z.getDouble("longer"), z.getDouble("mineral"), z.getDouble("gem"), z.getStringList("text"), fish));
        }
    }

    private void save() {
        try {
            SafeYaml.save(store, new File(getDataFolder(), "codex.yml"));
            dirty = false;
        } catch (IOException e) {
            dirty = true;
            getLogger().log(Level.SEVERE, "codex.yml 存不下去", e);
        }
    }

    // ---------- 抛竿：看鱼钩落在哪 ----------

    private double factor(World w) {
        if (getConfig().getStringList("off-worlds").contains(w.getName())) {
            return 0;
        }
        return getConfig().getStringList("full-worlds").contains(w.getName()) ? 1 : getConfig().getDouble("other-worlds", 0.5);
    }

    private Zone zoneAt(Location l) {
        return zones.get(Zone.of(l.getBlock().getBiome().getKey().getKey(), l.getBlockY(), l.getBlock().getLightFromSky(), getConfig().getInt("cave-below-y", 50)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCast(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.FISHING) {
            Cast c = new Cast();
            c.hook = e.getHook();
            casts.put(e.getPlayer().getUniqueId(), c);
        }
    }

    /** 鱼钩落水才知道是哪种水域。 */
    private void watchHooks() {
        casts.entrySet().removeIf(en -> !en.getValue().hook.isValid());
        for (var en : casts.entrySet()) {
            Cast c = en.getValue();
            Player p = Bukkit.getPlayer(en.getKey());
            if (c.zone == null && p != null && c.hook.isInWater()) {
                landed(p, c);
            }
        }
    }

    private void landed(Player p, Cast c) {
        c.zone = zoneAt(c.hook.getLocation());
        if (c.zone == null) {
            return;
        }
        boolean idle = idle(p);
        c.factor = idle ? 0 : factor(c.hook.getWorld());
        double f = c.zone.faster() * c.factor;
        if (f > 0) {
            int min = Math.max(1, (int) Math.round(c.hook.getMinWaitTime() * (1 - f)));
            c.hook.setWaitTime(min, Math.max(min, (int) Math.round(c.hook.getMaxWaitTime() * (1 - f))));
            // 落水时等待时间多半已经定了，直接把剩下的缩短
            if (c.hook.getWaitTime() > 0) {
                c.hook.setWaitTime(Math.max(1, (int) Math.round(c.hook.getWaitTime() * (1 - f))));
            }
        }
        String bonus = c.factor <= 0 ? idle ? "&c站太久了，挪几步加成才回来" : "&7这里没有水域加成" : bonus(c.zone, c.factor);
        p.sendActionBar(Text.c("&b" + c.zone.name() + " &7| " + bonus));
        if (!c.zone.id().equals(told.put(p.getUniqueId(), c.zone.id()))) {
            p.sendMessage(Text.c("&b[钓鱼] &f这片水是 &b" + c.zone.name() + "&f：" + bonus
                    + (c.factor > 0 && c.factor < 1 ? " &7（去资源世界钓是满的）" : "") + "&f。输入 &a/yutu &f看这里有哪些鱼。"));
        }
    }

    /** 当地加成的一句话，数字按打折后的算。 */
    private String bonus(Zone z, double k) {
        List<String> l = new ArrayList<>();
        add(l, z.faster(), k, "上钩快 ");
        add(l, z.twin(), k, "一次钓两条的机会 ");
        add(l, z.xp(), k, "钓鱼技能经验 +");
        add(l, z.longer(), k, "鱼的个头 +");
        add(l, z.mineral(), k, "带上矿物的机会 ");
        return "&a" + String.join("&7，&a", l) + (z.gem() > 0 ? "&7，&d偶尔有宝石" : "");
    }

    private static void add(List<String> l, double v, double k, String name) {
        if (v > 0) {
            l.add(name + Math.round(v * k * 100) + "%");
        }
    }

    double xpBonus(Player p) {
        Cast c = p == null ? null : casts.get(p.getUniqueId());
        return c == null || c.zone == null ? 0 : c.zone.xp() * c.factor;
    }

    /** 三格内连着钓了 idle-minutes 分钟就算挂机。鱼照样上钩，只是没有加成和稀有鱼。 */
    private boolean idle(Player p) {
        Location now = p.getLocation();
        Location old = spot.get(p.getUniqueId());
        long t = System.currentTimeMillis();
        if (old == null || old.getWorld() != now.getWorld() || old.distanceSquared(now) > 9) {
            spot.put(p.getUniqueId(), now);
            since.put(p.getUniqueId(), t);
            return false;
        }
        return t - since.get(p.getUniqueId()) > getConfig().getLong("idle-minutes", 30) * 60_000L;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        casts.remove(id);
        spot.remove(id);
        since.remove(id);
        told.remove(id);
    }

    // ---------- 上钩 ----------

    /** 要在别的插件（MONITOR）数鱼、给经验之前换好。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCatch(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item item)) {
            return;
        }
        ItemStack got = item.getItemStack();
        Cast c = casts.get(e.getPlayer().getUniqueId());
        if (!FISH.contains(got.getType()) || got.hasItemMeta() || c == null) {
            return; // 宝藏和垃圾照原样
        }
        Player p = e.getPlayer();
        if (c.zone == null) {
            landed(p, c);
        }
        Zone z = c.zone;
        if (z == null || factor(p.getWorld()) <= 0) {
            return;
        }
        World w = p.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        boolean night = w.getTime() >= 13000 && w.getTime() < 23000;
        double k = c.factor;
        Fish f = Fish.pick(z.fish(), night, w.hasStorm(), getConfig().getDouble("rare-chance", 0.064) * k, getConfig().getDouble("king-chance", 0.006) * k, r);
        if (f == null) {
            return;
        }
        double cm = f.roll(r, z.longer() * k);
        int amount = 1;
        ItemStack special = f.item() != null && has("MythicMobs") ? MythicHook.make(f.item()) : null;
        if (special != null) {
            item.setItemStack(special);
        } else {
            // 原版抽到的热带鱼、河豚留着，酿造和委托要用
            boolean keep = got.getType() == Material.TROPICAL_FISH || got.getType() == Material.PUFFERFISH;
            amount = r.nextDouble() < z.twin() * k ? 2 : 1;
            item.setItemStack(new ItemStack(keep ? got.getType() : f.look(), amount));
        }
        caught(p, z, f, cm, amount);
        extras(p, z, k, r);
    }

    private void caught(Player p, Zone z, Fish f, double cm, int amount) {
        int news = codex.add(p.getUniqueId(), p.getName(), f.id(), cm);
        dirty = true;
        String name = (f.rank() == Fish.Rank.COMMON ? "&f" : f.rank() == Fish.Rank.RARE ? "&b" : "&6&l") + f.name();
        String size = " &e" + cm + " 厘米";
        p.sendActionBar(Text.c("&b钓到 " + name + size + (amount > 1 ? " &a一次两条" : "") + (news == 1 ? " &a个人新纪录" : "")));
        if (news == 2) {
            p.sendMessage(Text.c("&b[钓鱼] &f图鉴新鱼：" + name + size + "&f，" + z.name() + " &a" + codex.have(p.getUniqueId(), z.fish()) + "&7/" + z.fish().size()));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
            rewards(p, z);
        }
        if (f.rank() == Fish.Rank.KING) {
            Bukkit.broadcast(Text.c("&b[钓鱼] &e" + p.getName() + " &f在" + z.name() + "钓到了鱼王 &6&l" + f.name() + size + "&f！"));
        } else if (f.rank() == Fish.Rank.RARE && news != 2) {
            p.sendMessage(Text.c("&b[钓鱼] &f钓到稀有鱼 " + name + size + "&f，能卖个好价钱。"));
        }
        if (has("SG-Quest")) {
            QuestHook.caught(p, z.id(), f.name(), cm);
        }
    }

    private void extras(Player p, Zone z, double k, ThreadLocalRandom r) {
        List<String> minerals = getConfig().getStringList("minerals");
        if (!minerals.isEmpty() && r.nextDouble() < z.mineral() * k) {
            String[] a = minerals.get(r.nextInt(minerals.size())).trim().split("\\s+");
            ItemStack it = new ItemStack(Material.valueOf(a[0]), Integer.parseInt(a[1]));
            p.getInventory().addItem(it).values().forEach(x -> p.getWorld().dropItem(p.getLocation(), x));
            p.sendMessage(Text.c("&b[钓鱼] &f鱼钩带上来 ").append(Text.name(it.getType())).append(Text.c(" &e×" + it.getAmount())));
        }
        String day = LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();
        if (r.nextDouble() < z.gem() * k && codex.gems(p.getUniqueId(), day) < getConfig().getInt("gem-per-day", 2)) {
            codex.takeGem(p.getUniqueId(), day);
            save();
            run(getConfig().getString("gem-command", ""), p);
            p.sendMessage(Text.c("&b[钓鱼] &d鱼肚子里有一颗未鉴定的宝石！"));
        }
    }

    private void run(String command, Player p) {
        if (!command.isBlank()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("{player}", p.getName()));
        }
    }

    private void rewards(Player p, Zone z) {
        UUID id = p.getUniqueId();
        if (codex.have(id, z.fish()) == z.fish().size() && codex.claim(id, z.id())) {
            save(); // 先记上再发，免得重复发
            getConfig().getStringList("reward.zone.commands").forEach(c -> run(c, p));
            Bukkit.broadcast(Text.c("&b[钓鱼] &e" + p.getName() + " &f集齐了" + z.name() + "的 " + z.fish().size() + " 种鱼！"));
            p.sendMessage(Text.c("&b[钓鱼] &f奖励：" + getConfig().getString("reward.zone.text", "")));
        }
        if (zones.values().stream().allMatch(x -> codex.have(id, x.fish()) == x.fish().size()) && codex.claim(id, "all")) {
            save();
            getConfig().getStringList("reward.all.commands").forEach(c -> run(c, p));
            Bukkit.broadcast(Text.c("&b[钓鱼] &6&l" + p.getName() + " 集齐了全部 " + zones.values().stream().mapToInt(x -> x.fish().size()).sum() + " 种鱼！"));
            p.sendMessage(Text.c("&b[钓鱼] &f奖励：" + getConfig().getString("reward.all.text", "")));
        }
    }

    // ---------- 图鉴 ----------

    // ---------- 鱼王榜 ----------

    /** 码头盖好才开。没装 SG-Taoyuan 就一直不开。 */
    private boolean kingsOpen() {
        return getServer().getPluginManager().getPlugin("SG-Taoyuan") != null && TaoyuanHook.opened(getConfig().getString("king-board.need", "matou"));
    }

    /** 全服纪录最多的几个人：名字到几条。 */
    private List<Map.Entry<String, Integer>> kings() {
        Map<String, Integer> n = new HashMap<>();
        zones.values().forEach(z -> z.fish().stream().filter(f -> codex.record(f.id()) > 0).forEach(f -> n.merge(codex.recordName(f.id()), 1, Integer::sum)));
        return n.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(5).toList();
    }

    /** 码头墙上的榜，每十秒翻一种水域。 */
    private void boardTick() {
        String[] a = getConfig().getString("king-board.at", "").trim().split("\\s+"); // 世界 x y z 朝向
        World w = a.length == 5 ? Bukkit.getWorld(a[0]) : null;
        if (w == null || zones.isEmpty() || !kingsOpen()) {
            return;
        }
        Location l = new Location(w, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), Float.parseFloat(a[4]), 0);
        if (!l.isChunkLoaded()) {
            return;
        }
        if (board == null || !board.isValid()) {
            board = w.spawn(l, TextDisplay.class, d -> {
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.FIXED);
                d.setLineWidth(400);
            });
        }
        Zone z = List.copyOf(zones.values()).get(boardPage++ % zones.size());
        StringBuilder s = new StringBuilder("&3&l鱼王榜 &b" + z.name());
        for (Fish f : z.fish()) {
            s.append("\n&f").append(f.name()).append(codex.record(f.id()) > 0 ? " &e" + codex.record(f.id()) + " 厘米 &a" + codex.recordName(f.id()) : " &8还没有人");
        }
        board.text(Text.c(s.toString()));
    }

    private void openKings(Player p) {
        if (!kingsOpen()) {
            p.sendMessage(Text.c("&3[码头] &7渔港码头盖好才有鱼王榜。你钓过的最大一条先记着，输入 &a/yutu &7能看。"));
            return;
        }
        Gui g = new Gui();
        g.inv = Bukkit.createInventory(g, 54, Text.c("&8鱼王榜"));
        int row = 0;
        for (Zone z : zones.values()) {
            if (row >= 5) {
                break;
            }
            g.inv.setItem(row * 9, Text.icon(z.icon(), Text.c("&b&l" + z.name()), List.of(Text.c("&f这种水里每种鱼的全服最大纪录")), false));
            for (int i = 0; i < z.fish().size() && i < 8; i++) {
                Fish f = z.fish().get(i);
                double cm = codex.record(f.id());
                g.inv.setItem(row * 9 + 1 + i, cm > 0
                        ? Text.icon(f.look(), Text.c("&f" + f.name()), List.of(Text.c("&f最大 &e" + cm + " 厘米"), Text.c("&f鱼王 &a" + codex.recordName(f.id())), Text.c("&7你的最大 " + codex.best(p.getUniqueId(), f.id()) + " 厘米")),
                        codex.recordName(f.id()).equals(p.getName()))
                        : Text.icon(Material.GRAY_DYE, Text.c("&7" + f.name()), List.of(Text.c("&8还没有人钓到")), false));
            }
            row++;
        }
        var pane = Text.icon(Material.LIGHT_BLUE_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 45; i < 54; i++) {
            g.inv.setItem(i, pane);
        }
        List<Component> top = new ArrayList<>();
        int i = 1;
        for (var k : kings()) {
            top.add(Text.c("&7第 " + i++ + " 名 &e" + k.getKey() + " &f" + k.getValue() + " 种"));
        }
        g.inv.setItem(49, Text.icon(Material.HEART_OF_THE_SEA, Text.c("&6谁的鱼王最多"), top.isEmpty() ? List.of(Text.c("&8还没有纪录")) : top, false));
        g.inv.setItem(47, Text.icon(Material.BOOK, Text.c("&e看我的图鉴"), List.of(), false));
        g.commands.put(47, "yutu");
        g.inv.setItem(53, Text.icon(Material.BARRIER, Text.c("&c关闭"), List.of(), false));
        g.commands.put(53, "");
        p.openInventory(g.inv);
    }

    private void open(Player p) {
        Gui g = new Gui();
        g.inv = Bukkit.createInventory(g, 54, Text.c("&8鱼类图鉴"));
        UUID id = p.getUniqueId();
        String tonight = has("SG-Quest") ? QuestHook.zone() : "";
        int row = 0;
        long total = 0;
        int all = 0;
        for (Zone z : zones.values()) {
            if (row >= 5) {
                break;
            }
            long have = codex.have(id, z.fish());
            total += have;
            all += z.fish().size();
            List<Component> lore = new ArrayList<>();
            z.text().forEach(t -> lore.add(Text.c("&7" + t)));
            lore.add(Text.c(""));
            lore.add(Text.c("&f资源世界：" + bonus(z, 1)));
            lore.add(Text.c("&f领地、地皮、主城：" + bonus(z, getConfig().getDouble("other-worlds", 0.5))));
            if (z.id().equals(tonight)) {
                lore.add(Text.c("&e今晚 8 点的钓鱼大赛就比这里的鱼"));
            }
            lore.add(Text.c(""));
            lore.add(Text.c("&f图鉴 &a" + have + "&7/" + z.fish().size()));
            lore.add(Text.c(codex.claimed(id, z.id()) ? "&a✔ 集齐奖励已领" : "&f集齐奖励：" + getConfig().getString("reward.zone.text", "")));
            g.inv.setItem(row * 9, Text.icon(z.icon(), Text.c("&b&l" + z.name()), lore, z.id().equals(tonight)));
            for (int i = 0; i < z.fish().size() && i < 8; i++) {
                g.inv.setItem(row * 9 + 1 + i, icon(id, z.fish().get(i)));
            }
            row++;
        }
        var pane = Text.icon(Material.LIGHT_BLUE_STAINED_GLASS_PANE, Component.text(" "), List.of(), false);
        for (int i = 45; i < 54; i++) {
            g.inv.setItem(i, pane);
        }
        g.inv.setItem(47, Text.icon(Material.BOOK, Text.c("&e怎么玩"), List.of(
                Text.c("&f在哪种水域钓，就有哪种加成，走开就没了。"),
                Text.c("&f资源世界加成给满，别的地方减半，稀有鱼也少一半。"),
                Text.c("&f钓到的普通鱼会变成图鉴里的鱼，长度有大有小。"),
                Text.c("&f稀有鱼和鱼王用 &a/hs &f能卖好价钱。"),
                Text.c("&7附魔书、鞍这些宝藏的机会和原来一样。"),
                Text.c("&7站在一个地方钓超过 " + getConfig().getInt("idle-minutes", 30) + " 分钟，挪几步加成才回来。")), false));
        g.inv.setItem(49, Text.icon(Material.NAUTILUS_SHELL, Text.c("&6全部集齐 &a" + total + "&7/" + all), List.of(
                Text.c(codex.claimed(id, "all") ? "&a✔ 已领" : "&f奖励：" + getConfig().getString("reward.all.text", ""))), false));
        if (!tonight.isEmpty()) {
            g.inv.setItem(51, Text.icon(Material.FISHING_ROD, Text.c("&b钓鱼大赛"), List.of(
                    Text.c("&f每晚 8 点到 10 点，比谁的一条最大。"),
                    Text.c("&f今晚比：&b" + (zones.containsKey(tonight) ? zones.get(tonight).name() : tonight)),
                    Text.c(""), Text.c("&a点击看排名")), false));
            g.commands.put(51, "dy");
        }
        g.inv.setItem(53, Text.icon(Material.BARRIER, Text.c("&c关闭"), List.of(), false));
        g.commands.put(53, "");
        p.openInventory(g.inv);
    }

    private ItemStack icon(UUID id, Fish f) {
        int n = codex.count(id, f.id());
        List<Component> lore = new ArrayList<>();
        lore.add(Text.c(f.rank().label + " &7· " + f.hint() + "能钓到"));
        lore.add(Text.c("&7个头 " + num(f.min()) + "~" + num(f.max()) + " 厘米"));
        lore.add(Text.c(""));
        if (n > 0) {
            lore.add(Text.c("&f钓过 &a" + n + " &f条，最大 &e" + codex.best(id, f.id()) + " 厘米"));
        } else {
            lore.add(Text.c("&8还没钓到"));
        }
        if (codex.record(f.id()) > 0) {
            lore.add(Text.c("&f全服最大 &e" + codex.record(f.id()) + " 厘米 &7" + codex.recordName(f.id())));
        }
        return Text.icon(n > 0 ? f.look() : Material.GRAY_DYE, Text.c(n > 0 ? "&f" + f.name() : "&7" + f.name()), lore, n > 0 && f.rank() != Fish.Rank.COMMON);
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Gui g)) {
            return;
        }
        e.setCancelled(true);
        String cmd = e.getClickedInventory() == g.inv ? g.commands.get(e.getSlot()) : null;
        if (cmd != null && e.getWhoClicked() instanceof Player p) {
            getServer().getScheduler().runTask(this, () -> {
                p.closeInventory();
                if (!cmd.isEmpty()) {
                    p.performCommand(cmd);
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Gui) {
            e.setCancelled(true);
        }
    }

    // ---------- 指令 ----------

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equals("yuwang")) {
            if (s instanceof Player p) {
                openKings(p);
            }
            return true;
        }
        if (cmd.getName().equals("yutu")) {
            if (s instanceof Player p) {
                open(p);
            }
            return true;
        }
        if (a.length == 1 && a[0].equals("reload")) {
            reloadConfig();
            load();
            s.sendMessage(Text.c("&a已重新读取 config.yml"));
        } else if (a.length == 2 && a[0].equals("where")) { // 看某人脚下算哪种水域
            Player p = Bukkit.getPlayerExact(a[1]);
            Zone z = p == null ? null : zoneAt(p.getLocation());
            s.sendMessage(Text.c(z == null ? "&c没有" : "&f" + z.name() + "，打 " + factor(p.getWorld()) + " 折"));
        } else {
            s.sendMessage(Text.c("&e/sgyu reload|where <玩家>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        return cmd.getName().equals("sgyu") && a.length == 1 ? List.of("reload", "where") : a.length == 2 ? null : List.of();
    }
}
