package pw.mc1800.sg.quest;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.block.Biome;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 生存一区 SG-Quest：
 * 1. 生存任务树（quests.yml：章节 → 任务，按原版统计/进度/PAPI/地皮数判断，点击领奖）；
 * 2. 远征悬赏（Bounty，跟资源世界两周一期）；
 * 3. 每周地皮评选（BuildContest，走进地皮就能打分）；
 * 4. 每日钓鱼大赛（Fishing）；
 * 5. 每日委托、每周大单、全城委托（Daily，daily.yml）。
 */
public final class QuestPlugin extends JavaPlugin implements Listener {

    static final int[] INNER = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    /** 任务总览和章节界面里「一键领取」的格子。 */
    private static final int CLAIM_ALL = 49;

    final Map<String, Chapter> chapters = new LinkedHashMap<>();
    final Map<String, Quest> quests = new HashMap<>();
    private final Map<UUID, PData> cache = new HashMap<>();
    File dataDir;
    File stateFile;
    long legacyCutoff;
    YamlConfiguration state;
    Bounty bounty;
    Fishing fishing;
    BuildContest contest;
    Daily daily;
    Treasure treasure;
    Guide guide;

    /** 界面标记 */
    static final class Holder implements InventoryHolder {
        final String kind;
        final String arg;
        Inventory inv;
        final Map<Integer, String> slots = new HashMap<>();

        Holder(String kind, String arg) {
            this.kind = kind;
            this.arg = arg;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "quests.yml").exists()) {
            saveResource("quests.yml", false);
        }
        if (!new File(getDataFolder(), "daily.yml").exists() && getConfig().contains("daily", true) && getConfig().getBoolean("daily")) {
            saveResource("daily.yml", false);
        }
        if (!new File(getDataFolder(), "treasure.yml").exists() && getConfig().contains("treasure", true) && getConfig().getBoolean("treasure")) {
            saveResource("treasure.yml", false);
        }
        dataDir = new File(getDataFolder(), "data");
        stateFile = new File(getDataFolder(), "state.yml");
        state = SafeYaml.load(stateFile, getLogger());
        // 第一次装 1.0.5 的时间。在这之前做完 legacy-quests 的人，当年已经领过章节奖励。
        if (!state.contains("chapter-reward-cutoff")) {
            state.set("chapter-reward-cutoff", System.currentTimeMillis());
            saveState();
        }
        legacyCutoff = state.getLong("chapter-reward-cutoff");
        daily = new Daily(this);
        loadQuests();
        bounty = new Bounty(this);
        fishing = new Fishing(this);
        contest = new BuildContest(this);
        treasure = new Treasure(this);
        guide = new Guide(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(fishing, this);
        getServer().getPluginManager().registerEvents(contest, this);
        getServer().getPluginManager().registerEvents(daily, this);
        getServer().getPluginManager().registerEvents(treasure, this);
        for (Player p : Bukkit.getOnlinePlayers()) {
            data(p).worlds.add(p.getWorld().getName().toLowerCase(Locale.ROOT));
        }
        Bukkit.getScheduler().runTaskTimer(this, this::scan, 40L, 40L);
        Bukkit.getScheduler().runTaskTimer(this, this::saveAll, 20L * 300, 20L * 300);
        Bukkit.getScheduler().runTaskTimer(this, fishing::tick, 40L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, contest::tick, 20L * 30, 20L * 60);
        Bukkit.getScheduler().runTaskTimer(this, contest::watch, 20L * 5, 20L);
        Bukkit.getScheduler().runTaskTimer(this, treasure::tick, 60L, 10L);
        Bukkit.getScheduler().runTaskTimer(this, bounty::tick, 20L * 10, 20L * 60);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new Papi(this).register();
        }
        int n = 0;
        for (Chapter c : chapters.values()) {
            n += c.quests.size();
        }
        getLogger().info("任务 " + chapters.size() + " 章 " + n + " 个；远征悬赏 " + bounty.poolSize()
                + " 个题库；钓鱼大赛 " + (fishing.enabled() ? "开" : "关") + "；建筑评选 " + (contest.enabled() ? "开" : "关")
                + "；" + daily.summary() + "；" + treasure.summary());
    }

    @Override
    public void onDisable() {
        fishing.shutdown();
        treasure.shutdown();
        contest.save();
        saveAll();
        saveState();
    }

    // ------------------------------------------------------------------ 数据

    PData data(Player p) {
        return cache.computeIfAbsent(p.getUniqueId(), id -> PData.load(dataDir, id));
    }

    void saveAll() {
        for (PData d : cache.values()) {
            d.save(dataDir);
        }
        saveState();   // 全城委托的进度
        cache.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    void saveState() {
        try {
            SafeYaml.save(state, stateFile);
        } catch (IOException e) {
            getLogger().warning("state.yml 保存失败：" + e.getMessage());
        }
    }

    void loadQuests() {
        chapters.clear();
        quests.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "quests.yml"));
        ConfigurationSection root = y.getConfigurationSection("chapters");
        if (root == null) {
            getLogger().warning("quests.yml 没有 chapters");
            return;
        }
        for (String cid : root.getKeys(false)) {
            if (daily.replaces(cid)) {
                continue;
            }
            ConfigurationSection cs = root.getConfigurationSection(cid);
            Chapter c = new Chapter();
            c.id = cid;
            c.name = cs.getString("name", cid);
            c.icon = Text.mat(cs.getString("icon"), Material.BOOK);
            c.slot = cs.getInt("slot", 10);
            c.desc = cs.getStringList("desc");
            c.ordered = cs.getBoolean("ordered", true);
            c.requires = cs.getStringList("requires");
            c.requiresCount = cs.getInt("requires-count", 0);
            c.title = cs.getString("title", "");
            c.pane = cs.getString("pane");
            c.reward = new Reward(cs.getConfigurationSection("reward"));
            c.broadcast = cs.getString("broadcast");
            c.legacy = cs.getStringList("legacy-quests");
            double cd = cs.getDouble("cooldown-hours", 0);
            ConfigurationSection qs = cs.getConfigurationSection("quests");
            if (qs != null) {
                for (String qid : qs.getKeys(false)) {
                    ConfigurationSection s = qs.getConfigurationSection(qid);
                    Quest q = new Quest();
                    q.id = cid + "." + qid;
                    q.name = s.getString("name", qid);
                    q.icon = Text.mat(s.getString("icon"), Material.PAPER);
                    q.desc = s.getStringList("desc");
                    q.cooldownHours = s.getDouble("cooldown-hours", cd);
                    for (Map<?, ?> m : s.getMapList("conditions")) {
                        YamlConfiguration tmp = new YamlConfiguration();
                        for (Map.Entry<?, ?> e : m.entrySet()) {
                            tmp.set(String.valueOf(e.getKey()), e.getValue());
                        }
                        q.conds.add(new Cond(tmp));
                    }
                    q.reward = new Reward(s.getConfigurationSection("reward"));
                    q.chapter = c;
                    q.index = c.quests.size();
                    c.quests.add(q);
                    quests.put(q.id, q);
                }
            }
            chapters.put(cid, c);
        }
    }

    // ------------------------------------------------------------------ 外部

    void deposit(Player p, long amount) {
        depositOffline(p, amount);
    }

    void depositOffline(OfflinePlayer p, long amount) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault") || !VaultHook.deposit(p, amount)) {
            getLogger().warning("给 " + p.getName() + " 发 " + amount + " 金币失败（没有 Vault 经济）");
        }
    }

    String papiText(Player p, String placeholder) {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return "";
        }
        return PapiHook.set(p, placeholder).replaceAll("§.", "").trim();
    }

    long papiNumber(Player p, String placeholder) {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return 0;
        }
        String s = PapiHook.set(p, placeholder).replaceAll("§.", "").replace(",", "").trim();
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (Character.isDigit(ch) || (ch == '-' && b.isEmpty())) {
                b.append(ch);
            } else if (!b.isEmpty()) {
                break;
            }
        }
        try {
            return b.isEmpty() || b.toString().equals("-") ? 0 : Long.parseLong(b.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    int plotCount(Player p) {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlotSquared")) {
            return 0;
        }
        try {
            return PlotHook.count(p.getUniqueId());
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 给 SG-Yu 用：有人钓到一条鱼，比最大的大赛要用。 */
    public void fishCaught(Player p, String zone, String fish, double cm) {
        fishing.caught(p, zone, fish, cm);
    }

    /** 给 SG-Yu 用：今天的大赛比哪种水域，不比大小时是空串。 */
    public String fishZone() {
        return fishing.enabled() ? fishing.zone() : "";
    }

    static void broadcast(String s) {
        Bukkit.broadcast(Text.c(s));
    }

    // ------------------------------------------------------------------ 扫描：结构、最低高度、远征悬赏

    private void scan() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = data(p);
            Location l = p.getLocation();
            int y = l.getBlockY();
            if (y < d.lowestY) {
                d.lowestY = y;
                d.dirty = true;
            }
            Set<String> here = Structures.at(l);
            for (String k : here) {
                if (d.structures.add(k)) {
                    d.dirty = true;
                    tellReached(p, d, k);
                }
            }
            String biome = biomeAt(l);
            bounty.onScan(p, l, here, biome);
            daily.scan(p, l, here, biome);
            guide.tick(p);
        }
    }

    /** 刚走进一种没去过的结构：有任务因此做到了就提醒去领奖（奖励要自己点）。 */
    private void tellReached(Player p, PData d, String structure) {
        for (Quest q : quests.values()) {
            if (q.conds.stream().noneMatch(c -> c.type.equals("structure") && Structures.same(c.key, structure)) || status(q, d) != St.OPEN
                    || q.conds.stream().anyMatch(c -> !c.met(this, p, d))) {
                continue;
            }
            p.sendMessage(Text.c("&a✔ 任务「" + strip(q.name) + "」做到了！ &6&l[点我领奖]")
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/renwu"))
                    .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(Text.c("&f打开生存任务"))));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
        }
    }

    /** 上线时数一下有几个任务做到了还没领。 */
    private void tellWaiting(Player p) {
        PData d = data(p);
        int n = 0;
        for (Quest q : quests.values()) {
            if (!q.repeatable() && status(q, d) == St.OPEN && q.conds.stream().allMatch(c -> c.met(this, p, d))) {
                n++;
            }
        }
        if (n > 0) {
            p.sendMessage(Text.c("&a[生存任务] &f有 &e" + n + " &f个任务做到了，奖励还没领 &6&l[点我领奖]")
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/renwu")));
        }
    }

    static String biomeAt(Location l) {
        try {
            Biome b = l.getBlock().getBiome();
            NamespacedKey k = RegistryAccess.registryAccess().getRegistry(RegistryKey.BIOME).getKey(b);
            return k == null ? "" : k.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 玩家不在线时得的物品奖励，下次上线再发。 */
    void queueItems(UUID id, List<ItemStack> items) {
        List<Object> l = new ArrayList<>(state.getList("pending-items." + id, List.of()));
        l.addAll(items);
        state.set("pending-items." + id, l);
        saveState();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        String pendKey = "pending-items." + e.getPlayer().getUniqueId();
        if (!state.getList(pendKey, List.of()).isEmpty()) {
            Player p = e.getPlayer();
            Bukkit.getScheduler().runTaskLater(this, () -> {
                List<?> pend = state.getList(pendKey, List.of());
                if (!p.isOnline() || pend.isEmpty()) {
                    return;   // 刚进来就退了：东西留着，下次上线再发
                }
                state.set(pendKey, null);
                saveState();
                for (Object o : pend) {
                    if (o instanceof ItemStack it) {
                        for (ItemStack left : p.getInventory().addItem(it).values()) {
                            p.getWorld().dropItemNaturally(p.getLocation(), left);
                        }
                    }
                }
                p.sendMessage(Text.c("&a你不在线时得的活动奖励物品已经放进背包。"));
            }, 40L);
        }
        PData d = data(e.getPlayer());
        if (d.worlds.add(e.getPlayer().getWorld().getName().toLowerCase(Locale.ROOT))) {
            d.dirty = true;
        }
        newbieOnJoin(e.getPlayer(), d);
        guide.join(e.getPlayer());
        Player who = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (who.isOnline()) {
                tellWaiting(who);
                giveTitles(who, data(who));
                bounty.makeup(who);
            }
        }, 160L);
    }

    // ------------------------------------------------------------------ 新手引导

    /** 新手引导章节（config newbie.chapter），没配置返回 null。 */
    Chapter newbieChapter() {
        String id = getConfig().getString("newbie.chapter", "");
        return id.isEmpty() ? null : chapters.get(id);
    }

    void openNewbie(Player p) {
        Chapter c = newbieChapter();
        if (c == null) {
            openMain(p);
        } else {
            openChapter(p, c);
        }
    }

    private void newbieOnJoin(Player p, PData d) {
        Chapter c = newbieChapter();
        if (c == null || chapterDone(c, d)) {
            return;
        }
        boolean first = !d.seen;
        if (first) {
            d.seen = true;
            d.dirty = true;
        }
        long delay = getConfig().getLong("newbie.delay-ticks", 100);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) {
                return;
            }
            List<String> lines = getConfig().getStringList(first ? "newbie.welcome" : "newbie.remind");
            for (String l : lines) {
                p.sendMessage(Text.c(l.replace("{player}", p.getName())));
            }
            if (first && getConfig().getBoolean("newbie.open-on-first-join", true)) {
                openChapter(p, c);
            }
        }, delay);
    }

    /** 记录玩家用过的指令（type: command 条件用）。 */
    @EventHandler(ignoreCancelled = true)
    public void onCmd(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
        String m = e.getMessage();
        if (m.length() < 2) {
            return;
        }
        String[] a = m.substring(1).trim().split("\\s+", 3);
        String base = a[0].toLowerCase(Locale.ROOT);
        int colon = base.indexOf(':');
        if (colon >= 0) {
            base = base.substring(colon + 1);
        }
        PData d = data(e.getPlayer());
        if (d.commands.add(base)) {
            d.dirty = true;
        }
        if (a.length > 1) {
            String sub = base + " " + a[1].toLowerCase(Locale.ROOT);
            if (Cond.SUB_COMMANDS.contains(sub) && d.commands.add(sub)) {
                d.dirty = true;
            }
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        PData d = data(e.getPlayer());
        if (d.worlds.add(e.getPlayer().getWorld().getName().toLowerCase(Locale.ROOT))) {
            d.dirty = true;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        PData d = cache.remove(e.getPlayer().getUniqueId());
        if (d != null) {
            d.save(dataDir);
        }
        fishing.quit(e.getPlayer());
        guide.quit(e.getPlayer());
    }

    // ------------------------------------------------------------------ 任务状态

    enum St { DONE, COOLDOWN, OPEN, LOCKED }

    boolean chapterDone(Chapter c, PData d) {
        for (Quest q : c.quests) {
            if (!q.repeatable() && !d.done.containsKey(q.id)) {
                return false;
            }
        }
        return !c.quests.isEmpty();
    }

    /** 这一章的章节奖励领过没有：1.0.5 起记账；更早的按 legacy-quests 在升级前是否全做完判断。 */
    boolean chapterRewardClaimed(Chapter c, PData d) {
        if (d.chapterRewards.contains(c.id)) {
            return true;
        }
        if (c.legacy.isEmpty()) {
            return false;
        }
        for (String qid : c.legacy) {
            Long t = d.done.get(c.id + "." + qid);
            if (t == null || t >= legacyCutoff) {
                return false;
            }
        }
        return true;
    }

    /** 章节锁着就返回原因，否则 null。 */
    String chapterLock(Chapter c, PData d) {
        for (String r : c.requires) {
            Chapter rc = chapters.get(r);
            if (rc == null) {
                continue;
            }
            if (c.requiresCount <= 0) {
                if (!chapterDone(rc, d)) {
                    return "先完成「" + rc.name + "&7」";
                }
                continue;
            }
            int total = 0;
            int done = 0;
            for (Quest q : rc.quests) {
                if (!q.repeatable()) {
                    total++;
                    if (d.done.containsKey(q.id)) {
                        done++;
                    }
                }
            }
            int need = Math.min(total, c.requiresCount);
            if (done < need) {
                return "「" + rc.name + "&7」还需完成 &e" + (need - done) + " &7个（" + done + "/" + need + "）";
            }
        }
        return null;
    }

    St status(Quest q, PData d) {
        Long t = d.done.get(q.id);
        if (q.repeatable()) {
            if (t != null && System.currentTimeMillis() - t < (long) (q.cooldownHours * 3600_000L)) {
                return St.COOLDOWN;
            }
        } else if (t != null) {
            return St.DONE;
        }
        if (chapterLock(q.chapter, d) != null) {
            return St.LOCKED;
        }
        if (q.chapter.ordered && q.index > 0) {
            Quest prev = q.chapter.quests.get(q.index - 1);
            if (!prev.repeatable() && !d.done.containsKey(prev.id)) {
                return St.LOCKED;
            }
        }
        return St.OPEN;
    }

    // ------------------------------------------------------------------ 界面

    private static ItemStack pane(Material m) {
        return Text.icon(m, "&r", List.of(), false);
    }

    /** 一行的行标：两端的彩色玻璃板。 */
    record RowStyle(Material pane, String name, List<String> lore) {
    }

    /** gui.rows 的行标；不配置就用默认的 主线 / 支线 / 委托 / 活动 四行。 */
    Map<Integer, RowStyle> rowStyles() {
        Map<Integer, RowStyle> m = new TreeMap<>();
        ConfigurationSection rs = getConfig().getConfigurationSection("gui.rows");
        if (rs == null) {
            m.put(1, new RowStyle(Text.mat("LIGHT_BLUE_STAINED_GLASS_PANE", Material.GRAY_STAINED_GLASS_PANE),
                    "&b&l主线", List.of("&f安家落户 → 圣光守护者", "&f按顺序做，做完一部分就解锁下一章")));
            m.put(2, new RowStyle(Text.mat("YELLOW_STAINED_GLASS_PANE", Material.GRAY_STAINED_GLASS_PANE),
                    "&e&l支线", List.of("&f探险、种田、猎魔、技能、名声", "&f不分先后，想做哪个做哪个")));
            m.put(3, new RowStyle(Text.mat("LIME_STAINED_GLASS_PANE", Material.GRAY_STAINED_GLASS_PANE),
                    "&a&l委托", List.of("&f每天、每周都能重新接", "&f交物品换金币")));
            m.put(4, new RowStyle(Text.mat("ORANGE_STAINED_GLASS_PANE", Material.GRAY_STAINED_GLASS_PANE),
                    "&6&l活动", List.of("&f远征悬赏、建筑评选、钓鱼大赛")));
            return m;
        }
        for (String k : rs.getKeys(false)) {
            int r;
            try {
                r = Integer.parseInt(k.trim());
            } catch (NumberFormatException ex) {
                continue;
            }
            if (r < 0 || r > 5) {
                continue;
            }
            m.put(r, new RowStyle(Text.mat(rs.getString(k + ".pane"), Material.GRAY_STAINED_GLASS_PANE),
                    rs.getString(k + ".name", "&r"), rs.getStringList(k + ".lore")));
        }
        return m;
    }

    Material filler() {
        return Text.mat(getConfig().getString("gui.filler", "GRAY_STAINED_GLASS_PANE"), Material.GRAY_STAINED_GLASS_PANE);
    }

    /** 中间 4 行（行标之间）空格用什么；默认 AIR = 留空。 */
    Material innerFiller() {
        String v = getConfig().getString("gui.inner-filler", "AIR");
        if (v == null || v.isBlank() || v.equalsIgnoreCase("AIR") || v.equalsIgnoreCase("NONE")) {
            return null;
        }
        return Text.mat(v, Material.GRAY_STAINED_GLASS_PANE);
    }

    /** 铺底：上下两行用 gui.filler，中间 4 行用 gui.inner-filler（AIR 就不放）。 */
    private void fillBack(Inventory inv) {
        Material fill = filler();
        Material inner = innerFiller();
        for (int i = 0; i < 54; i++) {
            boolean mid = i >= 9 && i < 45;
            if (!mid) {
                inv.setItem(i, pane(fill));
            } else if (inner != null) {
                inv.setItem(i, pane(inner));
            }
        }
    }

    /** 章节界面两侧的颜色：章节自己的 pane，没有就跟主界面它所在那一行一样。 */
    Material chapterPane(Chapter c, Map<Integer, RowStyle> rows) {
        if (c.pane != null && !c.pane.isBlank()) {
            return Text.mat(c.pane, Material.GRAY_STAINED_GLASS_PANE);
        }
        RowStyle rs = rows.get(c.slot / 9);
        return rs != null ? rs.pane() : Text.mat("LIGHT_BLUE_STAINED_GLASS_PANE", Material.GRAY_STAINED_GLASS_PANE);
    }

    private void bottomBar(Inventory inv, Holder h, String backName, String backAct) {
        inv.setItem(45, Text.icon(Material.ARROW, backName, List.of(), false));
        h.slots.put(45, backAct);
        inv.setItem(53, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(53, "close");
    }

    void openMain(Player p) {
        PData d = data(p);
        Holder h = new Holder("main", "");
        Inventory inv = Bukkit.createInventory(h, 54, Text.c(getConfig().getString("gui.title", "&8圣光之城 · 生存任务")));
        h.inv = inv;
        Map<Integer, RowStyle> rows = rowStyles();
        fillBack(inv);
        for (Map.Entry<Integer, RowStyle> e : rows.entrySet()) {
            RowStyle rs = e.getValue();
            ItemStack label = Text.icon(rs.pane(), rs.name(), rs.lore(), false);
            inv.setItem(e.getKey() * 9, label);
            inv.setItem(e.getKey() * 9 + 8, label);
        }
        int total = 0, fin = 0, todayLeft = 0;
        Map<Integer, int[]> byRow = new TreeMap<>();
        for (Chapter c : chapters.values()) {
            int n = 0, done = 0;
            for (Quest q : c.quests) {
                if (q.repeatable()) {
                    continue;
                }
                n++;
                if (d.done.containsKey(q.id)) {
                    done++;
                }
            }
            total += n;
            fin += done;
            if (n > 0) {
                int[] t = byRow.computeIfAbsent(c.slot / 9, k -> new int[2]);
                t[0] += done;
                t[1] += n;
            }
            List<String> lore = new ArrayList<>(c.desc);
            lore.add("");
            String lock = chapterLock(c, d);
            if (n > 0) {
                lore.add("&f进度：" + (done == n ? "&a" : "&e") + done + "&7/" + n + " " + bar(done, n));
            } else {
                int ready = 0;
                for (Quest q : c.quests) {
                    if (status(q, d) == St.OPEN) {
                        ready++;
                    }
                }
                if (lock == null) {
                    todayLeft += ready;
                }
                lore.add("&f现在能接：&e" + ready + "&7/" + c.quests.size());
            }
            if (lock != null) {
                lore.add("&c✖ 未解锁：" + lock);
            } else if (n > 0 && done == n) {
                lore.add("&a✔ 本章已完成 &7· 点击查看");
            } else {
                lore.add("&e▶ 点击打开");
            }
            inv.setItem(c.slot, Text.icon(lock != null ? Material.GRAY_DYE : c.icon, lock != null ? "&7" + strip(c.name) : c.name,
                    lore, n > 0 && done == n));
            h.slots.put(c.slot, "ch:" + c.id);
        }
        if (daily.enabled()) {
            daily.mainIcons(p, inv, h.slots);
            todayLeft += daily.open(p, Daily.DAY) + daily.open(p, Daily.WEEK);
        }
        // 左上：我的进度
        List<String> me = new ArrayList<>();
        me.add("");
        for (Map.Entry<Integer, int[]> e : byRow.entrySet()) {
            RowStyle rs = rows.get(e.getKey());
            String label = rs != null ? rs.name() : "&f任务";
            int[] t = e.getValue();
            me.add(label + "&r&f：" + (t[0] == t[1] ? "&a" : "&e") + t[0] + "&7/" + t[1] + " " + bar(t[0], t[1]));
        }
        me.add("&f委托还没做：&e" + todayLeft + " &f个");
        me.add("");
        me.add("&f总进度：&a" + fin + "&7/" + total);
        inv.setItem(0, Text.icon(Text.mat(getConfig().getString("gui.progress-icon", "EXPERIENCE_BOTTLE"), Material.PAPER),
                "&e&l我的进度", me, false));
        // 正中：标题书
        List<String> head = new ArrayList<>(getConfig().getStringList("gui.header-lore"));
        if (head.isEmpty()) {
            head.add("&f安家落户 → 深入地下 → 下界远征 → 终末之地 → 圣光守护者");
        }
        head.add("");
        head.add("&f总进度：&a" + fin + "&7/" + total);
        inv.setItem(4, Text.icon(Material.WRITABLE_BOOK, getConfig().getString("gui.header-name", "&e&l生存任务"), head, false));
        // 右上：怎么玩
        List<String> help = new ArrayList<>(getConfig().getStringList("gui.help-lore"));
        if (help.isEmpty()) {
            help.add("&f点开一章，做到要求就能点任务领奖");
            help.add("&f主线按顺序做，做完一部分解锁下一章");
            help.add("&f整章做完另有章节奖励和纪念徽章");
            help.add("&f只有委托会收走物品，其他任务不收");
        }
        inv.setItem(8, Text.icon(Text.mat(getConfig().getString("gui.help-icon", "KNOWLEDGE_BOOK"), Material.BOOK),
                "&b&l怎么做任务", help, false));
        int[] act = treasure.enabled() ? new int[]{37, 39, 41, 43} : new int[]{38, 40, 42, 43};
        if (bounty.enabled()) {
            inv.setItem(act[0], bounty.icon(p));
            h.slots.put(act[0], "bounty");
        }
        if (contest.enabled()) {
            inv.setItem(act[1], contest.icon(p));
            h.slots.put(act[1], "contest");
        }
        if (fishing.enabled()) {
            inv.setItem(act[2], fishing.icon(p));
            h.slots.put(act[2], "fishing");
        }
        if (treasure.enabled()) {
            inv.setItem(act[3], treasure.icon(p));
            h.slots.put(act[3], "treasure");
        }
        links(inv, h);
        claimAllButton(p, inv, h);
        bottomBar(inv, h, "&f&l返回主菜单", "menu");
        p.openInventory(inv);
    }

    /** 10 格进度条。 */
    static String bar(int done, int n) {
        int k = n <= 0 ? 0 : Math.min(10, done * 10 / n);
        return "&a" + "■".repeat(k) + "&8" + "■".repeat(10 - k);
    }

    void openChapter(Player p, Chapter c) {
        PData d = data(p);
        Holder h = new Holder("chapter", c.id);
        Inventory inv = Bukkit.createInventory(h, 54, Text.c("&8生存任务 · " + strip(c.name)));
        h.inv = inv;
        Map<Integer, RowStyle> rows = rowStyles();
        Material side = chapterPane(c, rows);
        fillBack(inv);
        for (int r = 1; r <= 4; r++) {
            inv.setItem(r * 9, pane(side));
            inv.setItem(r * 9 + 8, pane(side));
        }
        Material lockedIcon = Text.mat(getConfig().getString("gui.locked-icon", "GRAY_DYE"), Material.GRAY_DYE);
        for (Quest q : c.quests) {
            if (q.index >= INNER.length) {
                break;
            }
            int slot = INNER[q.index];
            St st = status(q, d);
            List<Component> lore = new ArrayList<>();
            for (String s : q.desc) {
                lore.add(Text.c(s));
            }
            if (st == St.LOCKED) {
                lore.add(Text.c(""));
                String lock = chapterLock(c, d);
                lore.add(Text.c("&c✖ 未解锁：" + (lock != null ? lock : "先完成上一个任务")));
                inv.setItem(slot, Text.iconC(lockedIcon, "&8" + strip(q.name), lore, false));
                continue;
            }
            lore.add(Text.c(""));
            if (st != St.DONE) {
                lore.add(Text.c("&f要求："));
                for (Cond cd : q.conds) {
                    lore.add(Text.c(" " + cd.line(this, p, d)));
                }
            }
            if (!q.reward.lines.isEmpty()) {
                lore.add(Text.c("&f奖励："));
                lore.addAll(q.reward.lines);
            }
            lore.add(Text.c(""));
            switch (st) {
                case DONE -> lore.add(Text.c("&a✔ 已完成"));
                case COOLDOWN -> lore.add(Text.c("&7已完成，" + Text.dur((long) (q.cooldownHours * 3600_000L)
                        - (System.currentTimeMillis() - d.done.get(q.id))) + " 后可以再做"));
                default -> {
                    boolean ok = true;
                    for (Cond cd : q.conds) {
                        ok &= cd.met(this, p, d);
                    }
                    lore.add(Text.c(ok ? "&a&l点击领取奖励！" : "&e还没做到，加油"));
                    if (q.conds.stream().anyMatch(x -> x.take)) {
                        lore.add(Text.c("&7（领取时会收走上面要求的物品）"));
                    }
                }
            }
            String nm = (st == St.DONE ? "&a✔ " : st == St.COOLDOWN ? "&7" : "&e") + strip(q.name);
            inv.setItem(slot, Text.iconC(q.icon, nm, lore, st == St.DONE));
            h.slots.put(slot, "q:" + q.id);
        }
        // 左上：本章进度和下一章
        int n = 0, done = 0;
        for (Quest q : c.quests) {
            if (!q.repeatable()) {
                n++;
                if (d.done.containsKey(q.id)) {
                    done++;
                }
            }
        }
        List<String> prog = new ArrayList<>();
        prog.add("");
        if (n > 0) {
            prog.add("&f进度：" + (done == n ? "&a" : "&e") + done + "&7/" + n + " " + bar(done, n));
        } else {
            prog.add("&f可重复的委托，冷却好了就能再接");
        }
        for (Chapter nx : chapters.values()) {
            if (nx == c || !nx.requires.contains(c.id) || n == 0) {
                continue;
            }
            int need = nx.requiresCount <= 0 ? n : Math.min(n, nx.requiresCount);
            prog.add(done >= need ? "&a✔ 已解锁「" + strip(nx.name) + "」"
                    : "&f再完成 &e" + (need - done) + " &f个解锁「" + strip(nx.name) + "」");
        }
        inv.setItem(0, Text.icon(Material.BOOK, "&e&l本章进度", prog, n > 0 && done == n));
        // 正中：章节奖励
        if (!c.reward.lines.isEmpty()) {
            List<Component> lore = new ArrayList<>();
            lore.add(Text.c("&f做完本章全部任务额外奖励："));
            lore.addAll(c.reward.lines);
            boolean claimable = false;
            if (n > 0) {
                lore.add(Text.c(""));
                lore.add(Text.c("&f本章进度：" + (done == n ? "&a" : "&e") + done + "&7/" + n + " " + bar(done, n)));
                if (done < n) {
                    lore.add(Text.c("&7还差 &e" + (n - done) + " &7个任务"));
                } else if (chapterRewardClaimed(c, d)) {
                    lore.add(Text.c("&a✔ 已领取"));
                } else {
                    lore.add(Text.c("&a&l点击领取章节奖励！"));
                    claimable = true;
                }
            }
            inv.setItem(4, Text.iconC(Material.CHEST, "&6&l章节奖励", lore, claimable));
            h.slots.put(4, "cr:" + c.id);
        }
        // 右上：章节说明
        inv.setItem(8, Text.icon(c.icon, c.name, c.desc, false));
        claimAllButton(p, inv, h);
        bottomBar(inv, h, "&f&l返回任务总览", "main");
        p.openInventory(inv);
    }

    static String strip(String s) {
        return s.replaceAll("&[0-9a-fk-or]", "");
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) {
            return;
        }
        String act = h.slots.get(e.getRawSlot());
        if (act == null) {
            return;
        }
        if (act.equals("close")) {
            p.closeInventory();
        } else if (act.equals("menu")) {
            p.closeInventory();
            if (hasTaskMenu()) {
                openTaskMenu(p);
            } else {
                p.performCommand(getConfig().getString("menu-command", "caidan"));
            }
        } else if (act.equals("main")) {
            openMain(p);
        } else if (act.startsWith("link:")) {
            clickLink(p, act.substring(5), e.isRightClick());
        } else if (act.equals("all")) {
            claimAll(p);
            Chapter c = h.kind.equals("chapter") ? chapters.get(h.arg) : null;
            if (c != null) {
                openChapter(p, c);
            } else {
                openMain(p);
            }
        } else if (act.startsWith("ch:")) {
            Chapter c = chapters.get(act.substring(3));
            if (c != null) {
                String lock = chapterLock(c, data(p));
                if (lock != null) {
                    p.sendMessage(Text.c("&c这一章还没解锁：" + lock));
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
                } else {
                    openChapter(p, c);
                }
            }
        } else if (act.startsWith("cr:")) {
            Chapter c = chapters.get(act.substring(3));
            if (c != null) {
                claimChapter(p, c);
                openChapter(p, c);
            }
        } else if (act.startsWith("q:")) {
            Quest q = quests.get(act.substring(2));
            if (q != null) {
                claim(p, q);
                openChapter(p, q.chapter);
            }
        } else if (act.equals("daily") || act.equals("weekly")) {
            daily.show(p, act);
        } else if (h.kind.equals("daily") || h.kind.equals("weekly")) {
            daily.click(p, h.kind, act, e.isRightClick());
        } else if (act.equals("bounty")) {
            bounty.open(p);
        } else if (act.equals("contest")) {
            contest.open(p);
        } else if (act.equals("fishing")) {
            fishing.open(p);
        } else if (act.equals("treasure")) {
            treasure.open(p);
        } else if (h.kind.equals("treasure")) {
            treasure.click(p, act);
        } else if (h.kind.equals("bounty")) {
            bounty.click(p, act);
        } else if (h.kind.equals("contest")) {
            contest.click(p, act);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }

    /** 任务总览里别的插件的入口（gui.links）：左键、右键各执行一条玩家指令。 */
    private void links(Inventory inv, Holder h) {
        ConfigurationSection ls = getConfig().getConfigurationSection("gui.links");
        if (ls == null) {
            return;
        }
        for (String k : ls.getKeys(false)) {
            int slot = ls.getInt(k + ".slot", -1);
            if (slot < 0 || slot > 53 || h.slots.containsKey(slot)) {
                getLogger().warning("gui.links." + k + " 的格子 " + slot + " 不能用");
                continue;
            }
            inv.setItem(slot, Text.icon(Text.mat(ls.getString(k + ".icon"), Material.COMPASS), ls.getString(k + ".name", k),
                    ls.getStringList(k + ".lore"), false));
            h.slots.put(slot, "link:" + k);
        }
    }

    private void clickLink(Player p, String id, boolean right) {
        String left = getConfig().getString("gui.links." + id + ".command", "");
        String cmd = right ? getConfig().getString("gui.links." + id + ".right-command", left) : left;
        if (!cmd.isBlank()) {
            p.closeInventory();
            p.performCommand(cmd);
        }
    }

    /** 做到了、领奖也不收物品的任务：可以一键领。 */
    private boolean ready(Player p, Quest q, PData d) {
        return status(q, d) == St.OPEN && q.conds.stream().allMatch(c -> !c.take && c.met(this, p, d));
    }

    private void claimAllButton(Player p, Inventory inv, Holder h) {
        PData d = data(p);
        int n = (int) quests.values().stream().filter(q -> ready(p, q, d)).count();
        n += (int) chapters.values().stream().filter(c -> chapterReady(c, d)).count();
        if (daily.enabled()) {
            n += daily.claimable(p);
        }
        List<String> lore = new ArrayList<>();
        lore.add(n > 0 ? "&f现在有 &e" + n + " &f份奖励能领" : "&7现在没有能领的奖励");
        lore.add("&f任务、章节奖励、委托一起领");
        lore.add("&7要交物品的委托不会自动交，请自己点");
        if (n > 0) {
            lore.add("");
            lore.add("&a&l点击全部领取");
        }
        inv.setItem(CLAIM_ALL, Text.icon(n > 0 ? Material.CHEST_MINECART : Material.MINECART, n > 0 ? "&6&l一键领取" : "&7一键领取", lore, n > 0));
        h.slots.put(CLAIM_ALL, "all");
    }

    /** 整章做完、章节奖励还没领。 */
    private boolean chapterReady(Chapter c, PData d) {
        return !c.reward.lines.isEmpty() && chapterDone(c, d) && !chapterRewardClaimed(c, d);
    }

    /** 一份奖励最多几样东西，空格不够 3 个就不再往下领，免得掉在地上。 */
    static boolean bagFull(Player p) {
        int free = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it == null || it.isEmpty()) {
                free++;
            }
        }
        return free < 3;
    }

    /** 一键领取。按顺序的章节领完一个会解锁下一个，所以一直领到没有为止。 */
    void claimAll(Player p) {
        PData d = data(p);
        int n = 0;
        boolean more = true;
        while (more && !bagFull(p)) {
            more = false;
            for (Quest q : List.copyOf(quests.values())) {
                if (!bagFull(p) && ready(p, q, d)) {
                    claim(p, q);
                    n++;
                    more = true;
                }
            }
            for (Chapter c : List.copyOf(chapters.values())) {
                if (!bagFull(p) && chapterReady(c, d)) {
                    claimChapter(p, c);
                    n++;
                    more = true;
                }
            }
        }
        if (daily.enabled()) {
            n += daily.claimAll(p);
        }
        if (bagFull(p)) {
            p.sendMessage(Text.c("&e背包空格不到 3 个，没领完的奖励还留着，清一清再点"));
        }
        if (n > 0) {
            p.sendMessage(Text.c("&a✔ 一共领了 &e" + n + " &a份奖励"));
        } else if (!bagFull(p)) {
            p.sendMessage(Text.c("&7现在没有能领的奖励"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
        }
    }

    void claim(Player p, Quest q) {
        PData d = data(p);
        St st = status(q, d);
        if (st != St.OPEN) {
            return;
        }
        for (Cond c : q.conds) {
            if (!c.met(this, p, d)) {
                p.sendMessage(Text.c("&e还没做到：&f" + strip(c.text)));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
                return;
            }
        }
        for (Cond c : q.conds) {
            if (c.take && c.type.equals("item")) {
                c.take(p);
            }
        }
        d.done.put(q.id, System.currentTimeMillis());
        d.dirty = true;
        q.reward.give(this, p);
        p.sendMessage(Text.c("&a✔ 完成任务「" + q.name + "&a」！"));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        if (!q.repeatable() && chapterDone(q.chapter, d) && !chapterRewardClaimed(q.chapter, d)) {
            giveChapterReward(p, q.chapter, d);
        }
        guide.claimed(p, q);
        d.save(dataDir);
    }

    /** 点章节奖励箱子：整章做完、还没领过才发。 */
    void claimChapter(Player p, Chapter c) {
        PData d = data(p);
        int n = 0, done = 0;
        for (Quest q : c.quests) {
            if (!q.repeatable()) {
                n++;
                if (d.done.containsKey(q.id)) {
                    done++;
                }
            }
        }
        if (n == 0 || c.reward.lines.isEmpty()) {
            return;
        }
        if (done < n) {
            p.sendMessage(Text.c("&e本章还差 &f" + (n - done) + " &e个任务没做完"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
            return;
        }
        if (chapterRewardClaimed(c, d)) {
            p.sendMessage(Text.c("&7本章奖励已经领过了"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f);
            return;
        }
        giveChapterReward(p, c, d);
        d.save(dataDir);
    }

    /** 领过章节奖励、还没给称号的，补上（新领的和老玩家都走这里）。 */
    private void giveTitles(Player p, PData d) {
        if (!Bukkit.getPluginManager().isPluginEnabled("SG-Title")) {
            return;
        }
        for (Chapter c : chapters.values()) {
            if (!c.title.isBlank() && chapterRewardClaimed(c, d) && d.titles.add(c.title)) {
                d.dirty = true;
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "sgtitle give " + p.getName() + " " + c.title);
            }
        }
    }

    private void giveChapterReward(Player p, Chapter c, PData d) {
        d.chapterRewards.add(c.id);
        d.dirty = true;
        c.reward.give(this, p);
        giveTitles(p, d);
        p.sendMessage(Text.c("&6✔ 领取「" + strip(c.name) + "」章节奖励！"));
        if (c.broadcast != null) {
            broadcast(c.broadcast.replace("{player}", p.getName()));
        }
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
    }

    // ------------------------------------------------------------------ 指令

    /** 没有任务树、但配了任务小菜单（task-menu）的区，比如空岛。 */
    boolean hasTaskMenu() {
        return chapters.isEmpty() && !getConfig().getString("task-menu", "").isBlank();
    }

    /** task-menu 由控制台执行：zMenu 打开菜单的指令玩家没有权限。 */
    private void openTaskMenu(Player p) {
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), getConfig().getString("task-menu", "").replace("%player%", p.getName()));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName();
        if (!name.equals("sgquest")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("只能在游戏里用");
                return true;
            }
            boolean on = switch (name) {
                case "yuanzheng" -> bounty.enabled();
                case "pingxuan" -> contest.enabled();
                case "diaoyu" -> fishing.enabled();
                case "weituo" -> daily.enabled();
                case "cangbaotu" -> treasure.enabled();
                default -> !chapters.isEmpty();
            };
            if (name.equals("renwu") && hasTaskMenu()) {
                openTaskMenu(p);
                return true;
            }
            if (!on) {
                p.sendMessage(Text.c("&e本区没有这个玩法"));
                return true;
            }
            switch (name) {
                case "yuanzheng" -> bounty.open(p);
                case "pingxuan" -> contest.command(p, args);
                case "diaoyu" -> fishing.open(p);
                case "weituo" -> daily.show(p, args.length > 0 && args[0].equals("zhou") ? Daily.WEEK : Daily.DAY);
                case "cangbaotu" -> treasure.open(p);
                case "xinshou" -> openNewbie(p);
                default -> openMain(p);
            }
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("/sgquest reload | check <玩家> | daily [玩家] [daily|weekly] [委托id] | fish start [分钟] | fish stop | contest settle | contest preview | treasure piece|map <玩家> | bounty info | reset <玩家> [任务id]");
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                reloadConfig();
                daily.reload();
                treasure.reload();
                loadQuests();
                bounty.reload();
                fishing.reload();
                contest.reload();
                sender.sendMessage("SG-Quest 已重载：" + chapters.size() + " 章，" + quests.size() + " 个任务");
            }
            case "fish" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("stop")) {
                    fishing.forceStop();
                    sender.sendMessage("钓鱼大赛已结束并结算");
                } else {
                    int min = args.length > 2 ? Integer.parseInt(args[2]) : 5;
                    fishing.forceStart(min);
                    sender.sendMessage("钓鱼大赛已手动开始，" + min + " 分钟");
                }
            }
            case "contest" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("settle")) {
                    sender.sendMessage(contest.settle(true));
                } else {
                    sender.sendMessage(contest.preview());
                }
            }
            case "daily" -> {
                Player t = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                sender.sendMessage(t != null && args.length > 2
                        ? daily.force(t, args[2].equals(Daily.WEEK) ? Daily.WEEK : Daily.DAY, args.length > 3 ? args[3] : null) : daily.info(t));
            }
            case "treasure" -> sender.sendMessage(treasure.admin(args));
            case "bounty" -> sender.sendMessage(bounty.info());
            case "check" -> {
                Player t = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (t == null) {
                    sender.sendMessage("/sgquest check <在线玩家>");
                    return true;
                }
                PData d = data(t);
                StringBuilder b = new StringBuilder(t.getName() + " 去过世界 " + d.worlds + " 结构 " + d.structures + " 最低 y " + d.lowestY
                        + " 床/锚 " + (t.getPotentialRespawnLocation() == null ? "无" : t.getPotentialRespawnLocation().getWorld().getName()));
                for (Chapter c : chapters.values()) {
                    if (!c.reward.lines.isEmpty()) {
                        long n = c.quests.stream().filter(q -> !q.repeatable()).count();
                        long done = c.quests.stream().filter(q -> !q.repeatable() && d.done.containsKey(q.id)).count();
                        String rs = d.chapterRewards.contains(c.id) ? "已领"
                                : chapterRewardClaimed(c, d) ? "算作已领（升级前做完老任务）" : "未领";
                        b.append("\n[").append(c.id).append("] ").append(done).append("/").append(n).append(" 章节奖励 ").append(rs);
                    }
                    for (Quest q : c.quests) {
                        St st = status(q, d);
                        if (st == St.OPEN) {
                            b.append("\n").append(q.id).append(": ");
                            for (Cond cd : q.conds) {
                                b.append(strip(cd.line(this, t, d))).append("  ");
                            }
                        }
                    }
                }
                sender.sendMessage(b.toString());
            }
            case "reset" -> {
                if (args.length < 2) {
                    return false;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) {
                    sender.sendMessage("玩家不在线");
                    return true;
                }
                PData d = data(t);
                if (args.length > 2) {
                    d.done.remove(args[2]);
                } else {
                    d.done.clear();
                    d.chapterRewards.clear();
                }
                d.dirty = true;
                d.save(dataDir);
                sender.sendMessage("已重置 " + t.getName() + (args.length > 2 ? " 的 " + args[2] : " 的全部任务"));
            }
            default -> sender.sendMessage("未知子命令");
        }
        return true;
    }
}
