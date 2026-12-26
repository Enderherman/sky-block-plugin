package pw.mc1800.sg.yu;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import pw.mc1800.sg.quest.QuestPlugin;

/** 把鱼的长度报给 SG-Quest 的钓鱼大赛。单独一个类：没装 SG-Quest 时不会加载它。 */
final class QuestHook {
    private QuestHook() {
    }

    private static QuestPlugin quest() {
        return (QuestPlugin) Bukkit.getPluginManager().getPlugin("SG-Quest");
    }

    static void caught(Player p, String zone, String fish, double cm) {
        quest().fishCaught(p, zone, fish, cm);
    }

    /** 今晚比哪种水域。 */
    static String zone() {
        return quest().fishZone();
    }
}
