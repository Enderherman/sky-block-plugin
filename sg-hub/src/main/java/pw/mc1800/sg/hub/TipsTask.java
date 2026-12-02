package pw.mc1800.sg.hub;

import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;

/** 动作栏轮播：每 interval 秒换一条，显示 stay 秒（动作栏约 2 秒消失，所以每秒重发）。 */
final class TipsTask extends BukkitRunnable {

    private final HubPlugin plugin;
    private int second;
    private int index = -1;

    TipsTask(HubPlugin plugin) {
        this.plugin = plugin;
    }

    BukkitTask start() {
        return runTaskTimer(plugin, 20L, 20L);
    }

    @Override
    public void run() {
        HubSettings s = plugin.settings();
        List<String> msgs = s.tipMessages();
        if (msgs.isEmpty()) {
            return;
        }
        int pos = second % s.tipInterval();
        second++;
        if (pos == 0) {
            index = (index + 1) % msgs.size();
        }
        if (index < 0 || pos >= s.tipStay()) {
            return;
        }
        String msg = msgs.get(index % msgs.size());
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            p.sendActionBar(Text.of(p, msg));
        }
    }
}
