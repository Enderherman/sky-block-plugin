package pw.mc1800.sg.yu;

import io.lumine.mythic.bukkit.MythicBukkit;
import org.bukkit.inventory.ItemStack;

/** 单独放一个类，MythicMobs 没装时不会加载到这些类。 */
final class MythicHook {
    private MythicHook() {
    }

    static ItemStack make(String type) {
        return MythicBukkit.inst().getItemManager().getItemStack(type);
    }
}
