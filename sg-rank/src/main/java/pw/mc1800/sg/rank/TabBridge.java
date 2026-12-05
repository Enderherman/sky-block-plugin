package pw.mc1800.sg.rank;

import me.neznamy.tab.api.TabAPI;
import me.neznamy.tab.api.TabPlayer;
import me.neznamy.tab.api.event.EventHandler;
import me.neznamy.tab.api.event.player.PlayerLoadEvent;
import me.neznamy.tab.api.event.plugin.TabLoadEvent;
import me.neznamy.tab.api.placeholder.Placeholder;
import me.neznamy.tab.api.placeholder.PlaceholderManager;
import me.neznamy.tab.api.placeholder.PlayerPlaceholder;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 只在装了 TAB 时加载：注册变量（刷新间隔 -1 = 只靠我们推送）并在 /tab reload 后重新注册。 */
final class TabBridge {

    static final String NAME = "%sgrank-name%";
    static final String PROGRESS = "%sgrank-jindu%";
    static final String MONEY = "%sgrank-jinbi%";

    private final RankPlugin plugin;
    private final SidebarSync sync;
    private final Map<String, PlayerPlaceholder> placeholders = new ConcurrentHashMap<>();
    private final EventHandler<TabLoadEvent> onLoad;
    private final EventHandler<PlayerLoadEvent> onPlayer;

    TabBridge(RankPlugin plugin, SidebarSync sync) {
        this.plugin = plugin;
        this.sync = sync;
        this.onLoad = e -> register();
        this.onPlayer = e -> sync.playerLoaded(e.getPlayer().getUniqueId());
        TabAPI api = TabAPI.getInstance();
        if (api != null) {
            api.getEventBus().register(TabLoadEvent.class, onLoad);
            api.getEventBus().register(PlayerLoadEvent.class, onPlayer);
            register();
        }
    }

    private void register() {
        TabAPI api = TabAPI.getInstance();
        if (api == null) {
            return;
        }
        PlaceholderManager pm = api.getPlaceholderManager();
        reg(pm, NAME, p -> sync.rankName(p.getUniqueId()));
        reg(pm, PROGRESS, p -> sync.rankProgress(p.getUniqueId()));
        reg(pm, MONEY, p -> sync.money(p.getUniqueId()));
    }

    private void reg(PlaceholderManager pm, String id, java.util.function.Function<TabPlayer, String> f) {
        Placeholder old = pm.getPlaceholder(id);
        if (old != null) {
            try {
                pm.unregisterPlaceholder(old);
            } catch (RuntimeException ignored) {
                // 旧实例已失效
            }
        }
        placeholders.put(id, pm.registerPlayerPlaceholder(id, -1, f));
    }

    void push(UUID uuid, String id, String value) {
        TabAPI api = TabAPI.getInstance();
        PlayerPlaceholder ph = placeholders.get(id);
        if (api == null || ph == null) {
            return;
        }
        TabPlayer tp = api.getPlayer(uuid);
        if (tp == null || !tp.isLoaded()) {
            return; // 还没加载好，加载完会触发 PlayerLoadEvent 再推一次
        }
        try {
            ph.updateValue(tp, value);
        } catch (RuntimeException e) {
            plugin.getLogger().fine("推送 " + id + " 失败：" + e);
        }
    }

    void close() {
        TabAPI api = TabAPI.getInstance();
        if (api == null) {
            return;
        }
        try {
            api.getEventBus().unregister(onLoad);
            api.getEventBus().unregister(onPlayer);
            for (PlayerPlaceholder ph : placeholders.values()) {
                api.getPlaceholderManager().unregisterPlaceholder(ph);
            }
        } catch (RuntimeException ignored) {
            // TAB 已先关闭
        }
    }
}
