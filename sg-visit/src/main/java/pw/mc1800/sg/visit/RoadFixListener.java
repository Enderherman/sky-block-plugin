package pw.mc1800.sg.visit;

import com.plotsquared.core.location.Location;
import com.plotsquared.core.plot.PlotArea;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

/**
 * 地皮世界的路：PlotSquared 生成时整列都是草径（从最底下到路面），地下大量草径让客户端卡。
 * 区块加载（含新生成）时，把公路列里路面以下的草径换成泥土，路面那层不动；只换草径，墙下石砖等不碰。
 * 处理过的区块打 PDC 标记，之后不再扫。每 tick 最多处理 chunks-per-tick 个区块。（用户 12-20 要求）
 */
final class RoadFixListener implements Listener {

    private final VisitPlugin plugin;
    private final NamespacedKey doneKey;
    private final ArrayDeque<long[]> queue = new ArrayDeque<>(); // {worldIndex, x, z}
    private final List<String> worlds = new ArrayList<>();
    private int topY;
    private int perTick;
    private BukkitTask task;
    long fixedChunks;
    long fixedBlocks;

    RoadFixListener(VisitPlugin plugin) {
        this.plugin = plugin;
        this.doneKey = new NamespacedKey(plugin, "roadfix_v1");
    }

    void load() {
        worlds.clear();
        worlds.addAll(plugin.getConfig().getStringList("road-fix.worlds"));
        topY = plugin.getConfig().getInt("road-fix.road-top-y", 64);
        perTick = Math.max(1, plugin.getConfig().getInt("road-fix.chunks-per-tick", 2));
        if (!plugin.getConfig().getBoolean("road-fix.enabled", true)) {
            worlds.clear();
        }
        // 已经加载着的区块也排上队
        for (String name : worlds) {
            World w = plugin.getServer().getWorld(name);
            if (w != null) {
                for (Chunk c : w.getLoadedChunks()) {
                    enqueue(c);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent e) {
        enqueue(e.getChunk());
    }

    private void enqueue(Chunk c) {
        int wi = worlds.indexOf(c.getWorld().getName());
        if (wi < 0 || c.getPersistentDataContainer().has(doneKey, PersistentDataType.BYTE)) {
            return;
        }
        queue.add(new long[] {wi, c.getX(), c.getZ()});
        if (task == null) {
            task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        }
    }

    private void tick() {
        for (int n = 0; n < perTick; n++) {
            long[] q = queue.poll();
            if (q == null) {
                task.cancel();
                task = null;
                return;
            }
            World w = plugin.getServer().getWorld(worlds.get((int) q[0]));
            if (w == null || !w.isChunkLoaded((int) q[1], (int) q[2])) {
                continue; // 已经卸载：下次加载再处理
            }
            fix(w, w.getChunkAt((int) q[1], (int) q[2]));
        }
    }

    private void fix(World w, Chunk c) {
        if (c.getPersistentDataContainer().has(doneKey, PersistentDataType.BYTE)) {
            return;
        }
        ChunkSnapshot snap = c.getChunkSnapshot(false, false, false);
        int minY = w.getMinHeight();
        int bx = c.getX() << 4;
        int bz = c.getZ() << 4;
        String wn = w.getName();
        int changed = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                // 先用快照看这一列路面下有没有草径，没有就不用问 PlotSquared
                int first = Integer.MIN_VALUE;
                for (int y = minY; y < topY; y++) {
                    if (snap.getBlockType(x, y, z) == Material.DIRT_PATH) {
                        first = y;
                        break;
                    }
                }
                if (first == Integer.MIN_VALUE || !isRoad(wn, bx + x, topY, bz + z)) {
                    continue;
                }
                for (int y = first; y < topY; y++) {
                    if (snap.getBlockType(x, y, z) == Material.DIRT_PATH) {
                        c.getBlock(x, y, z).setType(Material.DIRT, false);
                        changed++;
                    }
                }
            }
        }
        c.getPersistentDataContainer().set(doneKey, PersistentDataType.BYTE, (byte) 1);
        fixedChunks++;
        fixedBlocks += changed;
    }

    /** PlotSquared 里不属于任何一块地皮的位置就是路（合并掉的路算地皮内部，不碰玩家建筑）。 */
    private static boolean isRoad(String world, int x, int y, int z) {
        Location loc = Location.at(world, x, y, z);
        PlotArea area = loc.getPlotArea();
        return area != null && area.getPlot(loc) == null; // 合并后的路算地皮，不动
    }

    int queued() {
        return queue.size();
    }
}
