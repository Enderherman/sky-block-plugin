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
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.Structure;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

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
import java.util.UUID;

/**
 * 生存一区 SG-Quest：
 * 1. 生存任务树（quests.yml：章节 → 任务，按原版统计/进度/PAPI/地皮数判断，点击领奖）；
 * 2. 远征悬赏（Bounty，跟资源世界两周一期）；
 * 3. 每周地皮建筑评选（BuildContest，PlotSquared 评分）；
 * 4. 每日钓鱼大赛（Fishing）。
 */
public final class QuestPlugin extends JavaPlugin implements Listener {

    static final int[] INNER = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    final Map<String, Chapter> chapters = new LinkedHashMap<>();
    final Map<String, Quest> quests = new HashMap<>();
    private final Map<UUID, PData> cache = new HashMap<>();
    File dataDir;
    File stateFile;
    YamlConfiguration state;
    Bounty bounty;
    Fishing fishing;
    BuildContest contest;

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
        dataDir = new File(getDataFolder(), "data");
        stateFile = new File(getDataFolder(), "state.yml");
        state = YamlConfiguration.loadConfiguration(stateFile);
        loadQuests();
        bounty = new Bounty(this);
        fishing = new Fishing(this);
        contest = new BuildContest(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(fishing, this);
        for (Player p : Bukkit.getOnlinePlayers()) {
            data(p).worlds.add(p.getWorld().getName().toLowerCase(Locale.ROOT));
        }
        Bukkit.getScheduler().runTaskTimer(this, this::scan, 40L, 40L);
        Bukkit.getScheduler().runTaskTimer(this, this::saveAll, 20L * 300, 20L * 300);
        Bukkit.getScheduler().runTaskTimer(this, fishing::tick, 40L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, contest::tick, 20L * 30, 20L * 60);
        Bukkit.getScheduler().runTaskTimer(this, bounty::tick, 20L * 10, 20L * 60);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new Papi(this).register();
        }
        int n = 0;
        for (Chapter c : chapters.values()) {
            n += c.quests.size();
        }
        getLogger().info("任务 " + chapters.size() + " 章 " + n + " 个；远征悬赏 " + bounty.poolSize()
                + " 个题库；钓鱼大赛 " + (fishing.enabled() ? "开" : "关") + "；建筑评选 " + (contest.enabled() ? "开" : "关"));
    }

    @Override
    public void onDisable() {
        fishing.shutdown();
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
        cache.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    void saveState() {
        try {
            state.save(stateFile);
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
            ConfigurationSection cs = root.getConfigurationSection(cid);
            Chapter c = new Chapter();
            c.id = cid;
            c.name = cs.getString("name", cid);
            c.icon = Text.mat(cs.getString("icon"), Material.BOOK);
            c.slot = cs.getInt("slot", 10);
            c.desc = cs.getStringList("desc");
            c.ordered = cs.getBoolean("ordered", true);
            c.requires = cs.getStringList("requires");
            c.reward = new Reward(cs.getConfigurationSection("reward"));
            c.broadcast = cs.getString("broadcast");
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
            Set<String> here = structuresAt(l);
            for (String k : here) {
                if (d.structures.add(k)) {
                    d.dirty = true;
                }
            }
            bounty.onScan(p, l, here, biomeAt(l));
        }
    }

    static Set<String> structuresAt(Location l) {
        Set<String> out = new HashSet<>();
        try {
            var reg = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE);
            for (GeneratedStructure gs : l.getChunk().getStructures()) {
                BoundingBox bb = gs.getBoundingBox();
                if (!bb.clone().expand(1).contains(l.getX(), l.getY(), l.getZ())) {
                    continue;
                }
                Structure s = gs.getStructure();
                NamespacedKey k = reg.getKey(s);
                if (k != null) {
                    out.add(k.toString());
                }
            }
        } catch (Throwable ignored) {
            // 区块没加载等情况，下次再扫
        }
        return out;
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
        List<?> pend = state.getList("pending-items." + e.getPlayer().getUniqueId());
        if (pend != null && !pend.isEmpty()) {
            state.set("pending-items." + e.getPlayer().getUniqueId(), null);
            saveState();
            Player p = e.getPlayer();
            Bukkit.getScheduler().runTaskLater(this, () -> {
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
        String base = m.substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        int colon = base.indexOf(':');
        if (colon >= 0) {
            base = base.substring(colon + 1);
        }
        PData d = data(e.getPlayer());
        if (d.commands.add(base)) {
            d.dirty = true;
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

    /** 章节锁着就返回原因，否则 null。 */
    String chapterLock(Chapter c, PData d) {
        for (String r : c.requires) {
            Chapter rc = chapters.get(r);
            if (rc != null && !chapterDone(rc, d)) {
                return "先完成「" + rc.name + "&7」";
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

    void openMain(Player p) {
        PData d = data(p);
        Holder h = new Holder("main", "");
        Inventory inv = Bukkit.createInventory(h, 54, Text.c(getConfig().getString("gui.title", "&8生存任务")));
        h.inv = inv;
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, pane(i < 9 || i >= 45 ? Material.GREEN_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE));
        }
        int total = 0, fin = 0;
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
            List<String> lore = new ArrayList<>(c.desc);
            lore.add("");
            String lock = chapterLock(c, d);
            if (n > 0) {
                lore.add("&f进度：" + (done == n ? "&a" : "&e") + done + "&7/" + n);
            } else {
                int ready = 0;
                for (Quest q : c.quests) {
                    if (status(q, d) == St.OPEN) {
                        ready++;
                    }
                }
                lore.add("&f今天还能做：&e" + ready + "&7/" + c.quests.size());
            }
            if (lock != null) {
                lore.add("&c✖ 未解锁：" + lock);
            } else {
                lore.add("&e点击打开");
            }
            inv.setItem(c.slot, Text.icon(lock != null ? Material.GRAY_DYE : c.icon, c.name, lore, n > 0 && done == n));
            h.slots.put(c.slot, "ch:" + c.id);
        }
        List<String> head = new ArrayList<>(getConfig().getStringList("gui.header-lore"));
        if (head.isEmpty()) {
            head.add("&f安家落户 → 深入地下 → 下界远征 → 终末之地");
            head.add("&f做到就能点领奖，不收东西（每日委托除外）");
        }
        head.add("");
        head.add("&f总进度：&a" + fin + "&7/" + total);
        inv.setItem(4, Text.icon(Material.WRITABLE_BOOK, getConfig().getString("gui.header-name", "&e&l生存任务"), head, false));
        if (bounty.enabled()) {
            inv.setItem(38, bounty.icon(p));
            h.slots.put(38, "bounty");
        }
        if (contest.enabled()) {
            inv.setItem(40, contest.icon(p));
            h.slots.put(40, "contest");
        }
        if (fishing.enabled()) {
            inv.setItem(42, fishing.icon(p));
            h.slots.put(42, "fishing");
        }
        inv.setItem(45, Text.icon(Material.ARROW, "&f&l返回菜单", List.of(), false));
        h.slots.put(45, "menu");
        inv.setItem(53, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(53, "close");
        p.openInventory(inv);
    }

    void openChapter(Player p, Chapter c) {
        PData d = data(p);
        Holder h = new Holder("chapter", c.id);
        Inventory inv = Bukkit.createInventory(h, 54, Text.c("&8" + c.name.replaceAll("&[0-9a-fk-or]", "")));
        h.inv = inv;
        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, pane(Material.GREEN_STAINED_GLASS_PANE));
            }
        }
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
                inv.setItem(slot, Text.iconC(Material.GRAY_STAINED_GLASS_PANE, "&8" + strip(q.name), lore, false));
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
        if (!c.reward.lines.isEmpty()) {
            List<Component> lore = new ArrayList<>();
            lore.add(Text.c("&f做完本章全部任务额外奖励："));
            lore.addAll(c.reward.lines);
            inv.setItem(4, Text.iconC(Material.CHEST, "&6&l章节奖励", lore, chapterDone(c, d)));
        }
        inv.setItem(45, Text.icon(Material.ARROW, "&f&l返回", List.of(), false));
        h.slots.put(45, "main");
        inv.setItem(53, Text.icon(Material.BARRIER, "&c&l关闭", List.of(), false));
        h.slots.put(53, "close");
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
            p.performCommand(getConfig().getString("menu-command", "caidan"));
        } else if (act.equals("main")) {
            openMain(p);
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
        } else if (act.startsWith("q:")) {
            Quest q = quests.get(act.substring(2));
            if (q != null) {
                claim(p, q);
                openChapter(p, q.chapter);
            }
        } else if (act.equals("bounty")) {
            bounty.open(p);
        } else if (act.equals("contest")) {
            contest.open(p);
        } else if (act.equals("fishing")) {
            fishing.open(p);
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
        boolean chapterWasDone = chapterDone(q.chapter, d);
        d.done.put(q.id, System.currentTimeMillis());
        d.dirty = true;
        q.reward.give(this, p);
        p.sendMessage(Text.c("&a✔ 完成任务「" + q.name + "&a」！"));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        if (!q.repeatable() && !chapterWasDone && chapterDone(q.chapter, d)) {
            q.chapter.reward.give(this, p);
            if (q.chapter.broadcast != null) {
                broadcast(q.chapter.broadcast.replace("{player}", p.getName()));
            }
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
        d.save(dataDir);
    }

    // ------------------------------------------------------------------ 指令

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName();
        if (!name.equals("sgquest")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("只能在游戏里用");
                return true;
            }
            switch (name) {
                case "yuanzheng" -> bounty.open(p);
                case "pingxuan" -> contest.open(p);
                case "diaoyu" -> fishing.open(p);
                case "xinshou" -> openNewbie(p);
                default -> openMain(p);
            }
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("/sgquest reload | check <玩家> | fish start [分钟] | fish stop | contest settle | contest preview | bounty info | reset <玩家> [任务id]");
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                reloadConfig();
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
