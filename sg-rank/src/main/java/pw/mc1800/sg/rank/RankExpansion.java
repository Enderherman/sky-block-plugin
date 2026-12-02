package pw.mc1800.sg.rank;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.List;

/**
 * %sgrank_name% %sgrank_prefix% %sgrank_level% %sgrank_exp% %sgrank_next_exp% %sgrank_kills% %sgrank_deaths%
 * 排行榜（第 N 名，N=1~10）：%sgrank_top_name_N% %sgrank_top_rank_N% %sgrank_top_exp_N%
 */
final class RankExpansion extends PlaceholderExpansion {

    private final RankPlugin plugin;

    RankExpansion(RankPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sgrank";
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
        if (params.startsWith("top_")) {
            return top(params.substring(4));
        }
        if (player == null) {
            return "";
        }
        RankData d = plugin.service().cached(player.getUniqueId());
        if (d == null) {
            // 进服时数据还在异步加载；数字类返回 0，避免 TAB 排序报警
            return switch (params) {
                case "level", "exp", "kills", "deaths" -> "0";
                default -> "";
            };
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

    /** name_3 / rank_3 / exp_3 */
    private String top(String rest) {
        int us = rest.lastIndexOf('_');
        if (us < 0) {
            return null;
        }
        int n;
        try {
            n = Integer.parseInt(rest.substring(us + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        String field = rest.substring(0, us);
        List<RankRepository.TopEntry> board = plugin.service().board();
        if (n < 1 || n > board.size()) {
            return switch (field) {
                case "name", "rank" -> "---";
                case "exp" -> "0";
                default -> null;
            };
        }
        RankRepository.TopEntry e = board.get(n - 1);
        return switch (field) {
            case "name" -> e.name();
            case "rank" -> {
                RankLevel lv = plugin.settings().rules().byId(e.level());
                yield lv == null ? plugin.settings().rules().levelFor(e.exp()).name() : lv.name();
            }
            case "exp" -> String.valueOf(e.exp());
            default -> null;
        };
    }
}
