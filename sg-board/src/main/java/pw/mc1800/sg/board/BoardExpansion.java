package pw.mc1800.sg.board;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %sgboard_slot%（我租的编号）、%sgboard_days%（剩几天）。 */
final class BoardExpansion extends PlaceholderExpansion {

    private final BoardPlugin plugin;

    BoardExpansion(BoardPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sgboard";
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
        if (player == null) {
            return "";
        }
        Slot s = plugin.slotOf(player.getUniqueId());
        return switch (params) {
            case "slot" -> s == null ? "" : BoardPlugin.two(s.no());
            case "days" -> s == null ? "" : String.valueOf(plugin.daysLeft(s));
            default -> null;
        };
    }
}
