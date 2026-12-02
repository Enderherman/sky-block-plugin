package pw.mc1800.sg.common.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.Executor;

/** 把异步结果切回主线程：{@code future.thenAcceptAsync(x -> ..., Sync.main(plugin))}。 */
public final class Sync {

    private Sync() {
    }

    public static Executor main(Plugin plugin) {
        return task -> {
            if (!plugin.isEnabled()) {
                return; // 关服过程中丢弃，避免 IllegalPluginAccessException
            }
            if (Bukkit.isPrimaryThread()) {
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
        };
    }
}
