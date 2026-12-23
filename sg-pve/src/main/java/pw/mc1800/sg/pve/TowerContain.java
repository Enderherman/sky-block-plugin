package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import io.lumine.mythic.bukkit.events.MythicMobSpawnEvent;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Shulker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTeleportEvent;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把塔里 SG_T1_~SG_T8_ 的怪关在自己的房间里：瞬移到房间外的一律取消；
 * 已经跑到墙外、地板下、天花板上，或者卡在方块里的，放回房间中间的空地（不回血、不清仇恨）。
 * 门口和走廊里仍由 MythicMobs 的 SG_Tn_HF_* 按距离拉回，这里不管。
 * 只看 MythicMobs 登记的怪，不搜全世界的实体。
 */
final class TowerContain implements Listener {
    private static final Pattern ID = Pattern.compile("SG_T([1-8])_(?:(Boss)_\\w+|\\w+?_([NSWE])|\\w+)");
    /** 房间中心 x、z，墙内半径 */
    private static final int[][] ROOMS = {{0, 274, 12}, {0, 326, 12}, {-26, 300, 12}, {26, 300, 12}, {34, 270, 14}};
    private static final int HEIGHT = 10;
    /** 连续几次（每次半秒）不对才放回，避免和怪自己的跳跃、刚生成时抢 */
    private static final int STRIKES = 2;

    private record Room(int x, int z, int r, int y) {
        boolean inside(Location l) {
            return Math.abs(l.getX() - x - 0.5) <= r + 0.6 && Math.abs(l.getZ() - z - 0.5) <= r + 0.6
                    && l.getY() >= y - 0.6 && l.getY() < y + HEIGHT;
        }
    }

    private static final class Tracked {
        final Room room;
        int strikes;

        Tracked(Room room) {
            this.room = room;
        }
    }

    private final PvePlugin plugin;
    private final Map<UUID, Tracked> mobs = new HashMap<>();
    private int returned;
    private int blocked;

    TowerContain(PvePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean on() {
        return plugin.getConfig().getBoolean("tower-contain.enabled", true);
    }

    private boolean debug() {
        return plugin.getConfig().getBoolean("tower-contain.debug", false);
    }

    /** 每 5 秒和 MythicMobs 的在场名单对一次：补上重启前留下、随区块加载回来的怪，去掉已经没了的。 */
    void rescan() {
        java.util.Set<UUID> alive = new java.util.HashSet<>();
        for (ActiveMob am : new ArrayList<>(MythicBukkit.inst().getMobManager().getActiveMobs())) {
            Entity e = am.getEntity() == null ? null : am.getEntity().getBukkitEntity();
            if (e == null) {
                continue;
            }
            alive.add(e.getUniqueId());
            if (!mobs.containsKey(e.getUniqueId())) {
                track(am.getType().getInternalName(), e, e.getLocation());
            }
        }
        mobs.keySet().retainAll(alive);
    }

    private static Room room(String id, Location at) {
        Matcher m = ID.matcher(id);
        if (!m.matches() || id.endsWith("_Summoner") || id.contains("_YJ_")) {
            return null;
        }
        int[] c;
        if (m.group(2) != null) {
            c = ROOMS[4];
        } else if (m.group(3) != null) {
            c = ROOMS["NSWE".indexOf(m.group(3))];
        } else {
            // 召唤出来的小怪没有房间后缀：算离得最近的房间
            c = ROOMS[0];
            double best = Double.MAX_VALUE;
            for (int[] r : ROOMS) {
                double d = Math.max(Math.abs(at.getX() - r[0]), Math.abs(at.getZ() - r[1])) - r[2];
                if (d < best) {
                    best = d;
                    c = r;
                }
            }
        }
        return new Room(c[0], c[1], c[2], 64 + 24 * (Integer.parseInt(m.group(1)) - 1));
    }

    private void track(String id, Entity e, Location at) {
        if (!plugin.inWorld(at)) {
            return;
        }
        Room r = room(id, at);
        if (r != null) {
            mobs.put(e.getUniqueId(), new Tracked(r));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(MythicMobSpawnEvent e) {
        if (e.getEntity() != null) {
            track(e.getMobType().getInternalName(), e.getEntity(), e.getLocation());
        }
    }

    @EventHandler
    public void onDeath(MythicMobDeathEvent e) {
        mobs.remove(e.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(EntityTeleportEvent e) {
        Tracked t = mobs.get(e.getEntity().getUniqueId());
        if (t == null || e.getTo() == null) {
            return;
        }
        if (!t.room.inside(e.getTo())) {
            blocked++;
            if (debug()) {
                plugin.getLogger().info("[关房间] 拦下瞬移 " + e.getEntity().getType() + " → " + at(e.getTo()));
            }
            if (on()) {
                e.setCancelled(true);
            }
        }
    }

    /** 每 10 tick 一次。 */
    void tick() {
        for (Iterator<Map.Entry<UUID, Tracked>> it = mobs.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Tracked> en = it.next();
            Entity e = Bukkit.getEntity(en.getKey());
            if (e == null) {
                continue; // 区块没加载，回来时还认得
            }
            if (e.isDead()) {
                it.remove();
                continue;
            }
            Tracked t = en.getValue();
            if (e.isInsideVehicle() || !plugin.inWorld(e.getLocation())) {
                continue; // 骑手跟着坐骑走
            }
            String why = wrong(e, t.room);
            if (why == null) {
                t.strikes = 0;
                continue;
            }
            if (++t.strikes < STRIKES) {
                continue;
            }
            t.strikes = 0;
            returned++;
            if (debug()) {
                plugin.getLogger().info("[关房间] " + why + " " + e.getType() + " 在 " + at(e.getLocation()));
            }
            if (on()) {
                putBack(e, t.room);
            }
        }
    }

    private static String wrong(Entity e, Room r) {
        Location l = e.getLocation();
        if (l.getY() < r.y - 0.6) {
            return "掉到地板下";
        }
        if (l.getY() >= r.y + HEIGHT) {
            return "到了天花板上";
        }
        if (!r.inside(l) && !inDoorway(l, r)) {
            return "跑出房间";
        }
        if (!(e instanceof Shulker) && !(e instanceof org.bukkit.entity.Vex) && l.clone().add(0, 0.2, 0).getBlock().getType().isOccluding()) {
            return "卡在方块里";
        }
        return null;
    }

    /** 走廊和大厅：离房间中心 17.75 以内（再远 MythicMobs 会拉回），且脚下所在格不是实心墙。 */
    private static boolean inDoorway(Location l, Room r) {
        double dx = l.getX() - r.x - 0.5;
        double dz = l.getZ() - r.z - 0.5;
        // 门都开在墙的正中，走廊宽 5
        return Math.min(Math.abs(dx), Math.abs(dz)) <= 3 && Math.max(Math.abs(dx), Math.abs(dz)) <= 19
                && !l.clone().add(0, 0.2, 0).getBlock().getType().isOccluding()
                && l.clone().add(0, -1, 0).getBlock().getType() != org.bukkit.Material.AIR;
    }

    private void putBack(Entity e, Room r) {
        Location to = free(e, r);
        List<Entity> riders = new ArrayList<>(e.getPassengers());
        for (Entity p : riders) {
            e.removePassenger(p);
        }
        e.setVelocity(new org.bukkit.util.Vector());
        e.setFallDistance(0);
        e.teleport(to);
        for (Entity p : riders) {
            p.teleport(to);
            e.addPassenger(p);
        }
    }

    /** 房间中间 ±6 格里找一块能站的空地。 */
    private static Location free(Entity e, Room r) {
        World w = e.getWorld();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        BoundingBox b = e.getBoundingBox();
        double half = Math.max(b.getWidthX(), b.getWidthZ()) / 2;
        for (int i = 0; i < 12; i++) {
            Location c = new Location(w, r.x + rnd.nextInt(-6, 7) + 0.5, r.y, r.z + rnd.nextInt(-6, 7) + 0.5, rnd.nextFloat(360), 0);
            if (fits(c, half, b.getHeight())) {
                return c;
            }
        }
        return new Location(w, r.x + 0.5, r.y, r.z + 0.5);
    }

    private static boolean fits(Location c, double half, double height) {
        if (!c.clone().add(0, -1, 0).getBlock().getType().isSolid()) {
            return false;
        }
        BoundingBox box = new BoundingBox(c.getX() - half, c.getY(), c.getZ() - half, c.getX() + half, c.getY() + height, c.getZ() + half);
        for (int x = (int) Math.floor(box.getMinX()); x <= Math.floor(box.getMaxX()); x++) {
            for (int y = c.getBlockY(); y <= Math.floor(box.getMaxY()); y++) {
                for (int z = (int) Math.floor(box.getMinZ()); z <= Math.floor(box.getMaxZ()); z++) {
                    Block k = c.getWorld().getBlockAt(x, y, z);
                    if (k.getType().isSolid()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    String status() {
        return "关房间：" + (on() ? "开" : "关") + "，在管 " + mobs.size() + " 只，拦下瞬移 " + blocked + " 次，放回 " + returned + " 次";
    }

    private static String at(Location l) {
        return String.format("%.1f %.1f %.1f", l.getX(), l.getY(), l.getZ());
    }
}
