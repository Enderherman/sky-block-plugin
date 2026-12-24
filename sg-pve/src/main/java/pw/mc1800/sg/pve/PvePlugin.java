package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 圣光之城 · 杀戮尖塔玩法：连杀、悬赏板、随机事件、怪物词缀、图鉴、组队加成。 */
public final class PvePlugin extends JavaPlugin {

    static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final Map<String, int[]> baseRewards = new HashMap<>(); // MM 内部名 → {军衔经验, 战斗经验}
    private String rankCommand = "rank admin add {player} {exp}";
    private VaultHook economy;
    private YamlConfiguration data;
    private File dataFile;
    private ZoneId zone = ZoneId.of("Asia/Shanghai");

    Tower tower;
    StreakManager streak;
    AffixManager affix;
    EventManager events;
    BountyManager bounty;
    CodexManager codex;
    KillListener kills;
    BossMechanics bosses;
    TowerContain contain;
    MobDamage damage;

    @Override
    public void onLoad() {
        PendingMove.run(getServer().getWorldContainer().toPath().toAbsolutePath().normalize(), getDataFolder().toPath().toAbsolutePath().resolve("move"), getLogger());
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = SafeYaml.load(dataFile, getLogger());
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            economy = VaultHook.create();
        }
        streak = new StreakManager(this);
        affix = new AffixManager(this);
        events = new EventManager(this);
        bounty = new BountyManager(this);
        codex = new CodexManager(this);
        kills = new KillListener(this);
        bosses = new BossMechanics(this);
        contain = new TowerContain(this);
        damage = new MobDamage(this);
        loadAll();
        Bukkit.getPluginManager().registerEvents(kills, this);
        Bukkit.getPluginManager().registerEvents(new LootGuard(this), this);
        Bukkit.getPluginManager().registerEvents(affix, this);
        Bukkit.getPluginManager().registerEvents(events, this);
        Bukkit.getPluginManager().registerEvents(bounty, this);
        Bukkit.getPluginManager().registerEvents(codex, this);
        Bukkit.getPluginManager().registerEvents(streak, this);
        Bukkit.getPluginManager().registerEvents(new MobPeaceListener(this), this);
        Bukkit.getPluginManager().registerEvents(bosses, this);
        Bukkit.getScheduler().runTaskTimer(this, bosses::tick, 2L, 2L);
        Bukkit.getPluginManager().registerEvents(contain, this);
        TowerMoved moved = new TowerMoved(this);
        Bukkit.getPluginManager().registerEvents(moved, this);
        moved.sweepLoaded();
        Bukkit.getPluginManager().registerEvents(damage, this);
        Bukkit.getScheduler().runTaskTimer(this, contain::tick, 10L, 10L);
        Bukkit.getScheduler().runTaskTimer(this, contain::rescan, 40L, 100L);
        Bukkit.getScheduler().runTaskTimer(this, bosses::rescan, 50L, 100L);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            streak.tick();
            events.tick();
            codex.tick();
        }, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::saveData, 20L * 300, 20L * 300);
        Bukkit.getScheduler().runTaskTimer(this, kills::cleanup, 20L * 60, 20L * 60);
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new PveExpansion(this).register();
        }
        getLogger().info("已启用：图鉴 " + codex.entryCount() + " 种怪，悬赏 日常 " + bounty.dailyPoolSize() + " / 周常 "
                + bounty.weeklyPoolSize() + " 个，击杀奖励基数 " + baseRewards.size() + " 种，首领机制 " + bosses.defCount() + " 个，经济 " + (economy != null ? "已连接" : "未找到"));
    }

    @Override
    public void onDisable() {
        if (events == null) {
            return;
        }
        events.stopCurrent();
        bosses.shutdown();
        codex.removeAll();
        saveData();
    }

    void loadAll() {
        reloadConfig();
        zone = ZoneId.of(getConfig().getString("bounty.timezone", "Asia/Shanghai"));
        tower = new Tower(getConfig());
        loadBaseRewards();
        streak.load();
        affix.load();
        events.load();
        bounty.load();
        codex.load();
        bosses.load();
        damage.load();
    }

    /** 读 SG-RPG 的 mob-rewards 作为额外经验的基数。 */
    private void loadBaseRewards() {
        baseRewards.clear();
        File f = new File(getDataFolder().getParentFile(), "SG-RPG/config.yml");
        if (!f.exists()) {
            getLogger().warning("没找到 SG-RPG/config.yml，额外经验（词缀/经验之夜/组队）不会发");
            return;
        }
        YamlConfiguration c = YamlConfiguration.loadConfiguration(f);
        rankCommand = c.getString("mob-rewards.rank-command", rankCommand);
        ConfigurationSection mobs = c.getConfigurationSection("mob-rewards.mobs");
        if (mobs == null) {
            return;
        }
        for (String k : mobs.getKeys(false)) {
            baseRewards.put(k, new int[]{mobs.getInt(k + ".rank-exp"), (int) Math.round(mobs.getDouble(k + ".fighting-xp"))});
        }
    }

    int[] baseReward(String mobId) {
        return baseRewards.get(mobId);
    }

    ZoneId zone() {
        return zone;
    }

    YamlConfiguration data() {
        return data;
    }

    void saveData() {
        bounty.save();
        streak.save();
        codex.save();
        try {
            SafeYaml.save(data, dataFile);
        } catch (IOException ex) {
            getLogger().warning("data.yml 保存失败：" + ex.getMessage());
        }
    }

    // ---------- 发奖 ----------

    void giveRankExp(Player p, int exp) {
        if (exp <= 0) {
            return;
        }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), rankCommand.replace("{player}", p.getName()).replace("{exp}", String.valueOf(exp)));
    }

    void giveFightingXp(Player p, double xp) {
        if (xp <= 0 || Bukkit.getPluginManager().getPlugin("AuraSkills") == null) {
            return;
        }
        AuraHook.addFighting(p, xp);
    }

    int fightingLevel(Player p) {
        if (Bukkit.getPluginManager().getPlugin("AuraSkills") == null) {
            return 0;
        }
        return AuraHook.fightingLevel(p);
    }

    int rankLevel(Player p) {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
            return 1;
        }
        try {
            return Integer.parseInt(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(p, "%sgrank_level%").trim());
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    boolean giveGold(Player p, double amount) {
        if (amount <= 0) {
            return true;
        }
        if (economy == null) {
            return false;
        }
        return economy.deposit(p, amount);
    }

    /** 「物品ID 数量」或「物品ID 最少-最多」→ MythicMobs 物品 */
    ItemStack mythicItem(String spec, java.util.Random rnd) {
        String[] parts = spec.trim().split("\\s+");
        int amount = 1;
        if (parts.length > 1) {
            String a = parts[1];
            if (a.contains("-")) {
                String[] r = a.split("-");
                int lo = Integer.parseInt(r[0]), hi = Integer.parseInt(r[1]);
                amount = lo + rnd.nextInt(hi - lo + 1);
            } else {
                amount = Integer.parseInt(a);
            }
        }
        ItemStack it = MythicBukkit.inst().getItemManager().getItemStack(parts[0], amount);
        if (it == null) {
            getLogger().warning("MythicMobs 物品不存在：" + parts[0]);
        }
        return it;
    }

    void giveItems(Player p, List<String> specs) {
        java.util.Random rnd = new java.util.Random();
        for (String s : specs) {
            ItemStack it = mythicItem(s, rnd);
            if (it == null || it.getAmount() <= 0) {
                continue;
            }
            for (ItemStack left : p.getInventory().addItem(it).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
    }

    // ---------- 文本 ----------

    static Component c(String legacy) {
        return LEGACY.deserialize(legacy);
    }

    String prefix() {
        return getConfig().getString("prefix", "&6&l[杀戮尖塔] &r");
    }

    void msg(CommandSender s, String text) {
        s.sendMessage(c(prefix() + text));
    }

    void broadcast(String text) {
        Bukkit.broadcast(c(text));
    }

    String message(String key) {
        return getConfig().getString("messages." + key, key);
    }

    boolean inWorld(Location l) {
        return l.getWorld() != null && l.getWorld().getName().equals(getConfig().getString("world", "shuaguai"));
    }

    // ---------- 指令 ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "xs" -> {
                if (sender instanceof Player p) {
                    bounty.open(p);
                }
                return true;
            }
            case "tujian" -> {
                if (sender instanceof Player p) {
                    codex.open(p);
                }
                return true;
            }
            default -> {
                return adminCommand(sender, args);
            }
        }
    }

    private boolean adminCommand(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("top")) {
            streak.showTop(sender);
            return true;
        }
        if (!sender.hasPermission("sg.pve.admin")) {
            msg(sender, "&c没有权限");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "reload" -> {
                saveData(); // 先存盘再读，不然最近几分钟的悬赏领取、图鉴、连杀榜会退回去
                loadAll();
                msg(sender, "&a已重载 config.yml（图鉴 " + codex.entryCount() + " 种，悬赏 " + bounty.dailyPoolSize() + "/" + bounty.weeklyPoolSize() + "）");
            }
            case "event" -> {
                if (args.length < 2) {
                    msg(sender, "&e/sgpve event <xueyue|gebulin|ruqin|kuangchao|jingyan|stop>");
                } else if (args[1].equalsIgnoreCase("stop")) {
                    events.stopCurrent();
                    msg(sender, "&a已结束当前事件");
                } else {
                    msg(sender, events.start(args[1].toLowerCase()) ? "&a已开始事件 " + args[1] : "&c事件不存在或已有事件在进行");
                }
            }
            case "affix" -> {
                if (args.length < 2) {
                    msg(sender, "&e/sgpve affix <词缀|clear>：下一只刷出的塔怪强制带这个词缀");
                } else {
                    affix.forceNext(args[1].equalsIgnoreCase("clear") ? null : args[1].toLowerCase());
                    msg(sender, "&a好");
                }
            }
            case "bounty" -> {
                if (args.length >= 3 && args[1].equalsIgnoreCase("reset")) {
                    Player t = Bukkit.getPlayerExact(args[2]);
                    if (t != null) {
                        bounty.reset(t);
                        msg(sender, "&a已重置 " + t.getName() + " 的悬赏");
                    }
                }
            }
            case "boss" -> bossCommand(sender, args);
            case "contain" -> {
                msg(sender, "&e" + contain.status());
                contain.targets().forEach(x -> sender.sendMessage(c("&7- &f" + x)));
            }
            default -> msg(sender, "&e/sgpve top | reload | boss | contain | event <id> | affix <id> | bounty reset <玩家>");
        }
        return true;
    }

    private void bossCommand(CommandSender sender, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase() : "list";
        if (sub.equals("list")) {
            List<String> l = bosses.describe();
            msg(sender, "&e场上有机制的首领 " + l.size() + " 个");
            l.forEach(x -> sender.sendMessage(c("&7- &f" + x)));
            return;
        }
        if (!(sender instanceof Player p)) {
            msg(sender, "&c要在游戏里用（找离你最近的首领）");
            return;
        }
        switch (sub) {
            case "cast" -> {
                if (args.length > 2) {
                    bosses.forceCast(p, args[2]);
                }
            }
            case "phase" -> {
                if (args.length > 2) {
                    bosses.forcePhase(p, Integer.parseInt(args[2]) - 1);
                }
            }
            case "enrage" -> bosses.forceEnrage(p);
            default -> msg(sender, "&e/sgpve boss list | cast <技能> | phase <阶段号> | enrage");
        }
    }
}
