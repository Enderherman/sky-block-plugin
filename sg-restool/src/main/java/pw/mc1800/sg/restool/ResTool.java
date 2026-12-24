package pw.mc1800.sg.restool;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import com.bekvon.bukkit.residence.protection.FlagPermissions;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Console-only helper: creates server-owned Residence lands by coordinates and sets their flags.
 * /sgres create <name> <world> <x1> <y1> <z1> <x2> <y2> <z2>
 * /sgres flag <name> <flag> <true|false|remove>
 * /sgres info <name>
 */
public final class ResTool extends JavaPlugin {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (sender instanceof org.bukkit.entity.Player) {
            sender.sendMessage("console only");
            return true;
        }
        Residence r = Residence.getInstance();
        if (a.length == 0) { sender.sendMessage("usage: sgres create|flag|info"); return true; }
        try {
            switch (a[0].toLowerCase()) {
                case "create" -> {
                    if (a.length != 9) { sender.sendMessage("usage: sgres create <name> <world> x1 y1 z1 x2 y2 z2"); return true; }
                    World w = Bukkit.getWorld(a[2]);
                    if (w == null) { sender.sendMessage("ERR no world " + a[2]); return true; }
                    if (r.getResidenceManager().getByName(a[1]) != null) { sender.sendMessage("ERR exists " + a[1]); return true; }
                    Location l1 = new Location(w, Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5]));
                    Location l2 = new Location(w, Integer.parseInt(a[6]), Integer.parseInt(a[7]), Integer.parseInt(a[8]));
                    boolean ok = r.getResidenceManager().addResidence(a[1], r.getServerLandName(), l1, l2);
                    ClaimedResidence res = r.getResidenceManager().getByName(a[1]);
                    if (res != null && !res.isServerLand()) {
                        res.getPermissions().setOwner(r.getServerUUID(), false);
                    }
                    sender.sendMessage("create " + a[1] + " ok=" + ok + " found=" + (res != null) + (res != null ? " server=" + res.isServerLand() : ""));
                }
                case "flag" -> {
                    if (a.length != 4) { sender.sendMessage("usage: sgres flag <name> <flag> <true|false|remove>"); return true; }
                    ClaimedResidence res = r.getResidenceManager().getByName(a[1]);
                    if (res == null) { sender.sendMessage("ERR no residence " + a[1]); return true; }
                    FlagPermissions.FlagState st = switch (a[3].toLowerCase()) {
                        case "true" -> FlagPermissions.FlagState.TRUE;
                        case "false" -> FlagPermissions.FlagState.FALSE;
                        default -> FlagPermissions.FlagState.NEITHER;
                    };
                    boolean ok = res.getPermissions().setFlag(a[2], st);
                    sender.sendMessage("flag " + a[1] + " " + a[2] + "=" + a[3] + " ok=" + ok);
                }
                case "info" -> {
                    if (a.length != 2) { sender.sendMessage("usage: sgres info <name>"); return true; }
                    ClaimedResidence res = r.getResidenceManager().getByName(a[1]);
                    if (res == null) { sender.sendMessage("ERR no residence " + a[1]); return true; }
                    StringBuilder sb = new StringBuilder();
                    sb.append(a[1]).append(" world=").append(res.getPermissions().getWorldName())
                      .append(" owner=").append(res.getPermissions().getOwner())
                      .append(" server=").append(res.isServerLand());
                    for (CuboidArea c : res.getAreaArray()) {
                        sb.append(" area=").append(c.getLowVector()).append("..").append(c.getHighVector());
                    }
                    sb.append(" flags=").append(res.getPermissions().listFlags());
                    sender.sendMessage(sb.toString());
                }
                default -> sender.sendMessage("unknown");
            }
        } catch (Exception e) {
            sender.sendMessage("ERR " + e);
            getLogger().warning("sgres failed: " + e);
        }
        return true;
    }
}
