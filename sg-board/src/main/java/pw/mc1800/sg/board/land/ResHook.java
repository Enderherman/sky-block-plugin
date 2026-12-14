package pw.mc1800.sg.board.land;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.containers.Flags;
import com.bekvon.bukkit.residence.event.ResidenceDeleteEvent;
import com.bekvon.bukkit.residence.event.ResidenceOwnerChangeEvent;
import com.bekvon.bukkit.residence.event.ResidenceRenameEvent;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.FlagPermissions.FlagCombo;
import com.bekvon.bukkit.residence.protection.ResidenceManager;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.util.Vector;

/**
 * 领地世界：Residence 领地，只认领地（和最外层领地）的主人；服务器的地（禁圈区）不行。
 * 只有装了 Residence 才会加载这个类。
 */
public final class ResHook implements LandHook, Listener {

    /** 领地删了、换主人、改名时通知公告栏。 */
    public interface Callback {
        void residenceGone(String resUuid, String reason);

        void residenceRenamed(String resUuid, String newName);
    }

    private final List<String> worlds;
    private final boolean tpMode;
    private final boolean requireTpFlag;
    private final Callback callback;

    public ResHook(List<String> worlds, boolean tpMode, boolean requireTpFlag, Callback callback) {
        this.worlds = worlds;
        this.tpMode = tpMode;
        this.requireTpFlag = requireTpFlag;
        this.callback = callback;
    }

    private static ResidenceManager manager() {
        return Residence.getInstance().getResidenceManager();
    }

    @Override
    public String name() {
        return "Residence";
    }

    @Override
    public boolean handles(String world) {
        return worlds.contains(world);
    }

    /** 领地传送点（店主自己 /res tpset 过的），没设过返回 null。 */
    private static Location tpLoc(ClaimedResidence res) {
        Vector v = res.tpLoc;
        if (v == null) {
            return null;
        }
        World w = Bukkit.getWorld(res.getWorldName());
        if (w == null) {
            return null;
        }
        float pitch = 0;
        float yaw = 0;
        if (res.PitchYaw != null) {
            pitch = (float) res.PitchYaw.getX();
            yaw = (float) res.PitchYaw.getY();
        }
        return new Location(w, v.getX(), v.getY(), v.getZ(), yaw, pitch);
    }

    @Override
    public Claim claim(Player owner, Location here) {
        ClaimedResidence res = manager().getByLoc(here);
        if (res == null) {
            return Claim.deny("这里是野外，传送点只能设在你自己的领地里");
        }
        ClaimedResidence top = res.getTopParent();
        if (top.isServerLand() || res.isServerLand()) {
            return Claim.deny("这里是服务器的地（禁圈区）");
        }
        UUID me = owner.getUniqueId();
        if (!res.isOwner(me) || !top.isOwner(me)) {
            return Claim.deny("这块领地不是你的");
        }
        if (requireTpFlag && !res.getPermissions().has(Flags.tp, FlagCombo.TrueOrNone)) {
            return Claim.deny("你的领地没开放传送，先输入 /res set " + res.getResidenceName() + " tp true");
        }
        Location warp;
        if (tpMode) {
            warp = tpLoc(res);
            if (warp == null) {
                return Claim.deny("先站在店门口输入 /res tpset，设好领地传送点");
            }
            if (!res.containsLoc(warp)) {
                return Claim.deny("领地传送点不在领地里了，重新 /res tpset");
            }
        } else {
            warp = here;
        }
        return new Claim(true, null, warp, tpMode ? "res" : "feet", res.getUniqueId().toString(),
                res.getResidenceName(), "领地世界 · 领地 " + res.getResidenceName() + " 的传送点 ("
                        + warp.getBlockX() + ", " + warp.getBlockY() + ", " + warp.getBlockZ() + ")");
    }

    /** 按名字找，名字对不上就按 UUID 把全部领地翻一遍（改名事件漏掉的情况）。 */
    private static ClaimedResidence find(String resUuid, String resName) {
        if (resUuid == null) {
            return null;
        }
        if (resName != null) {
            ClaimedResidence r = manager().getByName(resName);
            if (r != null && resUuid.equals(r.getUniqueId().toString())) {
                return r;
            }
        }
        for (ClaimedResidence r : manager().getResidences().values()) {
            if (r != null && resUuid.equals(r.getUniqueId().toString())) {
                return r;
            }
        }
        return null;
    }

    @Override
    public TpCheck check(UUID owner, String world, Location stored, String resUuid, String resName, Player visitor) {
        ClaimedResidence res = find(resUuid, resName);
        if (res == null) {
            return TpCheck.bad("领地已经没了");
        }
        ClaimedResidence top = res.getTopParent();
        if (top.isServerLand() || !top.isOwner(owner) || !res.isOwner(owner)) {
            return TpCheck.bad("领地换了主人");
        }
        if (requireTpFlag && !res.getPermissions().has(Flags.tp, FlagCombo.TrueOrNone)) {
            return TpCheck.bad("店主关了领地传送");
        }
        if (!visitor.getUniqueId().equals(owner)
                && (!res.getPermissions().playerHas(visitor, Flags.tp, FlagCombo.TrueOrNone)
                || !res.getPermissions().playerHas(visitor, Flags.move, FlagCombo.TrueOrNone))) {
            return TpCheck.unwelcome();
        }
        Location target;
        if (tpMode) {
            target = tpLoc(res);
            if (target == null || !res.containsLoc(target)) {
                return TpCheck.bad("领地传送点没设");
            }
        } else {
            target = stored;
            if (target == null || !res.containsLoc(target)) {
                return TpCheck.bad("传送点不在领地里了");
            }
        }
        return new TpCheck(TpCheck.Result.OK, null, target, res.getResidenceName());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDelete(ResidenceDeleteEvent e) {
        ClaimedResidence r = e.getResidence();
        if (r != null) {
            callback.residenceGone(r.getUniqueId().toString(), "领地已删除");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOwner(ResidenceOwnerChangeEvent e) {
        ClaimedResidence r = e.getResidence();
        if (r != null) {
            callback.residenceGone(r.getUniqueId().toString(), "领地换了主人");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRename(ResidenceRenameEvent e) {
        ClaimedResidence r = e.getResidence();
        if (r != null) {
            callback.residenceRenamed(r.getUniqueId().toString(), e.getNewResidenceName());
        }
    }
}
