package pw.mc1800.sg.guild;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Member;

/** %sg_guild_name% %sg_guild_tag% %sg_guild_role% %sg_guild_level% %sg_guild_funds% %sg_guild_members% */
final class GuildExpansion extends PlaceholderExpansion {

    private final GuildPlugin plugin;

    GuildExpansion(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "sg_guild";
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
        Member m = plugin.manager().member(player.getUniqueId());
        Guild g = m == null ? null : plugin.manager().guild(m.guildId());
        if (g == null) {
            return switch (params) {
                case "name", "tag", "role" -> plugin.messages().raw("placeholder.none");
                case "level", "funds", "members" -> "0";
                default -> null;
            };
        }
        return switch (params) {
            case "name" -> g.name();
            case "tag" -> g.displayTag();
            case "role" -> plugin.service().roleName(m.role());
            case "level" -> String.valueOf(g.level());
            case "funds" -> String.format("%.0f", g.funds());
            case "members" -> String.valueOf(g.members().size());
            default -> null;
        };
    }
}
