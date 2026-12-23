package pw.mc1800.sg.guild;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Member;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * %sgguild_name% %sgguild_tag% %sgguild_role% %sgguild_level% %sgguild_funds% %sgguild_members%
 * %sgguild_chat_tag%：有公会时为 "[标签] "，没有公会时为空（聊天格式用）
 * %sgguild_chat_name%：有公会时为金色 "[公会名] "，没有公会时为空（聊天格式最前面用）
 * %sgguild_champion%：上周公会对抗冠军
 * 排行榜（按累计资金，第 N 名，N=1~10）：%sgguild_top_name_N% %sgguild_top_funds_N% %sgguild_top_members_N%
 */
final class GuildExpansion extends PlaceholderExpansion {

    private final GuildPlugin plugin;

    GuildExpansion(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sgguild";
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
        if (params.equals("champion")) {
            String c = plugin.weekly().championName();
            return c.isEmpty() ? plugin.messages().raw("placeholder.no-champion") : c;
        }
        if (player == null) {
            return "";
        }
        Member m = plugin.manager().member(player.getUniqueId());
        Guild g = m == null ? null : plugin.manager().guild(m.guildId());
        if (g == null) {
            return switch (params) {
                case "name", "tag", "role" -> plugin.messages().raw("placeholder.none");
                case "chat_tag", "chat_name" -> "";
                case "level", "funds", "members" -> "0";
                default -> null;
            };
        }
        return switch (params) {
            case "name" -> g.name();
            case "tag" -> g.displayTag();
            case "chat_tag" -> "&7[&b" + g.displayTag() + "&7] ";
            case "chat_name" -> "&6[&e" + g.name() + "&6] ";
            case "role" -> plugin.service().roleName(m.role());
            case "level" -> String.valueOf(g.level());
            case "funds" -> String.format("%.0f", g.funds());
            case "members" -> String.valueOf(g.members().size());
            default -> null;
        };
    }

    private List<Guild> board = List.of();
    private long boardAt;

    /** 主线程调用：每 30 秒重排一次。 */
    private List<Guild> board() {
        long now = System.currentTimeMillis();
        if (now - boardAt > 30_000L) {
            List<Guild> all = new ArrayList<>(plugin.manager().guilds());
            all.sort(Comparator.comparingDouble((Guild g) -> g.fundsTotal()).reversed());
            board = List.copyOf(all.subList(0, Math.min(10, all.size())));
            boardAt = now;
        }
        return board;
    }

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
        List<Guild> b = board();
        if (n < 1 || n > b.size()) {
            return switch (field) {
                case "name" -> "---";
                case "funds", "members" -> "0";
                default -> null;
            };
        }
        Guild g = b.get(n - 1);
        return switch (field) {
            case "name" -> g.name();
            case "funds" -> String.format("%.0f", g.fundsTotal());
            case "members" -> String.valueOf(g.members().size());
            default -> null;
        };
    }
}
