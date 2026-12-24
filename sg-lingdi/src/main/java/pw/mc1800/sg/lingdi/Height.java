package pw.mc1800.sg.lingdi;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import com.bekvon.bukkit.residence.protection.ResidenceManager;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;

/**
 * 下界领地补到顶。Residence 的 netherHeight 以前是 128，只圈到基岩顶，上面 129~255 没有保护也不能飞。
 * 开服时把领地世界里不到顶的下界领地抬到能放方块的最高处；只改高度，不动长宽、不扣钱。子领地不动。
 */
final class Height {

    private Height() {
    }

    static void raise(LingdiPlugin plugin) {
        ResidenceManager rm = Residence.getInstance().getResidenceManager();
        List<String> worlds = plugin.getConfig().getStringList("fly.worlds");
        int done = 0;
        for (ClaimedResidence r : List.copyOf(rm.getResidences().values())) {
            World w = Bukkit.getWorld(r.getWorldName());
            if (w == null || w.getEnvironment() != World.Environment.NETHER || !worlds.contains(w.getName())
                    || r.getParent() != null) {
                continue;
            }
            int top = w.getMaxHeight() - 1;
            for (CuboidArea a : r.getAreaArray()) {
                Vector high = a.getHighVector();
                if (high.getBlockY() >= top) {
                    continue;
                }
                int old = high.getBlockY();
                Vector raised = high.clone().setY(top);
                CuboidArea want = new CuboidArea(a.getLowVector().toLocation(w), raised.toLocation(w));
                String hit = rm.checkAreaCollision(want, r);
                if (hit != null) {
                    plugin.getLogger().warning("下界领地 " + r.getResidenceName() + " 上面有别的领地 " + hit + "，没有补高");
                    continue;
                }
                a.setHighVector(raised);
                done++;
                plugin.getLogger().info("下界领地 " + r.getResidenceName() + "（" + r.getOwner() + "）高度从 " + old + " 补到 " + top);
            }
        }
        if (done > 0) {
            plugin.getLogger().info("下界领地补高完成：" + done + " 块");
        }
    }

    /** 站在最高一层方块上、或飞得比世界顶还高时，按这一列最高处的领地算。 */
    static Location inWorld(Location loc) {
        World w = loc.getWorld();
        double y = Math.clamp(loc.getY(), w.getMinHeight(), w.getMaxHeight() - 1);
        if (y == loc.getY()) {
            return loc;
        }
        Location l = loc.clone();
        l.setY(y);
        return l;
    }
}
