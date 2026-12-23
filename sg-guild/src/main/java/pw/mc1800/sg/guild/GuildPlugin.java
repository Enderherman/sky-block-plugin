package pw.mc1800.sg.guild;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.db.SchemaMigrator;
import pw.mc1800.sg.common.hook.EconomyHook;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.common.util.VersionCheck;
import pw.mc1800.sg.guild.land.IslandBuilder;

import java.io.File;
import java.util.List;

/** SG-Guild 公会插件入口（每区一份，连本区的库）。 */
public final class GuildPlugin extends JavaPlugin {

    private GuildTopGui topGui;

    private volatile GuildSettings settings;
    private Messages messages;
    private Database database;
    private EconomyHook economy;
    private GuildManager manager;
    private GuildService service;
    private IslandBuilder islandBuilder;
    private boolean ready;
    private volatile GuildPerks.Config perkConfig;
    private volatile GuildWeekly.Config weeklyConfig;
    private GuildPerks perks;
    private GuildWeekly weekly;
    private GuildInfoGui infoGui;

    @Override
    public void onEnable() {
        VersionCheck.warnIfNewer(this, "26.1.2");
        saveDefaultConfig();
        loadSettings();
        messages = new Messages(this);
        new File(getDataFolder(), "islands").mkdirs();
        database = Database.open(this, getConfig().getConfigurationSection("database"));
        manager = new GuildManager(this, new GuildRepository());
        try {
            database.update(c -> SchemaMigrator.migrate(c, "sg_guild", GuildRepository.SCHEMA, getLogger())).join();
            manager.loadAll();
            ready = true;
        } catch (RuntimeException e) {
            database.logError("启动加载公会数据", e);
            getLogger().severe("公会数据加载失败：插件不会注册指令和保护以外的功能。修好数据库后重启服务器。");
        }
        economy = EconomyHook.find(this);
        islandBuilder = new IslandBuilder(this);
        service = new GuildService(this, manager);

        // 保护一定要注册，哪怕数据库挂了也不能让公会世界变成谁都能拆
        getServer().getPluginManager().registerEvents(new ProtectionListener(this), this);
        if (!ready) {
            return;
        }
        getServer().getServicesManager().register(pw.mc1800.sg.guild.api.GuildLandApi.class,
                new GuildLandApiImpl(manager), this, org.bukkit.plugin.ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(new GuildListener(this), this);
        topGui = new GuildTopGui(this);
        getServer().getPluginManager().registerEvents(topGui, this);
        weekly = new GuildWeekly(this);
        perks = new GuildPerks(this);
        infoGui = new GuildInfoGui(this);
        getServer().getPluginManager().registerEvents(weekly, this);
        getServer().getPluginManager().registerEvents(perks, this);
        getServer().getPluginManager().registerEvents(infoGui, this);
        if (getServer().getPluginManager().getPlugin("AuraSkills") != null) {
            getServer().getPluginManager().registerEvents(new AuraXpListener(perks), this);
        }
        getServer().getScheduler().runTaskTimer(this, perks::tick, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, weekly::tickMinute, 1200L, 1200L);
        getServer().getScheduler().runTaskLater(this, weekly::start, 100L);
        GuildCommand command = new GuildCommand(this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
        {
            event.registrar().register(command.build(), "公会", List.of("g", "公会"));
            event.registrar().register(command.buildConsole(), "给别的插件报公会进度用");
        });
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new GuildExpansion(this).register();
        }
        // 等所有世界加载完，给没有公会岛的老公会补发免费初始岛
        getServer().getScheduler().runTaskLater(this, service::backfillFreeLands, 40L);
        // 每 10 分钟检查一次冻结期满的公会岛
        getServer().getScheduler().runTaskTimer(this, service::tickFrozenLands, 20L * 60, 20L * 600);
        getServer().getScheduler().runTaskLater(this, () -> {
            if (getServer().getWorld(settings.worldName()) == null) {
                getLogger().warning("找不到公会世界 " + settings.worldName() + "（空岛模式用 Multiverse + VoidGen 建，平地模式用 -g SG-Guild），买地功能暂不可用");
            }
        }, 40L);
    }

    @Override
    public void onDisable() {
        if (perks != null) {
            perks.clearAll();
        }
        if (weekly != null) {
            weekly.save(true);
        }
        if (database != null) {
            database.close();
        }
    }

    void reloadAll() {
        reloadConfig();
        loadSettings();
        messages.reload();
    }

    private void loadSettings() {
        GuildSettings s = GuildSettings.load(getConfig());
        GuildPerks.Config p = GuildPerks.Config.load(getConfig());
        GuildWeekly.Config w = GuildWeekly.Config.load(getConfig());
        settings = s;
        perkConfig = p;
        weeklyConfig = w;
    }

    GuildPerks.Config perkConfig() {
        return perkConfig;
    }

    GuildWeekly.Config weeklyConfig() {
        return weeklyConfig;
    }

    GuildPerks perks() {
        return perks;
    }

    GuildWeekly weekly() {
        return weekly;
    }

    GuildInfoGui infoGui() {
        return infoGui;
    }

    GuildSettings settings() {
        return settings;
    }

    Messages messages() {
        return messages;
    }

    Database database() {
        return database;
    }

    GuildTopGui topGui() {
        return topGui;
    }

    EconomyHook economy() {
        return economy;
    }

    GuildManager manager() {
        return manager;
    }

    GuildService service() {
        return service;
    }

    /** 平地模式下给 Multiverse 用的世界生成器：mv create gonghui normal -g SG-Guild */
    @Override
    public org.bukkit.generator.ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        GuildSettings s = settings != null ? settings : GuildSettings.load(getConfig());
        pw.mc1800.sg.guild.land.FlatPattern fp = s.flatPattern();
        if (fp == null) {
            fp = new pw.mc1800.sg.guild.land.FlatPattern(s.grid(), 64, 20, -64);
        }
        return new pw.mc1800.sg.guild.land.FlatGenerator(fp);
    }

    IslandBuilder islandBuilder() {
        return islandBuilder;
    }
}
