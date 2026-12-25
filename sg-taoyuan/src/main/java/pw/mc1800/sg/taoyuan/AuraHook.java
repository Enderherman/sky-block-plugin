package pw.mc1800.sg.taoyuan;

import dev.aurelium.auraskills.api.AuraSkillsBukkit;
import dev.aurelium.auraskills.api.event.skill.XpGainEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** 完工后的全服技能经验加成。单独一个类：没装 AuraSkills 时不会加载它。 */
final class AuraHook implements Listener {

    private final TaoyuanPlugin plugin;

    AuraHook(TaoyuanPlugin plugin) {
        this.plugin = plugin;
    }

    /** 这个方块是不是玩家自己放的（放下去再砍不算采集）。 */
    static boolean placed(org.bukkit.block.Block b) {
        return AuraSkillsBukkit.get().getRegions().isPlacedBlock(b);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onXp(XpGainEvent e) {
        double bonus = plugin.project().xpBonus() + plugin.bath().xp(e.getPlayer());
        if (bonus > 0) {
            e.setAmount(e.getAmount() * (1 + bonus));
        }
    }
}
