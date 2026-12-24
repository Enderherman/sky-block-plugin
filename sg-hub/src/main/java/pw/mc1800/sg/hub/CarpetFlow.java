package pw.mc1800.sg.hub;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 流水灯地毯：沿配置的路径把地毯颜色定时往前挪一格，像机箱 RGB 灯条。
 * 只改路径上本来就是地毯的方块（被拆掉/换成别的方块就跳过），世界里没人或区块没加载时不动。
 */
final class CarpetFlow {

    private final HubPlugin plugin;
    private BukkitTask task;
    private String worldName;
    private final List<int[]> path = new ArrayList<>();
    private final List<Material> colors = new ArrayList<>();
    private int direction = 1;
    private long step;

    CarpetFlow(HubPlugin plugin) {
        this.plugin = plugin;
    }

    void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    String summary() {
        return task == null ? "流水灯地毯 关" : "流水灯地毯 " + path.size() + " 格";
    }

    void load(ConfigurationSection c) {
        stop();
        path.clear();
        colors.clear();
        step = 0;
        if (c == null || !c.getBoolean("enabled", false)) {
            return;
        }
        worldName = c.getString("world", "lobby");
        direction = c.getBoolean("reverse", false) ? -1 : 1;
        for (String name : c.getStringList("colors")) {
            Material m = Material.matchMaterial(name.toUpperCase(Locale.ROOT).endsWith("_CARPET") ? name : name + "_CARPET");
            if (m == null || !Tag.WOOL_CARPETS.isTagged(m)) {
                plugin.getLogger().warning("carpet-flow.colors 不认识的颜色：" + name);
                continue;
            }
            colors.add(m);
        }
        // 路径：按顺序连接各个拐点（同一行/列或斜线都行），拐点重复的格子只算一次
        Set<String> seen = new LinkedHashSet<>();
        int[] prev = null;
        for (String s : c.getStringList("path")) {
            int[] p = parse(s);
            if (p == null) {
                plugin.getLogger().warning("carpet-flow.path 坐标格式要写成 \"x y z\"：" + s);
                continue;
            }
            if (prev == null) {
                add(p, seen);
            } else {
                int n = Math.max(Math.abs(p[0] - prev[0]), Math.max(Math.abs(p[1] - prev[1]), Math.abs(p[2] - prev[2])));
                for (int i = 1; i <= n; i++) {
                    add(new int[]{prev[0] + Integer.signum(p[0] - prev[0]) * Math.min(i, Math.abs(p[0] - prev[0])),
                            prev[1] + Integer.signum(p[1] - prev[1]) * Math.min(i, Math.abs(p[1] - prev[1])),
                            prev[2] + Integer.signum(p[2] - prev[2]) * Math.min(i, Math.abs(p[2] - prev[2]))}, seen);
                }
            }
            prev = p;
        }
        if (path.isEmpty() || colors.size() < 2) {
            plugin.getLogger().warning("carpet-flow 没有路径或颜色少于 2 种，流水灯不启动");
            return;
        }
        long interval = Math.max(1, c.getLong("interval-ticks", 4));
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, interval, interval);
    }

    private void add(int[] p, Set<String> seen) {
        if (seen.add(p[0] + "," + p[1] + "," + p[2])) {
            path.add(p);
        }
    }

    private static int[] parse(String s) {
        String[] a = s.trim().split("[\\s,]+");
        if (a.length != 3) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void tick() {
        World w = plugin.getServer().getWorld(worldName);
        if (w == null || w.getPlayers().isEmpty()) {
            return;
        }
        step++;
        int n = colors.size();
        for (int i = 0; i < path.size(); i++) {
            int[] p = path.get(i);
            if (!w.isChunkLoaded(p[0] >> 4, p[2] >> 4)) {
                continue;
            }
            Block b = w.getBlockAt(p[0], p[1], p[2]);
            if (!Tag.WOOL_CARPETS.isTagged(b.getType())) {
                continue;
            }
            Material want = colors.get((int) Math.floorMod(i - direction * step, (long) n));
            if (b.getType() != want) {
                b.setType(want, false);
            }
        }
    }
}
