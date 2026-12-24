package pw.mc1800.sg.title;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %sgtitle_display%：有称号时「称号+空格」，没有为空（聊天前缀用）；%sgtitle_name%：称号或「无」（菜单用）；%sgtitle_raw%：称号或空 */
public final class TitleExpansion extends PlaceholderExpansion {
    private final TitlePlugin plugin;

    TitleExpansion(TitlePlugin plugin) { this.plugin = plugin; }

    @Override public String getIdentifier() { return "sgtitle"; }
    @Override public String getAuthor() { return "shengguang"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer p, String params) {
        if (p == null) return "";
        TitlePlugin.Def d = plugin.current(p.getUniqueId());
        return switch (params) {
            case "display" -> d == null ? "" : d.display() + "&r ";
            case "name" -> d == null ? plugin.noneText() : d.display();
            case "raw" -> d == null ? "" : d.display();
            default -> null;
        };
    }
}
