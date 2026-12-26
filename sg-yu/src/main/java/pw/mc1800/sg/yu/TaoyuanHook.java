package pw.mc1800.sg.yu;

import org.bukkit.Bukkit;
import pw.mc1800.sg.taoyuan.TaoyuanPlugin;

/** 问共建插件某一座楼盖好没有。 */
final class TaoyuanHook {

    private TaoyuanHook() {
    }

    static boolean opened(String id) {
        return Bukkit.getPluginManager().getPlugin("SG-Taoyuan") instanceof TaoyuanPlugin t && t.isEnabled() && t.opened(id);
    }
}
