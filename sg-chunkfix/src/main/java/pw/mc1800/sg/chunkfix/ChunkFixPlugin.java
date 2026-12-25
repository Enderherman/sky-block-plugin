package pw.mc1800.sg.chunkfix;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** 每隔几秒找一遍卡死的区块，连续两次都卡着才动手。 */
public final class ChunkFixPlugin extends JavaPlugin {
    private static final int MAX_TRIES = 5;

    private ChunkSystem system;
    private boolean rescue;
    /** 卡着的区块 → 已经试过几次（0 = 第一次看到）。 */
    private Map<Object, Integer> seen = new IdentityHashMap<>();
    private int found, saved;
    private volatile long lastNanos;
    private volatile boolean broken;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        rescue = getConfig().getBoolean("rescue", true);
        try {
            system = new ChunkSystem(Bukkit.getWorlds().getFirst());
        } catch (ReflectiveOperationException | RuntimeException e) {
            getLogger().warning("这个 Paper 版本的区块系统对不上，插件不工作：" + e);
            return;
        }
        long period = Math.max(1, getConfig().getInt("check-seconds", 2)) * 20L;
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::scan, period, period);
        getLogger().info("区块救援已开启" + (rescue ? "" : "（只记录，不救）"));
    }

    /** 异步线程：只读地找，不占主线程；要动手的交给主线程。 */
    private void scan() {
        long start = System.nanoTime();
        Map<World, List<Object>> suspects = new HashMap<>();
        try {
            for (World world : Bukkit.getWorlds()) {
                List<Object> list = system.suspects(world);
                if (!list.isEmpty()) suspects.put(world, list);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            stop(e);
            return;
        }
        lastNanos = System.nanoTime() - start;
        if (isEnabled()) Bukkit.getScheduler().runTask(this, () -> check(suspects));
    }

    private void check(Map<World, List<Object>> suspects) {
        Map<Object, Integer> now = new IdentityHashMap<>();
        try {
            for (var e : suspects.entrySet()) {
                for (Object h : e.getValue()) now.put(h, handle(e.getKey(), h));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            stop(e);
        }
        seen = now;
    }

    private void stop(Exception e) {
        getLogger().log(Level.WARNING, "检查区块时出错，已停止检查", e);
        Bukkit.getScheduler().cancelTasks(this);
        broken = true;
    }

    private int handle(World world, Object h) throws ReflectiveOperationException {
        Integer before = seen.get(h);
        if (before == null) return 0;
        if (before == 0) {
            found++;
            getLogger().info("区块卡死：" + world.getName() + " " + system.x(h) + "," + system.z(h)
                    + "（坐标 " + system.x(h) * 16 + "," + system.z(h) * 16 + "）" + (rescue ? "，重新安排生成" : ""));
        }
        if (rescue && before < MAX_TRIES && system.rescue(world, h) && before == 0) saved++;
        return before + 1;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        sender.sendMessage(system == null || broken ? "区块救援没有在工作，看开服日志"
                : "开服以来卡死 " + found + " 个，重新安排 " + saved + " 个；现在还卡着 "
                        + seen.values().stream().filter(tries -> tries > 0).count()
                        + " 个；检查一次 " + lastNanos / 1000 + " 微秒（不占主线程）");
        return true;
    }
}
