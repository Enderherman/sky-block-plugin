package pw.mc1800.sg.abyss;

import net.kyori.adventure.text.event.ClickEvent;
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
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Level;

/** SG-Abyss：深渊之塔。 */
public final class AbyssPlugin extends JavaPlugin {

    enum End { DEATH, LEAVE, QUIT }

    static final String TAG = "sg_abyss";

    /** 玩家 → 他在的那一局；队友指向同一局。 */
    private final Map<UUID, Run> runs = new HashMap<>();
    private final Parties parties = new Parties(this);
    private Store store;
    private Arena arena;
    private World world;
    private int ticks;
    /** 正在关服：插件已停用，不能再排任务；金币和首领奖励留到下次进服发。 */
    private boolean closing;
    /** 正在刷自己的怪（其余生物一律不让在塔里出现）。 */
    boolean spawning;

    @Override
    public void onEnable() {
        freshConfig();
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
            for (Run r : new LinkedHashSet<>(runs.values())) {
                r.tick(ticks);
            }
            if (ticks % 240 == 0 && store.weekOver()) {
                settleWeek();
            }
        }, 20, 5);
        // Multiverse 登记世界时会改回它的默认值，等它弄完再设一次
        Bukkit.getScheduler().runTaskLater(this, () -> {
            world.setPVP(false);
            world.setAutoSave(false);
        }, 100);
        getLogger().info("深渊之塔已就绪：世界 " + world.getName() + "，祝福 " + Bless.values().length + " 种，遗物 " + Relic.values().length + " 种，房间 " + Arena.ROOMS + " 间");
    }

    @Override
    public void onDisable() {
        closing = true;
        for (Run r : active()) {
            r.close();
            for (Member m : new ArrayList<>(r.members())) {
                try {
                    leave(m, End.QUIT);
                } catch (RuntimeException e) {
                    // 一个人出错不能连累队友
                    getLogger().log(Level.SEVERE, "关服结算出错：" + m.player.getName() + " 清到第 " + m.cleared + " 层", e);
                }
            }
        }
    }

    /** 试玩版的配置数值不能接着用：改名留底，换成新的。 */
    private void freshConfig() {
        File f = new File(getDataFolder(), "config.yml");
        if (f.exists() && !YamlConfiguration.loadConfiguration(f).contains("config-version")) {
            File old = new File(getDataFolder(), "config-old.yml");
            if (!old.exists() && f.renameTo(old)) {
                getLogger().info("旧配置已改名为 config-old.yml，换用新版配置");
            }
        }
        saveDefaultConfig();
        reloadConfig();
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
        w.setAutoSave(false);   // 房间由生成器现算，不用定时存盘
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

    Run run(Entity p) {
        return runs.get(p.getUniqueId());
    }

    /** 正在进行的局，每局一次。 */
    Set<Run> active() {
        return new LinkedHashSet<>(runs.values());
    }

    Parties parties() {
        return parties;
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
        return Math.round(Math.min(getConfig().getDouble("rewards.gold-max", 400),
                getConfig().getDouble("rewards.gold-base", 80) + getConfig().getDouble("rewards.gold-per-floor", 10) * i));
    }

    /** 从第 1 层打到第 n 层的全额碎片（没有侵蚀和天赋加成）。 */
    int shardsAt(int n) {
        int s = 0;
        for (int i = 1; i <= n; i++) {
            s += floorShards(i);
        }
        return s;
    }

    private int floorShards(int i) {
        return getConfig().getInt("shards.floor", 2) + i / 10 + (Run.isBoss(i) ? getConfig().getInt("shards.boss", 8) : 0);
    }

    void backfill(Player p) {
        int n = store.backfill(p.getUniqueId(), shardsAt(store.best(p.getUniqueId())));
        if (n > 0) {
            p.sendMessage(Text.c(Text.TAG + "按你以前的最高纪录补给你 &d" + n + " &f深渊碎片，可以去升天赋"));
        }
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

    /** 不能进塔的原因，能进返回 null。 */
    String cannotEnter(Player p) {
        if (runs.containsKey(p.getUniqueId())) {
            return "已经在塔里了";
        }
        if (p.isDead()) {
            return "还没复活";
        }
        return AbyssListener.recentPvp(p) ? "刚和玩家打过架，10 秒后再进" : null;
    }

    /** 从界面或指令出发：一个人直接进，有队伍先等大家准备。 */
    void depart(Player p, int floor, int heat) {
        heat = Math.clamp(heat, 0, Math.min(store.heat(p.getUniqueId()), getConfig().getInt("heat.max", 10)));
        if (floor > 1 && store.best(p.getUniqueId()) < floor + 4) {
            floor = 1;
        }
        if (parties.get(p) != null) {
            parties.askReady(p, floor, heat);
            return;
        }
        String why = cannotEnter(p);
        if (why != null) {
            p.sendMessage(Text.c(Text.TAG + "&c你" + why));
            return;
        }
        start(List.of(p), floor, heat, false);
    }

    Run start(List<Player> team, int floor, int heat, boolean test) {
        for (Player p : team) {
            String why = cannotEnter(p);
            if (why != null) {
                team.forEach(x -> x.sendMessage(Text.c(Text.TAG + "&c" + p.getName() + why)));
                return null;
            }
        }
        boolean[] used = new boolean[Math.max(1, getConfig().getInt("max-runs", 6))];
        for (Run r : active()) {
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
            team.forEach(p -> p.sendMessage(Text.c(Text.TAG + "塔里已经有 " + used.length + " 队人了，等一会儿再来")));
            return null;
        }
        Run r = new Run(this, team, slot, world, floor, heat, test);
        for (Player p : team) {
            backfill(p);
            runs.put(p.getUniqueId(), r);
            p.sendMessage(Text.c(Text.TAG + "祝你好运！看自己的祝福和遗物输入 &e/shenyuan&f，中途想走输入 &e/shenyuan likai"));
        }
        r.begin();
        return r;
    }

    /** 每人每局最多靠不死图腾站起来几次。 */
    int totemLimit() {
        return getConfig().getInt("totem-limit", 5);
    }

    /** 全队都倒了。 */
    void wipe(Run r) {
        for (Member m : new ArrayList<>(r.members())) {
            leave(m, End.DEATH);
        }
    }

    /** 一个人结束他的这一局：送回去、发奖、记纪录。 */
    void leave(Member m, End why) {
        Player p = m.player;
        UUID id = p.getUniqueId();
        Run r = m.run;
        if (runs.remove(id) == null) {
            return;
        }
        int cleared = m.cleared;
        int floor = r.floor();
        String blessText = m.blessText();
        String relicText = m.relicText();
        r.remove(m);
        sendBack(p);
        if ((why == End.DEATH || m.down) && !p.isDead()) {
            p.setHealth(p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
        }
        if (!r.members().isEmpty()) {
            r.sayAll("&7" + p.getName() + " 离开了深渊之塔");
            if (!closing && r.alive().isEmpty()) {
                wipe(r);
            }
        }
        long sec = (System.currentTimeMillis() - r.startedAt) / 1000;
        String log = p.getName() + (r.test ? " 测试局" : "") + " 结束（" + why + "）：第 " + r.startFloor + " 层起，清到第 " + cleared + " 层，"
                + r.team.size() + " 人，侵蚀 " + r.heat + "，用时 " + sec + " 秒，祝福 " + blessText.replaceAll("&.", "")
                + "，遗物 " + relicText.replaceAll("&.", "") + "，击杀 " + m.kills + "，每层秒数 " + r.times().trim();
        if (r.test) {
            getLogger().info(log);
            p.sendMessage(Text.c(Text.TAG + "测试局结束：到第 &d" + floor + " &f层。测试局不发奖、不记纪录"));
            return;
        }

        int today = store.todayBest(id);
        double gold = 0;
        double shards = 0;
        List<String> commands = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        double goldRatio = getConfig().getDouble("rewards.repeat-ratio", 0.15);
        double shardRatio = getConfig().getDouble("shards.repeat-ratio", 0.4);
        for (int i = r.startFloor; i <= cleared; i++) {
            boolean fresh = i > today;
            gold += floorGold(i) * (fresh ? 1 : goldRatio);
            shards += floorShards(i) * (fresh ? 1 : shardRatio);
            ConfigurationSection b = fresh && Run.isBoss(i) ? bossReward(i) : null;
            if (b != null) {
                texts.add("第 " + i + " 层 " + b.getString("text", ""));
                for (String c : b.getStringList("commands")) {
                    commands.add(c.replace("{player}", p.getName()));
                }
            }
        }
        shards *= 1 + r.heat * getConfig().getDouble("heat.shards", 0.15) + m.talent(Talent.SOUGUA) / 100.0;
        long pay = Math.round(gold);
        int got = (int) Math.round(shards);
        boolean any = cleared >= r.startFloor;
        int before = any ? store.record(p, cleared) : store.best(id);
        if (got > 0) {
            store.addShards(id, got);
        }
        if (any) {
            store.rank(r.team, cleared, r.heat);
        }
        if (pay > 0 && (closing || !pay(p, pay))) {
            store.addGold(id, pay);   // 关服时经济插件可能已经停了，下次进服再发
            if (!closing) {
                getLogger().warning("金币没发出去，下次进服再试：" + p.getName() + " " + pay);
            }
        }
        if (closing) {
            store.note(id, "上一局因为服务器重启提前结束，已经结算：清到第 &d" + Math.max(0, any ? cleared : 0) + " &f层，&6"
                    + Text.num(pay) + " 金币&f，&d" + got + " 深渊碎片");
        }
        if (!commands.isEmpty()) {
            if (why == End.QUIT) {
                store.addPending(id, commands);   // 人已经走了，下次进服再给
            } else {
                run(commands);
            }
        }
        boolean heatUp = cleared >= getConfig().getInt("heat.unlock-floor", 20) && r.heat == store.heat(id)
                && r.heat < getConfig().getInt("heat.max", 10);
        if (heatUp) {
            store.raiseHeat(id, r.heat + 1);
        }
        getLogger().info(log + "，金币 " + pay + "，碎片 " + got);
        if (why == End.QUIT) {
            return;
        }
        p.sendMessage(Text.c("&5&l━━━━━━ 深渊之塔 ━━━━━━"));
        p.sendMessage(Text.c(why == End.DEATH ? "&f你倒在了第 &c" + floor + " &f层" : "&f你在第 " + floor + " 层离开了"));
        p.sendMessage(Text.c("&f清到了第 &d" + Math.max(0, any ? cleared : 0) + " &f层"
                + (any && cleared > before ? " &a新纪录！" : " &7（最高 " + before + " 层）") + " &7· &f击杀 " + m.kills));
        p.sendMessage(Text.c("&f本局祝福：" + blessText));
        p.sendMessage(Text.c("&f本局遗物：" + relicText));
        p.sendMessage(Text.c("&f获得 &6" + Text.num(pay) + " 金币 &f和 &d" + got + " 深渊碎片 &7（共 " + Text.num(store.shards(id)) + "）"));
        for (String t : texts) {
            p.sendMessage(Text.c("&f首领奖励：&d" + t));
        }
        if (heatUp) {
            p.sendMessage(Text.c("&c解锁了侵蚀 " + (r.heat + 1) + "！&f怪更强，碎片更多，在塔的首页里选"));
        }
        p.sendMessage(Text.c("&e&n[再来一局]").clickEvent(ClickEvent.runCommand("/shenyuan start"))
                .append(Text.c("  &d&n[去升天赋]").clickEvent(ClickEvent.runCommand("/shenyuan tianfu"))));
        int bc = getConfig().getInt("broadcast-floor", 10);
        if (bc > 0 && any && cleared >= bc && cleared > before) {
            getServer().broadcast(Text.c(Text.TAG + "&e" + p.getName() + " &f爬到了第 &d" + cleared + " &f层，刷新了自己的纪录！"));
        }
    }

    // ---------- 每周结算 ----------

    private String place(String kind, int i, String key) {
        return "week." + kind + "." + (i + 1) + "." + key;
    }

    String weekText(String kind) {
        List<String> l = new ArrayList<>();
        for (int i = 0; getConfig().contains(place(kind, i, "gold")); i++) {
            l.add(Text.num(getConfig().getLong(place(kind, i, "gold"))));
        }
        return String.join(" / ", l) + " 金币，另有深渊碎片"
                + (kind.equals("solo") && !getConfig().getString("week.champion-title", "").isEmpty() ? "；第 1 名另得一周专属称号" : "");
    }

    private void settleWeek() {
        List<String> last = new ArrayList<>();
        List<Store.Entry> solo = store.board("solo");
        for (String kind : List.of("solo", "team")) {
            List<Store.Entry> l = store.board(kind);
            for (int i = 0; i < l.size() && getConfig().contains(place(kind, i, "gold")); i++) {
                Store.Entry e = l.get(i);
                long gold = getConfig().getLong(place(kind, i, "gold"));
                int shards = getConfig().getInt(place(kind, i, "shards"));
                for (String x : e.ids()) {
                    UUID id = UUID.fromString(x);
                    store.addShards(id, shards);
                    store.addGold(id, gold);
                }
                last.add((kind.equals("solo") ? "&6单人" : "&6组队") + "第 " + (i + 1) + "：&f" + e.who() + " &7· &d" + e.floor() + " 层");
            }
        }
        store.newWeek(last);
        champion(solo);
        getLogger().info("每周结算：" + String.join("；", last).replaceAll("&.", ""));
        if (!last.isEmpty()) {
            getServer().broadcast(Text.c(Text.TAG + "&e上周的爬塔榜出炉了！"));
            last.forEach(s -> getServer().broadcast(Text.c("  " + s)));
        }
        Bukkit.getOnlinePlayers().forEach(this::weekGold);
    }

    /** 单人榜第一拿称号，上一任的收回。上周没人爬就留给上一任。 */
    private void champion(List<Store.Entry> solo) {
        String title = getConfig().getString("week.champion-title", "");
        if (title.isEmpty() || solo.isEmpty() || !getServer().getPluginManager().isPluginEnabled("SG-Title")) {
            return;
        }
        String name = solo.getFirst().names().getFirst();
        String old = store.titleHolder();
        if (old.equals(name)) {
            return;
        }
        if (!old.isEmpty()) {
            getServer().dispatchCommand(getServer().getConsoleSender(), "sgtitle take " + old + " " + title);
        }
        getServer().dispatchCommand(getServer().getConsoleSender(), "sgtitle give " + name + " " + title);
        store.titleHolder(name);
    }

    private void weekGold(Player p) {
        long g = store.takeGold(p.getUniqueId());
        if (g <= 0) {
            return;
        }
        if (pay(p, g)) {
            p.sendMessage(Text.c(Text.TAG + "之前没领到的深渊之塔金币到账了：&6" + Text.num(g)));
        } else {
            store.addGold(p.getUniqueId(), g);
            getLogger().warning("补发金币没发出去：" + p.getName() + " " + g);
        }
    }

    private boolean pay(Player p, long amount) {
        return Bukkit.getPluginManager().getPlugin("Vault") != null && VaultHook.deposit(p, amount);
    }

    void run(List<String> commands) {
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
        if (!p.getWorld().equals(world)) {
            store.clearReturn(id);   // 没送成就留着，下次进服再送
        }
    }

    void onJoin(Player p) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || runs.containsKey(p.getUniqueId())) {
                return;
            }
            if (p.getWorld().equals(world) && (store.hasReturn(p.getUniqueId()) || !p.hasPermission("sg.abyss.admin"))) {
                sendBack(p);   // 上次崩服时人还在塔里
            } else if (store.hasReturn(p.getUniqueId())) {
                // 别的插件已经把人送走了，只差把塔里的冒险、旁观模式改回来
                if (p.getGameMode() == GameMode.ADVENTURE || p.getGameMode() == GameMode.SPECTATOR) {
                    p.setGameMode(store.returnMode(p.getUniqueId()));
                }
                store.clearReturn(p.getUniqueId());
            }
            String note = store.takeNote(p.getUniqueId());
            if (!note.isEmpty()) {
                p.sendMessage(Text.c(Text.TAG + note));
            }
            List<String> l = store.takePending(p.getUniqueId());
            if (!l.isEmpty()) {
                run(l);
                p.sendMessage(Text.c(Text.TAG + "上次离开时的首领奖励已经补给你了"));
            }
            weekGold(p);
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
        // /shenyuan suipian <玩家> <数量>：给碎片
        if (sub.equals("suipian") && admin) {
            Player t = a.length > 2 ? Bukkit.getPlayerExact(a[1]) : null;
            if (t == null || !a[2].matches("-?\\d{1,6}")) {
                s.sendMessage(Text.c(Text.TAG + "用法：/shenyuan suipian 玩家 数量"));
                return true;
            }
            store.addShards(t.getUniqueId(), Integer.parseInt(a[2]));
            s.sendMessage(Text.c(Text.TAG + t.getName() + " 现在有 " + store.shards(t.getUniqueId()) + " 碎片"));
            return true;
        }
        // /shenyuan test <玩家> <层> [祝福:级 | 遗物 | heat:级 ...]：从指定层开始，给服主试数值用
        if (sub.equals("test") && admin) {
            Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player x ? x : null;
            if (t == null || a.length < 3 || !a[2].matches("\\d{1,3}") || Integer.parseInt(a[2]) < 1) {
                s.sendMessage(Text.c(Text.TAG + "用法：/shenyuan test 玩家 层数 [祝福:级] [遗物] [heat:侵蚀]"
                        + "\n祝福 " + Arrays.toString(Bless.values()) + "\n遗物 " + Arrays.toString(Relic.values())));
                return true;
            }
            int heat = 0;
            for (int i = 3; i < a.length; i++) {
                heat = a[i].matches("heat:\\d{1,2}") ? Integer.parseInt(a[i].substring(5)) : heat;
            }
            Run r = start(List.of(t), Integer.parseInt(a[2]), heat, true);
            for (int i = 3; r != null && i < a.length; i++) {
                String[] kv = a[i].toUpperCase(Locale.ROOT).split(":");
                try {
                    if (Arrays.stream(Relic.values()).anyMatch(x -> x.name().equals(kv[0]))) {
                        r.leader().gain(Relic.valueOf(kv[0]));
                    } else if (!kv[0].equals("HEAT")) {
                        r.leader().grant(Bless.valueOf(kv[0]), kv.length > 1 ? Integer.parseInt(kv[1]) : 1);
                    }
                } catch (IllegalArgumentException e) {
                    s.sendMessage(Text.c(Text.TAG + "没有这个祝福或遗物：" + a[i]));
                }
            }
            return true;
        }
        if (!(s instanceof Player p)) {
            s.sendMessage("/shenyuan reload | test 玩家 层数 [祝福:级] [遗物] [heat:级] | suipian 玩家 数量");
            return true;
        }
        Run r = run(p);
        switch (sub) {
            case "start", "jinru" -> depart(p, 1, 0);
            case "likai", "leave" -> {
                if (r == null) {
                    p.sendMessage(Text.c(Text.TAG + "你不在塔里"));
                } else {
                    leave(r.member(p), End.LEAVE);
                }
            }
            case "yaoqing", "invite" -> {
                if (a.length < 2) {
                    p.sendMessage(Text.c(Text.TAG + "用法：/shenyuan yaoqing 玩家"));
                } else {
                    parties.invite(p, a[1]);
                }
            }
            case "jieshou", "accept" -> parties.accept(p);
            case "zhunbei", "ready" -> parties.ready(p);
            case "tui" -> parties.leave(p);
            case "dui", "team" -> open(p, r, () -> Menus.party(this, p));
            case "tianfu" -> open(p, r, () -> Menus.talents(this, p));
            case "bang", "top" -> open(p, r, () -> Menus.board(this, p));
            default -> Menus.home(this, p);
        }
        return true;
    }

    /** 塔里只看自己的状态和选择，别的界面出塔再开。 */
    private void open(Player p, Run r, Runnable menu) {
        if (r != null) {
            Menus.home(this, p);
        } else {
            backfill(p);
            menu.run();
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 1) {
            List<String> l = new ArrayList<>(List.of("start", "likai", "dui", "yaoqing", "tui", "tianfu", "bang"));
            if (s.hasPermission("sg.abyss.admin")) {
                l.addAll(List.of("test", "suipian", "reload"));
            }
            l.removeIf(x -> !x.startsWith(a[0].toLowerCase(Locale.ROOT)));
            return l;
        }
        return a.length == 2 && List.of("test", "yaoqing", "suipian").contains(a[0]) ? null : List.of();
    }
}
