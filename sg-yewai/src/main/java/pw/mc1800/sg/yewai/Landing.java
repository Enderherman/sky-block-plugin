package pw.mc1800.sg.yewai;

import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** 陨石和空投落在地上的方块：找落点、摆上、收走。摆了什么记在 placed.yml，服务器中途关掉，下次开服也会收干净。 */
final class Landing implements Listener {

    private record Placed(Material now, BlockData before) {
    }

    private final YewaiPlugin plugin;
    private final File file;
    private final Map<Location, Placed> placed = new LinkedHashMap<>();
    private Location core;
    private Location ticket;

    Landing(YewaiPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "placed.yml");
    }

    /** 上次没收走的方块（崩服、断电）收掉。 */
    void recover() {
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = SafeYaml.load(file, plugin.getLogger());
        World w = Bukkit.getWorld(y.getString("world", ""));
        if (w == null) {
            file.delete();
            return;
        }
        List<String> blocks = y.getStringList("blocks");
        w.getChunkAtAsync(y.getInt("cx"), y.getInt("cz"), true).thenAccept(ch -> {
            for (String s : blocks) {
                String[] a = s.split(";", 5);
                Block b = w.getBlockAt(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                if (b.getType() == Material.matchMaterial(a[3])) {
                    b.setBlockData(Bukkit.createBlockData(a[4]), false);
                }
            }
            file.delete();
            plugin.getLogger().info("收掉了上次留下的陨石或空投方块 " + blocks.size() + " 个");
        });
    }

    /** 在 from 周围 min~max 格找一块露天平地，找到或试完都回到主线程调 done（没找到传 null）。 */
    void find(Location from, int min, int max, int tries, Consumer<Location> done) {
        if (tries <= 0) {
            done.accept(null);
            return;
        }
        double ang = plugin.rnd().nextDouble() * Math.PI * 2, d = min + plugin.rnd().nextDouble() * Math.max(1, max - min);
        int cx = (int) Math.floor(from.getX() + Math.cos(ang) * d) >> 4, cz = (int) Math.floor(from.getZ() + Math.sin(ang) * d) >> 4;
        World w = from.getWorld();
        w.getChunkAtAsync(cx, cz, true).whenComplete((ch, err) -> {
            Location at = err != null ? null : flat(w, (cx << 4) + 4 + plugin.rnd().nextInt(8), (cz << 4) + 4 + plugin.rnd().nextInt(8));
            if (at != null) {
                done.accept(at);
            } else {
                find(from, min, max, tries - 1, done);
            }
        });
    }

    /** 4 格内高低差不超过 2、不是水和岩浆，返回地面上方那一格。 */
    private static Location flat(World w, int x, int z) {
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        for (int[] o : new int[][]{{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
            int t = w.getHighestBlockYAt(x + o[0], z + o[1], HeightMap.MOTION_BLOCKING_NO_LEAVES);
            Block g = w.getBlockAt(x + o[0], t, z + o[1]);
            if (Math.abs(t - y) > 2 || !g.isSolid() || g.getState(false) instanceof org.bukkit.block.TileState) {
                return null;
            }
        }
        Block b = w.getBlockAt(x, y + 1, z);
        if (!b.isReplaceable() || b.isLiquid() || !b.getRelative(0, 1, 0).isReplaceable()) {
            return null;
        }
        return new Location(w, x + 0.5, y + 1, z + 0.5);
    }

    void meteor(Location at) {
        begin(at);
        Block c = at.getBlock().getRelative(0, 1, 0);
        Material[] shell = {Material.BLACKSTONE, Material.BLACKSTONE, Material.MAGMA_BLOCK, Material.BASALT};
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= 5 && (dx | dy | dz) != 0) {
                        put(c.getRelative(dx, dy, dz), shell[plugin.rnd().nextInt(shell.length)]);
                    }
                }
            }
        }
        put(c, Material.GILDED_BLACKSTONE);
        core = c.getLocation();
        save();
    }

    void crate(Location at) {
        begin(at);
        put(at.getBlock(), Material.CHEST);
        core = at.getBlock().getLocation();
        save();
    }

    private void begin(Location at) {
        clear();
        ticket = at;
        at.getWorld().addPluginChunkTicket(at.getBlockX() >> 4, at.getBlockZ() >> 4, plugin);
    }

    /** 只占空气、草和雪这类能直接盖掉的格子，不动地形和别人的方块。 */
    private void put(Block b, Material m) {
        if (b.isReplaceable() && !b.isLiquid()) {
            placed.put(b.getLocation(), new Placed(m, b.getBlockData()));
            b.setType(m, false);
        }
    }

    boolean isCore(Block b) {
        return core != null && core.equals(b.getLocation());
    }

    void clear() {
        for (var en : placed.entrySet()) {
            Location l = en.getKey();
            if (l.isWorldLoaded() && l.getBlock().getType() == en.getValue().now()) {
                l.getBlock().setBlockData(en.getValue().before(), false);
            }
        }
        placed.clear();
        core = null;
        if (ticket != null && ticket.isWorldLoaded()) {
            ticket.getWorld().removePluginChunkTicket(ticket.getBlockX() >> 4, ticket.getBlockZ() >> 4, plugin);
        }
        ticket = null;
        if (file.exists() && !file.delete()) {
            plugin.getLogger().warning("placed.yml 删不掉");
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("world", ticket.getWorld().getName());
        y.set("cx", ticket.getBlockX() >> 4);
        y.set("cz", ticket.getBlockZ() >> 4);
        List<String> l = new ArrayList<>();
        placed.forEach((k, v) -> l.add(k.getBlockX() + ";" + k.getBlockY() + ";" + k.getBlockZ() + ";" + v.now().getKey() + ";" + v.before().getAsString()));
        y.set("blocks", l);
        try {
            SafeYaml.save(y, file);
        } catch (IOException e) {
            plugin.getLogger().severe("placed.yml 存不进去：" + e);
        }
    }

    // ---- 摆出来的方块不能刷材料，也不能被炸掉、推走

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!placed.containsKey(e.getBlock().getLocation())) {
            return;
        }
        e.setExpToDrop(0);
        if (isCore(e.getBlock())) {
            e.setCancelled(true);
            plugin.coreHit(e.getPlayer());
        } else {
            e.setDropItems(false);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> placed.containsKey(b.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> placed.containsKey(b.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> placed.containsKey(b.getLocation()))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(b -> placed.containsKey(b.getLocation()))) {
            e.setCancelled(true);
        }
    }
}
