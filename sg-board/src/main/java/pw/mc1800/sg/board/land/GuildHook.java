package pw.mc1800.sg.board.land;

import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import pw.mc1800.sg.guild.api.GuildLandApi;

/** 公会世界：SG-Guild 1.1.1 的 GuildLandApi，脚下要是自己公会的公会地（已开放、没冻结）。 */
public final class GuildHook implements LandHook {

    private static final List<String> ROLES = List.of("MEMBER", "ELITE", "VICE", "LEADER");

    private final List<String> worlds;
    private final String minRole;

    public GuildHook(List<String> worlds, String minRole) {
        this.worlds = worlds;
        this.minRole = minRole;
    }

    /** SG-Guild 太旧（没有接口）时返回 null。 */
    public static GuildHook create(List<String> worlds, String minRole) {
        if (Bukkit.getServicesManager().load(GuildLandApi.class) == null) {
            return null;
        }
        return new GuildHook(worlds, minRole);
    }

    private static GuildLandApi api() {
        return Bukkit.getServicesManager().load(GuildLandApi.class);
    }

    @Override
    public String name() {
        return "SG-Guild";
    }

    @Override
    public boolean handles(String world) {
        return worlds.contains(world);
    }

    private String why(UUID who, Location loc) {
        GuildLandApi api = api();
        if (api == null) {
            return "公会插件没有加载";
        }
        int here = api.guildIdAt(loc);
        if (here < 0) {
            return "这里不是公会地（或者还没开放、已冻结）";
        }
        int mine = api.guildIdOf(who);
        if (mine != here) {
            return "这里不是你公会的地";
        }
        String role = api.roleOf(who);
        if (ROLES.indexOf(role) < ROLES.indexOf(minRole)) {
            return "你在公会里的职位不够，不能设传送点";
        }
        return null;
    }

    @Override
    public Claim claim(Player owner, Location here) {
        String why = why(owner.getUniqueId(), here);
        if (why != null) {
            return Claim.deny(why);
        }
        String gname = api().guildName(api().guildIdAt(here));
        return new Claim(true, null, here, "feet", null, null,
                "公会世界 " + gname + " (" + here.getBlockX() + ", " + here.getBlockY() + ", " + here.getBlockZ() + ")");
    }

    @Override
    public TpCheck check(UUID owner, String world, Location stored, String resUuid, String resName, Player visitor) {
        if (stored == null) {
            return TpCheck.bad("世界没加载");
        }
        String why = why(owner, stored);
        return why == null ? TpCheck.ok(stored) : TpCheck.bad(why.startsWith("这里不是你") ? "你已不在这个公会" : why);
    }
}
