package pw.mc1800.sg.rpg;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.function.Predicate;

/** SG-RPG 入口：军衔卡 AuraSkills 技能上限 + 击杀 MythicMobs 怪给军衔经验/战斗经验。 */
public final class RpgPlugin extends JavaPlugin implements Predicate<EntityDamageEvent> {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private RpgSettings settings;
    private MobRewardListener mobRewards;
    private ZoneGate zoneGate;
    private WorldBoss worldBoss;
    private GearCatalog gear;
    private ExchangeMenu exchange;
    private GearListener gearListener;
    private FishingLoot fishing;
    private ChestSell chestSell;
    private ShenqiStore shenqiStore;
    private SkillTickets tickets;
    private SkillAbilities abilities;
    private Weapons weapons;
    private Gems gems;
    private GemMenu gemMenu;

    /** 给 SG-Abyss 用：玩家要被这一下打倒时，先看圣佑拦不拦。 */
    @Override
    public boolean test(EntityDamageEvent e) {
        return gearListener != null && gearListener.guard(e);
    }

    GearListener gearListener() {
        return gearListener;
    }

    Weapons weapons() {
        return weapons;
    }

    Gems gems() {
        return gems;
    }

    GemMenu gemMenu() {
        return gemMenu;
    }

    SkillAbilities abilities() {
        return abilities;
    }

    SkillTickets tickets() {
        return tickets;
    }

    ExchangeMenu exchange() {
        return exchange;
    }

    ShenqiStore shenqiStore() {
        return shenqiStore;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = RpgSettings.load(getConfig(), getLogger());
        getServer().getPluginManager().registerEvents(new SkillCapListener(this), this);
        abilities = new SkillAbilities(this);
        abilities.register();
        getServer().getPluginManager().registerEvents(abilities, this);
        getServer().getScheduler().runTaskTimer(this, abilities::tick, 40L, 10L);
        zoneGate = new ZoneGate(this);
        zoneGate.load(getConfig().getConfigurationSection("zones"), getLogger());
        getServer().getPluginManager().registerEvents(zoneGate, this);
        worldBoss = new WorldBoss(this);
        boolean mythic = getServer().getPluginManager().getPlugin("MythicMobs") != null;
        if (mythic) {
            worldBoss.load(getConfig().getConfigurationSection("world-boss"));
            mobRewards = new MobRewardListener(this);
            getServer().getPluginManager().registerEvents(worldBoss, this);
            getServer().getPluginManager().registerEvents(mobRewards, this);
            getServer().getScheduler().runTaskTimer(this, mobRewards::cleanup, 20L * 60, 20L * 60);
            getServer().getScheduler().runTaskTimer(this, worldBoss::tick, 20L * 10, 20L * 10);
            fishing = new FishingLoot(this);
            loadGear();
            getServer().getPluginManager().registerEvents(fishing, this);
            tickets = new SkillTickets(this);
            tickets.load();
            getServer().getPluginManager().registerEvents(tickets, this);
            gems = new Gems(this);
            gems.load();
            getServer().getPluginManager().registerEvents(gems, this);
            gemMenu = new GemMenu(this);
            getServer().getPluginManager().registerEvents(gemMenu, this);
            exchange = new ExchangeMenu(this);
            gearListener = new GearListener(this);
            GearGuard guard = new GearGuard(this);
            weapons = new Weapons(this);
            getServer().getPluginManager().registerEvents(weapons, this);
            getServer().getPluginManager().registerEvents(new AxeFury(this), this);
            getServer().getPluginManager().registerEvents(new HeavyShield(this), this);
            getServer().getPluginManager().registerEvents(new RenamedMaterials(this), this);
            getServer().getPluginManager().registerEvents(new RepeatingCrossbow(this), this);
            getServer().getScheduler().runTaskTimer(this, weapons::tick, 20L, 10L);
            getServer().getScheduler().runTaskTimer(this, weapons::tickPending, 100L, 100L);
            getServer().getPluginManager().registerEvents(exchange, this);
            getServer().getPluginManager().registerEvents(gearListener, this);
            getServer().getPluginManager().registerEvents(guard, this);
            getServer().getScheduler().runTaskTimer(this, gearListener::tick, 40L, 20L);
            getServer().getScheduler().runTask(this, guard::hookAuction);
            shenqiStore = new ShenqiStore(this);
            getServer().getPluginManager().registerEvents(shenqiStore, this);
            Shenqi shenqi = new Shenqi(this);
            getServer().getPluginManager().registerEvents(shenqi, this);
            getServer().getScheduler().runTaskTimer(this, shenqi::tickNight, 60L, 20L * 10);
            getServer().getScheduler().runTaskTimer(this, shenqi::tickMagnet, 40L, 10L);
            chestSell = new ChestSell(this, new ShopBridge(getServer().getPluginManager().getPlugin("SG-Shop"), getLogger()));
            getServer().getPluginManager().registerEvents(chestSell, this);
        }
        getLogger().info("已启用：技能上限 " + (settings.capEnabled() ? "开" : "关")
                + "，区域门槛 " + zoneGate.size() + " 个"
                + "，MythicMobs " + (mythic ? "已找到，" + settings.mobs().size() + " 种怪有奖励，世界 BOSS "
                + (worldBoss.enabled() ? "开 " + worldBoss.times() : "关")
                + "，兑换装备 " + gear.pieces().size() + " 件，技能券配方 " + tickets.size() + " 条，钓鱼掉落 " + fishing.size() + " 种" : "未安装（击杀奖励、世界 BOSS、兑换装备不生效）"));
    }

    @Override
    public void onDisable() {
        if (worldBoss != null) {
            worldBoss.shutdown();
        }
        if (weapons != null) {
            weapons.shutdown();
        }
        if (gearListener != null) {
            for (Player p : getServer().getOnlinePlayers()) {
                gearListener.keepHealth(p);
                gearListener.removeHealth(p);
            }
        }
    }

    private void loadGear() {
        java.io.File f = new java.io.File(getDataFolder(), "gear.yml");
        if (!f.exists()) {
            saveResource("gear.yml", false);
        }
        org.bukkit.configuration.file.YamlConfiguration gy = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(f);
        gear = GearCatalog.load(gy, getLogger());
        if (fishing != null) {
            fishing.load(gy);
            for (String id : gy.getConfigurationSection("fishing.drops") == null ? java.util.Set.<String>of()
                    : gy.getConfigurationSection("fishing.drops").getKeys(false)) {
                if (getServer().getPluginManager().getPlugin("MythicMobs") != null && !GearItems.mythicExists(id)) {
                    getLogger().warning("gear.yml fishing.drops 的 " + id + " 在 MythicMobs 物品里找不到");
                }
            }
        }
        if (getServer().getPluginManager().getPlugin("MythicMobs") != null) {
            for (String id : gear.materials().keySet()) {
                if (!GearCatalog.vanilla(id) && !GearItems.mythicExists(id)) {
                    getLogger().warning("gear.yml 的材料 " + id + " 在 MythicMobs 物品里找不到（分解会失败）");
                }
            }
        }
    }

    net.milkbowl.vault.economy.Economy economy() {
        try {
            org.bukkit.plugin.RegisteredServiceProvider<net.milkbowl.vault.economy.Economy> rsp =
                    getServer().getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
            return rsp == null ? null : rsp.getProvider();
        } catch (NoClassDefFoundError e) {
            return null;
        }
    }

    GearCatalog gear() {
        return gear;
    }

    /** 军衔 ≥ minRank 或 战斗等级 ≥ minFighting（满足一个即可）；两个都是 0 表示无门槛。 */
    boolean meets(Player p, int minRank, int minFighting) {
        if (minRank <= 0 && minFighting <= 0) {
            return true;
        }
        if (minRank > 0 && rankLevel(p) >= minRank) {
            return true;
        }
        if (minFighting > 0) {
            dev.aurelium.auraskills.api.user.SkillsUser u =
                    dev.aurelium.auraskills.api.AuraSkillsApi.get().getUser(p.getUniqueId());
            return u != null && u.isLoaded()
                    && u.getSkillLevel(dev.aurelium.auraskills.api.skill.Skills.FIGHTING) >= minFighting;
        }
        return false;
    }

    MobRewardListener mobRewards() {
        return mobRewards;
    }

    WorldBoss worldBoss() {
        return worldBoss;
    }

    RpgSettings settings() {
        return settings;
    }

    /** 读玩家军衔等级（PlaceholderAPI），读不到按 1。 */
    int rankLevel(Player p) {
        String raw = PlaceholderAPI.setPlaceholders(p, settings.rankPlaceholder()).trim();
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    void send(CommandSender to, String template, TagResolver... tags) {
        if (template == null || template.isEmpty()) {
            return;
        }
        to.sendMessage(MM.deserialize(template, tags));
    }

    void sendActionBar(Player to, String template, TagResolver... tags) {
        if (template == null || template.isEmpty()) {
            return;
        }
        to.sendActionBar(MM.deserialize(template, tags));
    }

    void broadcast(String template, TagResolver... tags) {
        if (template != null && !template.isEmpty()) {
            getServer().broadcast(MM.deserialize(template, tags));
        }
    }

    static TagResolver text(String key, Object value) {
        return Placeholder.unparsed(key, String.valueOf(value));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("dh")) {
            return onExchange(sender, args);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("sg.rpg.admin")) {
                send(sender, "<red>没有权限");
                return true;
            }
            reloadConfig();
            settings = RpgSettings.load(getConfig(), getLogger());
            zoneGate.load(getConfig().getConfigurationSection("zones"), getLogger());
            if (mobRewards != null) {
                worldBoss.load(getConfig().getConfigurationSection("world-boss"));
                loadGear();
                tickets.load();
                gems.load();
            }
            send(sender, "<green>SG-RPG 配置已重载（含 gear.yml、skill-tickets.yml、gems.yml）");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("worldboss")) {
            if (!sender.hasPermission("sg.rpg.admin")) {
                send(sender, "<red>没有权限");
                return true;
            }
            if (mobRewards == null || !worldBoss.enabled()) {
                send(sender, "<red>世界 BOSS 没开（需要 MythicMobs，且 world-boss.enabled: true）");
                return true;
            }
            send(sender, worldBoss.spawn() ? "<green>世界 BOSS 已刷出" : "<red>没刷出来：已经有一只活着，或者看控制台警告");
            return true;
        }
        if (!(sender instanceof Player p)) {
            send(sender, "<yellow>/sgrpg reload | /sgrpg worldboss");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("go")) {
            if (mobRewards != null && worldBoss.enabled()) {
                worldBoss.teleport(p);
            }
            return true;
        }
        int rank = rankLevel(p);
        int cap = settings.capFor(rank);
        Integer next = settings.nextCapRank(rank);
        send(p, "<gold>[技能]</gold> 你的军衔等级 <white><rank></white>，所有技能上限 <white>Lv.<cap></white>"
                        + (next == null ? "" : "，军衔升到 <white><next></white> 级后上限 <white>Lv.<next_cap></white>"),
                text("rank", rank), text("cap", cap),
                text("next", next == null ? "-" : next), text("next_cap", next == null ? "-" : settings.capFor(next)));
        return true;
    }

    private boolean onExchange(CommandSender sender, String[] args) {
        if (exchange == null) {
            send(sender, "<red>兑换需要 MythicMobs");
            return true;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("give")) {
            if (!sender.hasPermission("sg.rpg.admin")) {
                send(sender, "<red>没有权限");
                return true;
            }
            Player t = getServer().getPlayerExact(args[1]);
            GearCatalog.Piece piece = gear.pieces().get(args[2]);
            if (t == null || piece == null) {
                send(sender, "<red>/dh give <玩家> <装备id>，装备 id 见 gear.yml pieces");
                return true;
            }
            ItemStack made = GearItems.create(gear, piece, t);
            if (piece.ability() != null) {
                shenqiStore.issue(made, t, piece, "admin");
            }
            GearItems.give(t, made);
            send(sender, "<green>已给 " + t.getName() + " " + piece.name());
            return true;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("giveticket")) {
            if (!sender.hasPermission("sg.rpg.admin")) {
                send(sender, "<red>没有权限");
                return true;
            }
            Player t = getServer().getPlayerExact(args[1]);
            int n = 1;
            try {
                n = args.length > 3 ? Math.clamp(Integer.parseInt(args[3]), 1, 64) : 1;
            } catch (NumberFormatException ignored) {
                // 按 1 张
            }
            ItemStack made = tickets.create(args[2], n);
            if (t == null || made == null) {
                send(sender, "<red>/dh giveticket <玩家> <券id> [张数]，券 id：" + String.join("、", tickets.ids()));
                return true;
            }
            GearItems.give(t, made);
            send(sender, "<green>已给 " + t.getName() + " 技能经验券 " + args[2] + " ×" + n);
            return true;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("givegem")) {
            if (!sender.hasPermission("sg.rpg.admin")) {
                send(sender, "<red>没有权限");
                return true;
            }
            int n = 1;
            try {
                n = args.length > 3 ? Math.clamp(Integer.parseInt(args[3]), 1, 64) : 1;
            } catch (NumberFormatException ignored) {
                // 按 1 颗
            }
            send(sender, gems.grant(args[1], args[2], n));
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("sellchest") && sender instanceof Player sp) {
            chestSell.confirm(sp, args[1]);
            return true;
        }
        if (!(sender instanceof Player p)) {
            send(sender, "<yellow>/dh give <玩家> <装备id>");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("zhaohui")) {
            shenqiStore.openRecover(p, ExchangeMenu.PAGE_ITEM);
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("baoshi")) {
            gemMenu.open(p);
            return true;
        }
        // shenqi、jinbi 是旧写法，留着给用惯的人；其余（包括 wuqi、zhandou）都进武器页
        exchange.open(p, switch (args.length == 0 ? "" : args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "hujia", "gongju" -> ExchangeMenu.PAGE_TOOL;
            case "daoju", "shenqi", "jinbi" -> ExchangeMenu.PAGE_ITEM;
            case "jineng" -> ExchangeMenu.PAGE_SKILL;
            default -> ExchangeMenu.PAGE_WEAPON;
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("dh")) {
            if (!sender.hasPermission("sg.rpg.admin")) {
                return List.of();
            }
            if (args.length == 1) {
                return List.of("give", "giveticket", "givegem");
            }
            if (args.length == 3 && args[0].equalsIgnoreCase("giveticket") && tickets != null) {
                return List.copyOf(tickets.ids());
            }
            if (args.length == 3 && args[0].equalsIgnoreCase("givegem") && gems != null) {
                return gems.prizeIds();
            }
            if (args.length == 3 && gear != null) {
                return List.copyOf(gear.pieces().keySet());
            }
            return null;
        }
        if (args.length != 1) {
            return List.of();
        }
        return sender.hasPermission("sg.rpg.admin") ? List.of("go", "reload", "worldboss") : List.of("go");
    }
}
