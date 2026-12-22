package pw.mc1800.sg.guild.land;

import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 分批清空一块地（解散冻结期满后用）：每 tick 处理若干个区块，只处理非空的区块段，
 * 把方块设为空气、删掉非玩家实体。全部完成后执行 onDone。
 */
public final class LandCleaner extends BukkitRunnable {

    private final World world;
    private final int minX;
    private final int maxX;
    private final int minZ;
    private final int maxZ;
    private final int budgetPerTick;
    private final Runnable onDone;
    private final Deque<int[]> chunks = new ArrayDeque<>();
    /** null = 全部清成空气（空岛模式）；否则恢复成平地 */
    private final FlatPattern flat;

    public LandCleaner(World world, int minX, int maxX, int minZ, int maxZ, int budgetPerTick, Runnable onDone) {
        this(world, minX, maxX, minZ, maxZ, budgetPerTick, onDone, null);
    }

    public LandCleaner(World world, int minX, int maxX, int minZ, int maxZ, int budgetPerTick, Runnable onDone, FlatPattern flat) {
        this.flat = flat;
        this.world = world;
        this.minX = minX;
        this.maxX = maxX;
        this.minZ = minZ;
        this.maxZ = maxZ;
        this.budgetPerTick = Math.max(4096, budgetPerTick);
        this.onDone = onDone;
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                chunks.add(new int[]{cx, cz});
            }
        }
    }

    @Override
    public void run() {
        int budget = budgetPerTick;
        while (budget > 0 && !chunks.isEmpty()) {
            int[] c = chunks.poll();
            budget -= clearChunk(world.getChunkAt(c[0], c[1]));
        }
        if (chunks.isEmpty()) {
            cancel();
            onDone.run();
        }
    }

    /** @return 本区块消耗的预算（检查过的方块数） */
    private int clearChunk(Chunk chunk) {
        int cost = 256;
        ChunkSnapshot snap = chunk.getChunkSnapshot(false, false, false);
        int baseX = chunk.getX() << 4;
        int baseZ = chunk.getZ() << 4;
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        for (int sy = minY >> 4; sy < (maxY + 15) >> 4; sy++) {
            if (snap.isSectionEmpty(sy - (minY >> 4)) && (flat == null || (sy << 4) > flat.topSolid())) {
                continue;
            }
            cost += 4096;
            for (int y = Math.max(minY, sy << 4); y < Math.min(maxY, (sy << 4) + 16); y++) {
                for (int x = 0; x < 16; x++) {
                    int wx = baseX + x;
                    if (wx < minX || wx > maxX) {
                        continue;
                    }
                    for (int z = 0; z < 16; z++) {
                        int wz = baseZ + z;
                        if (wz < minZ || wz > maxZ) {
                            continue;
                        }
                        Material want = flat == null ? Material.AIR : flat.at(wx, y, wz);
                        if (snap.getBlockType(x, y, z) != want) {
                            chunk.getBlock(x, y, z).setType(want, false);
                        }
                    }
                }
            }
        }
        for (Entity e : chunk.getEntities()) {
            int ex = e.getLocation().getBlockX();
            int ez = e.getLocation().getBlockZ();
            if (!(e instanceof Player) && ex >= minX && ex <= maxX && ez >= minZ && ez <= maxZ) {
                e.remove();
            }
        }
        return cost;
    }
}
