package pw.mc1800.sg.rank;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %sg_rank_name% %sg_rank_prefix% %sg_rank_level% %sg_rank_exp% %sg_rank_next_exp% %sg_rank_kills% */
final class RankExpansion extends PlaceholderExpansion {

    private final RankPlugin plugin;

    RankExpansion(RankPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sg_rank";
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
        RankData d = plugin.service().cached(player.getUniqueId());
        if (d == null) {
            return "";
        }
        RankRules rules = plugin.settings().rules();
        RankLevel lv = rules.levelFor(d.exp());
        return switch (params) {
            case "name" -> lv.name();
            case "prefix" -> plugin.legacyPrefix(lv);
            case "level" -> String.valueOf(lv.id());
            case "exp" -> String.valueOf(d.exp());
            case "next_exp" -> {
                RankLevel next = rules.next(lv);
                yield next == null ? "MAX" : String.valueOf(next.exp());
            }
            case "kills" -> String.valueOf(d.kills());
            case "deaths" -> String.valueOf(d.deaths());
            default -> null;
        };
    }
}
