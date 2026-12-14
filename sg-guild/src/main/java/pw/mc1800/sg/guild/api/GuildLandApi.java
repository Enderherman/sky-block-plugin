package pw.mc1800.sg.guild.api;

import java.util.UUID;
import org.bukkit.Location;

/**
 * 给别的插件用的只读接口（1.1.1 起）：通过 Bukkit 服务管理器拿到
 * {@code getServer().getServicesManager().load(GuildLandApi.class)}。
 * 只能在主线程调用。
 */
public interface GuildLandApi {

    /** 这个位置属于哪个公会（在已开放的边长范围内、没有冻结）；不是公会地返回 -1。 */
    int guildIdAt(Location loc);

    /** 玩家所在公会 id，没有公会返回 -1。 */
    int guildIdOf(UUID player);

    /** 玩家在公会里的职位：MEMBER / ELITE / VICE / LEADER，没有公会返回 null。 */
    String roleOf(UUID player);

    /** 公会名，公会不存在返回 null。 */
    String guildName(int guildId);
}
