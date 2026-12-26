package pw.mc1800.sg.yu;

import dev.aurelium.auraskills.api.event.skill.XpGainEvent;
import dev.aurelium.auraskills.api.skill.Skills;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/** 沼泽和丛林的钓鱼经验加成。单独一个类：没装 AuraSkills 时不会加载它。 */
final class AuraHook implements Listener {

    private final YuPlugin plugin;

    AuraHook(YuPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onXp(XpGainEvent e) {
        double bonus = Skills.FISHING.equals(e.getSkill()) ? plugin.xpBonus(e.getPlayer()) : 0;
        if (bonus > 0) {
            e.setAmount(e.getAmount() * (1 + bonus));
        }
    }
}
