package pw.mc1800.sg.thirst;

import org.bukkit.OfflinePlayer;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;

/** %sgthirst_value% / %sgthirst_max% / %sgthirst_purified%（累计喝过几瓶净化水） */
final class ThirstExpansion extends PlaceholderExpansion {
    private final ThirstPlugin plugin;

    ThirstExpansion(ThirstPlugin plugin) {
        this.plugin = plugin;
    }

    @Override public String getIdentifier() { return "sgthirst"; }
    @Override public String getAuthor() { return "shengguang"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer op, String params) {
        if (params.equalsIgnoreCase("max")) {
            return String.valueOf(plugin.getMax());
        }
        if (params.equalsIgnoreCase("purified") && op != null && op.getPlayer() != null) {
            return String.valueOf(plugin.purifiedDrunk(op.getPlayer()));
        }
        if (params.equalsIgnoreCase("value") && op != null && op.getPlayer() != null) {
            return String.valueOf(plugin.get(op.getPlayer()));
        }
        return null;
    }
}
