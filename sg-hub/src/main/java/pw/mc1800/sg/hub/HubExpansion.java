package pw.mc1800.sg.hub;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %sghub_online_<服名>%：该区在线人数（在 online-count.servers 里配置的服才会查询）。 */
final class HubExpansion extends PlaceholderExpansion {

    private final HubPlugin plugin;

    HubExpansion(HubPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sghub";
    }

    @Override
    public String getAuthor() {
        return "shengguang";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params.startsWith("online_")) {
            return String.valueOf(plugin.portals().online(params.substring("online_".length())));
        }
        return null;
    }
}
