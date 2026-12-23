package pw.mc1800.sg.guild;

import org.bukkit.Location;
import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.database.objects.Island;

import java.util.UUID;

/** 空岛区：查某个位置是谁的岛。单独一个类：没装 BentoBox 的区不会加载它。 */
final class IslandHook {

    private IslandHook() {
    }

    /** 这个位置所在岛的岛主；不在岛的保护范围里或没有岛主返回 null。 */
    static UUID owner(Location l) {
        Island i = BentoBox.getInstance().getIslands().getProtectedIslandAt(l).orElse(null);
        return i == null ? null : i.getOwner();
    }

    /** 玩家是不是站在自己当岛主或岛员的岛上。 */
    static boolean onOwn(Location l, UUID player) {
        return BentoBox.getInstance().getIslands().getProtectedIslandAt(l)
                .map(i -> i.getMemberSet().contains(player)).orElse(false);
    }
}
