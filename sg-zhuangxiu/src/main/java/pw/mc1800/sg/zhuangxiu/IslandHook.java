package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.api.user.User;
import world.bentobox.bentobox.lists.Flags;

/** 只有装了 BentoBox 才会加载。岛屿世界里要有这座岛的「盔甲架」权限；岛外的海和虚空不让动。 */
final class IslandHook {

    private IslandHook() {
    }

    static boolean canUse(Player p, Location l) {
        BentoBox bento = BentoBox.getInstance();
        return !bento.getIWM().inWorld(l) || bento.getIslandsManager().getProtectedIslandAt(l)
                .map(i -> i.isAllowed(User.getInstance(p), Flags.ARMOR_STAND)).orElse(false);
    }
}
