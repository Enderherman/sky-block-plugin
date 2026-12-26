package pw.mc1800.sg.taoyuan;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 按图纸一截一截盖房子。图纸是 gz 文本，每行「x y z 方块」，坐标是世界坐标，按从下到上排好。
 * 第一次放之前先把原来的方块记到 undo 文件夹，盖错了可以拆回去；同一截重放一遍结果不变，中途重启接着放就行。
 */
final class Builder {

    private record Cell(int x, int y, int z, BlockData data) {
    }

    private record Job(List<Cell> cells, World world, Location gate, Runnable after) {
    }

    private final TaoyuanPlugin plugin;
    private final Deque<Job> queue = new ArrayDeque<>();
    private BukkitTask task;
    private int at;

    Builder(TaoyuanPlugin plugin) {
        this.plugin = plugin;
    }

    boolean busy() {
        return !queue.isEmpty();
    }

    File blueprint(String phase, int stage) {
        return new File(plugin.getDataFolder(), "blueprints/" + phase + "_" + stage + ".txt.gz");
    }

    private File undoFile(String phase, int stage) {
        return new File(plugin.getDataFolder(), "undo/" + phase + "_" + stage + ".txt.gz");
    }

    /** 放一截；没有图纸返回 false。 */
    boolean build(String phase, int stage, World w, Runnable after) throws IOException {
        File f = blueprint(phase, stage);
        if (!f.exists()) {
            return false;
        }
        List<Cell> cells = read(f);
        File undo = undoFile(phase, stage);
        if (!undo.exists()) {
            List<Cell> old = new ArrayList<>(cells.size());
            for (Cell c : cells) {
                old.add(new Cell(c.x, c.y, c.z, w.getBlockAt(c.x, c.y, c.z).getBlockData()));
            }
            write(undo, old);
        }
        enqueue(new Job(cells, w, plugin.gate(phase), after));
        return true;
    }

    boolean undo(String phase, int stage, World w, Runnable after) throws IOException {
        File f = undoFile(phase, stage);
        if (!f.exists()) {
            return false;
        }
        List<Cell> cells = read(f);
        enqueue(new Job(cells.reversed(), w, plugin.gate(phase), () -> {
            f.delete();
            after.run();
        }));
        return true;
    }

    private void enqueue(Job j) {
        moveOut(j);
        queue.add(j);
        if (task == null) {
            at = 0;
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::step, 1, 1);
        }
    }

    /** 站在工地里的人先请出去，免得被砌进墙里。 */
    private void moveOut(Job j) {
        Location gate = j.gate;
        if (gate == null || j.cells.isEmpty()) {
            return;
        }
        int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
        for (Cell c : j.cells) {
            x0 = Math.min(x0, c.x);
            x1 = Math.max(x1, c.x);
            y0 = Math.min(y0, c.y);
            y1 = Math.max(y1, c.y);
            z0 = Math.min(z0, c.z);
            z1 = Math.max(z1, c.z);
        }
        for (Player p : j.world.getPlayers()) {
            Location l = p.getLocation();
            if (l.getX() >= x0 - 1 && l.getX() <= x1 + 2 && l.getZ() >= z0 - 1 && l.getZ() <= z1 + 2 && l.getY() >= y0 - 2 && l.getY() <= y1 + 1) {
                p.teleport(gate);
                p.sendMessage(Text.c("&6[共建] &f这里正在施工，先带你到旁边看。"));
            }
        }
    }

    private void step() {
        Job j = queue.peek();
        if (j == null) {
            task.cancel();
            task = null;
            return;
        }
        int end = Math.min(j.cells.size(), at + plugin.getConfig().getInt("build.blocks-per-tick", 40));
        Cell last = null;
        for (; at < end; at++) {
            Cell c = j.cells.get(at);
            Block b = j.world.getBlockAt(c.x, c.y, c.z);
            if (!b.getBlockData().equals(c.data)) {
                b.setBlockData(c.data, false);
                last = c;
            }
        }
        if (last != null && at % 200 < 40) {
            Location l = new Location(j.world, last.x + .5, last.y + 1, last.z + .5);
            j.world.spawnParticle(Particle.CLOUD, l, 6, .6, .3, .6, .01);
            j.world.playSound(l, Sound.BLOCK_WOOD_PLACE, 0.7f, 0.9f);
        }
        if (at >= j.cells.size()) {
            queue.poll();
            at = 0;
            j.after.run();
        }
    }

    private static List<Cell> read(File f) throws IOException {
        List<Cell> out = new ArrayList<>();
        Map<String, BlockData> seen = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(f.toPath())), StandardCharsets.UTF_8))) {
            for (String line = r.readLine(); line != null; line = r.readLine()) {
                String[] a = line.split(" ", 4);
                if (a.length == 4) {
                    out.add(new Cell(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]),
                            seen.computeIfAbsent(a[3], Bukkit::createBlockData)));
                }
            }
        }
        return out;
    }

    private static void write(File f, List<Cell> cells) throws IOException {
        Files.createDirectories(f.getParentFile().toPath());
        File tmp = new File(f.getPath() + ".tmp");
        try (Writer w = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(tmp.toPath())), StandardCharsets.UTF_8)) {
            for (Cell c : cells) {
                w.write(c.x + " " + c.y + " " + c.z + " " + c.data.getAsString() + "\n");
            }
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
