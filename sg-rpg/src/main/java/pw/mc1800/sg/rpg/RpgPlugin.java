package pw.mc1800.sg.rpg;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** SG-RPG 入口：军衔卡 AuraSkills 技能上限 + 击杀 MythicMobs 怪给军衔经验/战斗经验。 */
public final class RpgPlugin extends JavaPlugin {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private RpgSettings settings;
    private MobRewardListener mobRewards;
    private ZoneGate zoneGate;
    private WorldBoss worldBoss;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = RpgSettings.load(getConfig(), getLogger());
        getServer().getPluginManager().registerEvents(new SkillCapListener(this), this);
        zoneGate = new ZoneGate(this);
        zoneGate.load(getConfig().getConfigurationSection("zones"), getLogger());
        getServer().getPluginManager().registerEvents(zoneGate, this);
        worldBoss = new WorldBoss(this);
        boolean mythic = getServer().getPluginManager().getPlugin("MythicMobs") != null;
        if (mythic) {
            worldBoss.load(getConfig().getConfigurationSection("world-boss"));
            mobRewards = new MobRewardListener(this);
            getServer().getPluginManager().registerEvents(mobRewards, this);
            getServer().getScheduler().runTaskTimer(this, mobRewards::cleanup, 20L * 60, 20L * 60);
            getServer().getScheduler().runTaskTimer(this, worldBoss::tick, 20L * 10, 20L * 10);
        }
        getLogger().info("已启用：技能上限 " + (settings.capEnabled() ? "开" : "关")
                + "，区域门槛 " + zoneGate.size() + " 个"
                + "，MythicMobs " + (mythic ? "已找到，" + settings.mobs().size() + " 种怪有奖励，世界 BOSS "
                + (worldBoss.enabled() ? "开 " + worldBoss.times() : "关") : "未安装（击杀奖励和世界 BOSS 不生效）"));
    }

    @Override
    public void onDisable() {
        if (worldBoss != null) {
            worldBoss.shutdown();
        }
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
            }
            send(sender, "<green>SG-RPG 配置已重载");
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

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return List.of();
        }
        return sender.hasPermission("sg.rpg.admin") ? List.of("go", "reload", "worldboss") : List.of("go");
    }
}
