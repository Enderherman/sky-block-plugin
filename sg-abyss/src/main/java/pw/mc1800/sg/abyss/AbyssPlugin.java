package pw.mc1800.sg.abyss;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** SG-Abyss：深渊之塔。 */
public final class AbyssPlugin extends JavaPlugin {

    enum End { DEATH, LEAVE, QUIT }

    static final String TAG = "sg_abyss";

    private final Map<UUID, Run> runs = new HashMap<>();
    private Store store;
    private Arena arena;
    private World world;
    private int ticks;
    /** 正在刷自己的怪（其余生物一律不让在塔里出现）。 */
    boolean spawning;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = new Store(this);
        world = openWorld();
        if (world == null) {
            getLogger().severe("塔世界打不开，插件停用");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(new AbyssListener(this), this);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            ticks++;
            for (Run r : new ArrayList<>(runs.values())) {
                r.tick(ticks);
            }
        }, 20, 5);
        getLogger().info("深渊之塔已就绪：世界 " + world.getName() + "，祝福 " + Bless.values().length + " 种，房间 " + Arena.ROOMS + " 间");
    }

    @Override
    public void onDisable() {
        for (Run r : new ArrayList<>(runs.values())) {
            finish(r, End.QUIT);
        }
    }

    private Arena arena() {
        if (arena == null) {
            arena = new Arena();
        }
        return arena;
    }

    /** Multiverse 之类按名字找生成器时用。 */
    @Override
    public ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        return arena();
    }

    private World openWorld() {
        String name = getConfig().getString("world", "shenyuan");
        World w = Bukkit.getWorld(name);
        if (w != null && !(w.getGenerator() instanceof Arena)) {
            getLogger().severe("世界 " + name + " 已经存在，而且不是深渊之塔生成的，请在 config.yml 换个名字");
            return null;
        }
        if (w == null) {
            w = new WorldCreator(name).environment(World.Environment.NORMAL).generateStructures(false).generator(arena()).createWorld();
        }
        if (w == null) {
            return null;
        }
        w.setDifficulty(Difficulty.NORMAL);
        w.setTime(18000);
        w.setStorm(false);
        w.setPVP(false);
        w.setGameRule(GameRules.ADVANCE_TIME, false);
        w.setGameRule(GameRules.ADVANCE_WEATHER, false);
        w.setGameRule(GameRules.KEEP_INVENTORY, true);
        w.setGameRule(GameRules.SPAWN_MOBS, false);
        w.setGameRule(GameRules.MOB_GRIEFING, false);
        w.setGameRule(GameRules.MOB_DROPS, false);
        w.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0);
        w.setGameRule(GameRules.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRules.SHOW_DEATH_MESSAGES, false);
        return w;
    }

    Store store() {
        return store;
    }

    Map<UUID, Run> runs() {
        return runs;
    }

    World world() {
        return world;
    }

    // ---------- 奖励 ----------

    /** 从第 1 层打到第 n 层的全额金币。 */
    long goldAt(int n) {
        long g = 0;
        for (int i = 1; i <= n; i++) {
            g += floorGold(i);
        }
        return g;
    }

    private long floorGold(int i) {
        return Math.round(getConfig().getDouble("rewards.gold-base", 100) + getConfig().getDouble("rewards.gold-per-floor", 20) * i);
    }

    List<Integer> bossRewardFloors() {
        ConfigurationSection s = getConfig().getConfigurationSection("rewards.boss");
        TreeMap<Integer, String> m = new TreeMap<>();
        if (s != null) {
            for (String k : s.getKeys(false)) {
                m.put(Integer.parseInt(k), k);
            }
        }
        return new ArrayList<>(m.keySet());
    }

    ConfigurationSection bossReward(int floor) {
        int use = -1;
        for (int f : bossRewardFloors()) {
            if (f <= floor) {
                use = f;
            }
        }
        return use < 0 ? null : getConfig().getConfigurationSection("rewards.boss." + use);
    }

    // ---------- 开始 / 结束 ----------

    void start(Player p, int floor, boolean test) {
        if (runs.containsKey(p.getUniqueId())) {
            p.sendMessage(Text.c(Text.TAG + "你已经在塔里了"));
            return;
        }
        if (p.isDead()) {
            return;
        }
        if (AbyssListener.recentPvp(p)) {
            p.sendMessage(Text.c(Text.TAG + "&c刚和玩家打过架，10 秒后再进"));
            return;
        }
        boolean[] used = new boolean[Math.max(1, getConfig().getInt("max-runs", 4))];
        for (Run r : runs.values()) {
            if (r.slot < used.length) {
                used[r.slot] = true;
            }
        }
        int slot = -1;
        for (int i = 0; i < used.length && slot < 0; i++) {
            if (!used[i]) {
                slot = i;
            }
        }
        if (slot < 0) {
            p.sendMessage(Text.c(Text.TAG + "塔里已经有 " + used.length + " 个人了，等一会儿再来"));
            return;
        }
        Run r = new Run(this, p, slot, world, test);
        runs.put(p.getUniqueId(), r);
        p.sendMessage(Text.c(Text.TAG + "祝你好运！中途想走输入 &e/shenyuan likai"));
        r.begin(floor);
    }

    void finish(Run r, End why) {
        if (runs.remove(r.player.getUniqueId()) == null) {
            return;
        }
        Player p = r.player;
        int cleared = r.cleared();
        int floor = r.floor();
        String blessText = r.blessText();
        r.end();
        sendBack(p);
        if (why == End.DEATH && !p.isDead()) {
            p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
        }

        if (r.test) {
            getLogger().info(p.getName() + " 测试局结束（" + why + "）：清到第 " + cleared + " 层，倒在第 " + floor + " 层");
            p.sendMessage(Text.c(Text.TAG + "测试局结束：到第 &d" + floor + " &f层。测试局不发奖、不记纪录"));
            return;
        }
        int today = store.todayBest(p.getUniqueId());
        double gold = 0;
        List<String> commands = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        double ratio = getConfig().getDouble("rewards.repeat-ratio", 0.3);
        for (int i = 1; i <= cleared; i++) {
            boolean fresh = i > today;
            gold += floorGold(i) * (fresh ? 1 : ratio);
            ConfigurationSection b = fresh && Run.isBoss(i) ? bossReward(i) : null;
            if (b != null) {
                texts.add("第 " + i + " 层 " + b.getString("text", ""));
                for (String c : b.getStringList("commands")) {
                    commands.add(c.replace("{player}", p.getName()));
                }
            }
        }
        long pay = Math.round(gold);
        int before = store.record(p, cleared);
        if (pay > 0 && !pay(p, pay)) {
            getLogger().warning("金币没发出去：" + p.getName() + " " + pay);
        }
        if (!commands.isEmpty()) {
            if (why == End.QUIT) {
                store.addPending(p.getUniqueId(), commands);   // 人已经走了，下次进服再给
            } else {
                run(commands);
            }
        }
        getLogger().info(p.getName() + " 结束（" + why + "）：清到第 " + cleared + " 层，金币 " + pay + "，祝福 "
                + blessText.replaceAll("&.", ""));
        if (why == End.QUIT) {
            return;
        }
        p.sendMessage(Text.c("&5&l━━━━━━ 深渊之塔 ━━━━━━"));
        p.sendMessage(Text.c(why == End.DEATH ? "&f你倒在了第 &c" + floor + " &f层" : "&f你在第 " + floor + " 层离开了"));
        p.sendMessage(Text.c("&f清完了 &d" + cleared + " &f层" + (cleared > before ? " &a新纪录！" : " &7（最高 " + before + " 层）")));
        p.sendMessage(Text.c("&f本局祝福：" + blessText));
        p.sendMessage(Text.c("&f获得金币 &6" + Text.num(pay)));
        for (String t : texts) {
            p.sendMessage(Text.c("&f首领奖励：&d" + t));
        }
        p.sendMessage(Text.c("&e&n[再来一局]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/shenyuan start")));
        int bc = getConfig().getInt("broadcast-floor", 10);
        if (bc > 0 && cleared >= bc && cleared > before) {
            getServer().broadcast(Text.c(Text.TAG + "&e" + p.getName() + " &f爬到了第 &d" + cleared + " &f层，刷新了自己的纪录！"));
        }
    }

    private boolean pay(Player p, long amount) {
        return Bukkit.getPluginManager().getPlugin("Vault") != null && VaultHook.deposit(p, amount);
    }

    private void run(List<String> commands) {
        for (String c : commands) {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c)) {
                getLogger().warning("奖励指令没执行成功：" + c);
            }
        }
    }

    /** 送回进塔前的位置，恢复游戏模式。 */
    void sendBack(Player p) {
        UUID id = p.getUniqueId();
        Location to = store.returnTo(id);
        GameMode gm = store.returnMode(id);
        if (!p.isDead() && !p.teleport(to, PlayerTeleportEvent.TeleportCause.PLUGIN)) {
            p.teleport(Bukkit.getWorlds().getFirst().getSpawnLocation(), PlayerTeleportEvent.TeleportCause.PLUGIN);
        }
        p.setGameMode(gm);
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) {
            p.setAllowFlight(true);
        }
        store.clearReturn(id);
    }

    void onJoin(Player p) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || runs.containsKey(p.getUniqueId())) {
                return;
            }
            if (p.getWorld().equals(world) && (store.hasReturn(p.getUniqueId()) || !p.hasPermission("sg.abyss.admin"))) {
                sendBack(p);   // 上次崩服时人还在塔里
            }
            List<String> l = store.takePending(p.getUniqueId());
            if (!l.isEmpty()) {
                run(l);
                p.sendMessage(Text.c(Text.TAG + "上次离开时的首领奖励已经补给你了"));
            }
        }, 40);
    }

    // ---------- 指令 ----------

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        boolean admin = s.hasPermission("sg.abyss.admin");
        if (sub.equals("reload") && admin) {
            reloadConfig();
            s.sendMessage(Text.c(Text.TAG + "配置已重载"));
            return true;
        }
        // /shenyuan test <玩家> <层> [祝福:级 ...]：从指定层开始，给服主试数值用
        if (sub.equals("test") && admin) {
            Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player x ? x : null;
            if (t == null || a.length < 3 || !a[2].matches("\\d{1,3}") || Integer.parseInt(a[2]) < 1) {
                s.sendMessage(Text.c(Text.TAG + "用法：/shenyuan test 玩家 层数 [祝福:级]，祝福 " + Arrays.toString(Bless.values())));
                return true;
            }
            start(t, Integer.parseInt(a[2]), true);
            Run r = runs.get(t.getUniqueId());
            for (int i = 3; r != null && i < a.length; i++) {
                String[] kv = a[i].split(":");
                try {
                    r.grant(Bless.valueOf(kv[0].toUpperCase(Locale.ROOT)), kv.length > 1 ? Integer.parseInt(kv[1]) : 1);
                } catch (IllegalArgumentException e) {
                    s.sendMessage(Text.c(Text.TAG + "没有这个祝福：" + a[i]));
                }
            }
            return true;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage("/shenyuan reload | test 玩家 层数 [祝福:级]");
            return true;
        }
        Run r = runs.get(p.getUniqueId());
        switch (sub) {
            case "start", "jinru" -> start(p, 1, false);
            case "likai", "leave" -> {
                if (r == null) {
                    p.sendMessage(Text.c(Text.TAG + "你不在塔里"));
                } else {
                    finish(r, End.LEAVE);
                }
            }
            case "zhufu" -> {
                if (r != null && r.state() == Run.State.CHOOSE) {
                    Menus.choose(r, p);
                }
            }
            default -> Menus.home(this, p);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1) {
            List<String> l = new ArrayList<>(List.of("start", "likai"));
            if (s.hasPermission("sg.abyss.admin")) {
                l.addAll(List.of("test", "reload"));
            }
            l.removeIf(x -> !x.startsWith(a[0].toLowerCase(Locale.ROOT)));
            return l;
        }
        return a.length == 2 && a[0].equals("test") ? null : List.of();
    }
}
