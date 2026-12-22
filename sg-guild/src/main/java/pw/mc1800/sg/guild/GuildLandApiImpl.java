package pw.mc1800.sg.guild;

import java.util.UUID;
import org.bukkit.Location;
import pw.mc1800.sg.guild.api.GuildLandApi;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;

/** {@link GuildLandApi} 的实现：只读内存里的数据，不碰数据库。 */
final class GuildLandApiImpl implements GuildLandApi {

    private final GuildManager manager;

    GuildLandApiImpl(GuildManager manager) {
        this.manager = manager;
    }

    @Override
    public int guildIdAt(Location loc) {
        if (loc == null) {
            return -1;
        }
        Land land = manager.landAt(loc);
        if (land == null || land.frozen() || manager.guild(land.guildId()) == null) {
            return -1;
        }
        return land.guildId();
    }

    @Override
    public int guildIdOf(UUID player) {
        Member m = player == null ? null : manager.member(player);
        return m == null ? -1 : m.guildId();
    }

    @Override
    public String roleOf(UUID player) {
        Member m = player == null ? null : manager.member(player);
        return m == null ? null : m.role().name();
    }

    @Override
    public String guildName(int guildId) {
        Guild g = manager.guild(guildId);
        return g == null ? null : g.name();
    }
}
