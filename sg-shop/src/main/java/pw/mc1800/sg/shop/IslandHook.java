package pw.mc1800.sg.shop;

import org.bukkit.entity.Player;
import world.bentobox.bentobox.BentoBox;

/** 只有 BentoBox 启用时才会加载这个类。 */
final class IslandHook {

    private IslandHook() {
    }

    /** 玩家脚下是不是自己（或自己所在岛队）的岛。 */
    static boolean onOwnIsland(Player p) {
        return BentoBox.getInstance().getIslands().getIslandAt(p.getLocation())
                .map(i -> i.getMemberSet().contains(p.getUniqueId()))
                .orElse(false);
    }
}
