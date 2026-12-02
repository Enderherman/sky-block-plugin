package pw.mc1800.sg.rank;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import pw.mc1800.sg.common.db.Database;
import pw.mc1800.sg.common.db.SchemaMigrator;
import pw.mc1800.sg.common.hook.PrefixHook;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.common.util.ProxyBroadcaster;
import pw.mc1800.sg.common.util.VersionCheck;

import java.util.List;

/** SG-Rank 军衔插件入口。 */
public final class RankPlugin extends JavaPlugin {

    private volatile RankSettings settings;
    private Messages messages;
    private Database database;
    private RankService service;
    private PrefixHook prefixHook;
    private ProxyBroadcaster broadcaster;

    @Override
    public void onEnable() {
        VersionCheck.warnIfNewer(this, "26.1.2");
        saveDefaultConfig();
        settings = RankSettings.load(getConfig(), getLogger());
        messages = new Messages(this);
        database = Database.open(this, getConfig().getConfigurationSection("database"));
        // 启动时同步建表（只在开服时等一下），连不上库只记日志，插件照常加载
        try {
            database.update(c -> SchemaMigrator.migrate(c, "sg_rank", RankRepository.SCHEMA, getLogger())).join();
        } catch (RuntimeException e) {
            database.logError("建表", e);
        }
        prefixHook = PrefixHook.find(this);
        broadcaster = new ProxyBroadcaster(this, settings.crossServerBroadcast());
        service = new RankService(this, new RankRepository(database));
        getServer().getPluginManager().registerEvents(new RankListener(this), this);

        RankCommand command = new RankCommand(this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build(), "查看和管理军衔", List.of("junxian", "军衔")));

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new RankExpansion(this).register();
        }
        // /reload 或插件热加载时，已在线玩家也要加载
        for (Player p : getServer().getOnlinePlayers()) {
            service.loadPlayer(p);
        }
    }

    @Override
    public void onDisable() {
        if (broadcaster != null) {
            broadcaster.close();
        }
        if (database != null) {
            database.close();
        }
    }

    void reloadAll() {
        reloadConfig();
        RankSettings fresh = RankSettings.load(getConfig(), getLogger());
        settings = fresh;
        messages.reload();
        service.clearTopCache();
        service.recomputeOnline();
    }

    String legacyPrefix(RankLevel lv) {
        return LegacyComponentSerializer.legacySection().serialize(messages.miniMessage().deserialize(lv.prefix()));
    }

    RankSettings settings() {
        return settings;
    }

    Messages messages() {
        return messages;
    }

    Database database() {
        return database;
    }

    RankService service() {
        return service;
    }

    PrefixHook prefixHook() {
        return prefixHook;
    }

    ProxyBroadcaster broadcaster() {
        return broadcaster;
    }
}
