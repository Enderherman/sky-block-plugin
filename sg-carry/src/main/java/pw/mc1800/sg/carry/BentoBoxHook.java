package pw.mc1800.sg.carry;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.api.flags.Flag;
import world.bentobox.bentobox.api.flags.FlagListener;
import world.bentobox.bentobox.managers.RanksManager;

/** BentoBox 岛屿设置里加一项「抱起生物」（SG_PICKUP_MOBS），默认岛员及以上能抱。 */
final class BentoBoxHook {

    static final String FLAG_ID = "SG_PICKUP_MOBS";
    private static Flag flag;
    private static Checker checker;

    private BentoBoxHook() {
    }

    static void register(CarryPlugin plugin) {
        checker = new Checker();
        flag = new Flag.Builder(FLAG_ID, Material.LEAD)
                .type(Flag.Type.PROTECTION)
                .defaultRank(RanksManager.MEMBER_RANK)
                .mode(Flag.Mode.BASIC)
                .build();
        if (!BentoBox.getInstance().getFlagsManager().registerFlag(flag)) {
            plugin.getLogger().warning("岛屿设置 " + FLAG_ID + " 已存在，沿用已有的");
            flag = BentoBox.getInstance().getFlagsManager().getFlag(FLAG_ID).orElse(flag);
        }
        hooked = true;
    }

    private static boolean hooked;

    static boolean hooked() {
        return hooked;
    }

    /** 是否 BentoBox 的游戏世界（daoyu 及其下界/末地）。 */
    static boolean isGameWorld(Location loc) {
        return BentoBox.getInstance().getIWM().inWorld(loc);
    }

    /** 检查并在不允许时取消事件（BentoBox 自己会发「受保护」提示）。 */
    static boolean check(Event e, Player p, Location loc) {
        return checker.checkIsland(e, p, loc, flag);
    }

    private static final class Checker extends FlagListener {
    }
}
