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
        int pos = second % s.tipInterval();
        second++;
        if (pos == 0) {
            index++;
        }
        if (index < 0) {
            return;
        }
        boolean showTips = pos < s.tipStay();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            // 没登录（AuthMe）的人一直显示 before-login-messages；登录后按间隔轮播 messages
            boolean logged = AuthHook.loggedIn(p);
            List<String> msgs = logged ? s.tipMessages() : s.tipBeforeLogin();
            if (!msgs.isEmpty() && (showTips || !logged)) {
                p.sendActionBar(Text.of(p, msgs.get(index % msgs.size())));
            }
        }
    }
}
