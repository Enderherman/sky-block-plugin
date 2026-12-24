package pw.mc1800.sg.pve;

import io.lumine.mythic.bukkit.BukkitAdapter;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import io.lumine.mythic.bukkit.events.MythicMobSpawnEvent;
import io.lumine.mythic.core.mobs.ActiveMob;
import io.lumine.mythic.core.spawning.spawners.MythicSpawner;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.Creaking;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Warden;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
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
 * 把塔里 SG_T<层>_ 的怪关在自己的房间里。只看房间的四面墙和门，不看离中心多远：
 * 在房间里（墙角、高处都算）不管；从门口走出去的放回房间中间，并回复一部分已损失的血（防止堵门放风筝）；
 * 瞬移到房间外的一律取消；穿墙、掉到地板下、到了天花板上、卡在方块里的放回，不回血。
 * 坐骑和骑手一起放回，不会拆散；玩家不能骑塔里的怪。
 * 只锁自己房间里（含门洞）的玩家；房外的玩家打了它，它才在几秒内还手（tower-contain.target-room-only / retaliate-seconds）。
 * 只看 MythicMobs 登记的怪，不搜全世界的实体。
 */
final class TowerContain implements Listener {
    private static final Pattern ID = Pattern.compile("SG_T(\\d+)_(?:(Boss)_\\w+|\\w+?_([NSWE])|\\w+)");
    /** 房间中心 x、z，墙内半径 */
    private static final int[][] ROOMS = {{0, 274, 12}, {0, 326, 12}, {-26, 300, 12}, {26, 300, 12}, {34, 270, 14}};
    private static final int HEIGHT = 10;
    /** 连续几次（每次半秒）不对才放回，避免和怪自己的跳跃、刚生成时抢 */
    private static final int STRIKES = 2;
    private static final NamespacedKey FAR = new NamespacedKey("sgpve", "retaliate");
    private static final String OUT_OF_DOOR = "走出房门";

    private record Room(int x, int z, int r, int y) {
        boolean inside(Location l) {
            return Math.abs(l.getX() - x - 0.5) <= r + 0.6 && Math.abs(l.getZ() - z - 0.5) <= r + 0.6
                    && l.getY() >= y - 0.6 && l.getY() < y + HEIGHT;
        }
    }

    /** 站在房间里或门洞里。 */
    private static boolean holds(Room r, Location l) {
        return l.getY() >= r.y - 2 && l.getY() < r.y + HEIGHT
                && Math.max(Math.abs(l.getX() - r.x - 0.5), Math.abs(l.getZ() - r.z - 0.5)) - r.r <= 2;
    }

    private static final class Tracked {
        final Room room;
        int strikes;
        /** 从房外打过它的玩家 → 到第几 tick 为止可以锁他 */
        final Map<UUID, Integer> provoked = new HashMap<>(2);

        Tracked(Room room) {
            this.room = room;
        }
    }

    private final PvePlugin plugin;
    private final Map<UUID, Tracked> mobs = new HashMap<>();
    private int returned;
    private int blocked;
    private int walkedOut;
    private int dropped;
    private int moved;
    private int unstuck;
    private final Map<String, Integer> waiting = new HashMap<>();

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
        unstick();
    }

    /**
     * 刷怪点会记「还有几只在没加载的区块里」，这些怪要是没了（清理、异常关服），记的数不会减，刷怪点就一直不刷。
     * 周围区块全加载好、过了 10 秒还对不上，就把这个数清零。MythicMobs 没开放写这个数的方法，只能反射。
     */
    private void unstick() {
        for (MythicSpawner s : MythicBukkit.inst().getSpawnerManager().getSpawners()) {
            if (s.getNumberOfCachedMobs() <= 0) {
                waiting.remove(s.getName());
                continue;
            }
            Location l = BukkitAdapter.adapt(s.getLocation());
            if (l == null || !plugin.inWorld(l) || !ready(l)) {
                continue;
            }
            if (waiting.merge(s.getName(), 1, Integer::sum) < 3) {
                continue;
            }
            waiting.remove(s.getName());
            try {
                java.lang.reflect.Field f = MythicSpawner.class.getDeclaredField("cachedActiveMobs");
                f.setAccessible(true);
                f.setInt(s, 0);
                unstuck++;
            } catch (ReflectiveOperationException ex) {
                plugin.getLogger().warning("刷怪点 " + s.getName() + " 卡住了，清不掉：" + ex);
            }
        }
    }

    /** 刷怪点四周 2 个区块（盖住整间房）的实体都加载好了。 */
    private static boolean ready(Location l) {
        World w = l.getWorld();
        int cx = l.getBlockX() >> 4;
        int cz = l.getBlockZ() >> 4;
        for (int x = cx - 2; x <= cx + 2; x++) {
            for (int z = cz - 2; z <= cz + 2; z++) {
                if (!w.isChunkLoaded(x, z) || !w.getChunkAt(x, z).isEntitiesLoaded()) {
                    return false;
                }
            }
        }
        return true;
    }

    private Room room(String id, Location at) {
        Matcher m = ID.matcher(id);
        if (!m.matches() || id.endsWith("_Summoner") || id.contains("_YJ_")) {
            return null;
        }
        Tower.Floor floor = plugin.tower.floors.get(Integer.parseInt(m.group(1)));
        if (floor == null) {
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
        return new Room(c[0], c[1], c[2], floor.y());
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
            // 体型大的怪刷在装饰旁边会擦进方块里：下一 tick（体型、坐骑都就位后）看一眼，卡着就换到房里的空地
            Entity en = e.getEntity();
            Bukkit.getScheduler().runTask(plugin, () -> {
                Tracked t = mobs.get(en.getUniqueId());
                if (t != null && on() && en.isValid() && !en.isInsideVehicle() && stuck(en)) {
                    moved++;
                    putBack(en, t.room);
                }
            });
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

    private boolean roomOnly() {
        return on() && plugin.getConfig().getBoolean("tower-contain.target-room-only", true);
    }

    private static boolean mayTarget(Tracked t, Player p) {
        if (holds(t.room, p.getLocation())) {
            return true;
        }
        Integer until = t.provoked.get(p.getUniqueId());
        return until != null && until >= Bukkit.getCurrentTick();
    }

    private static boolean fair(Player p, Mob m) {
        return p != null && p.isOnline() && !p.isDead() && p.getWorld() == m.getWorld()
                && p.getGameMode() != GameMode.CREATIVE && p.getGameMode() != GameMode.SPECTATOR;
    }

    private static void lock(Mob m, Player p) {
        m.setTarget(p);
        if (m.getTarget() == null) {
            BrainTarget.set(m, p);
        }
    }

    /** 嘎枝被人盯着就动不了，在门外盯着它打没法还手：房外打它无效。 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSnipe(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Creaking) || !roomOnly()) {
            return;
        }
        Tracked t = mobs.get(e.getEntity().getUniqueId());
        Player p = t == null ? null : KillListener.attacker(e.getDamager());
        if (p != null && !holds(t.room, p.getLocation())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Tracked t = mobs.get(e.getEntity().getUniqueId());
        Player p = t == null ? null : KillListener.attacker(e.getDamager());
        if (p == null || holds(t.room, p.getLocation())) {
            return; // 在房里打的，出了房门就放弃，不算从房外打
        }
        int until = Bukkit.getCurrentTick() + 20 * plugin.getConfig().getInt("tower-contain.retaliate-seconds", 5);
        provoke(e.getEntity(), t, p, until);
        // 打坐骑等于打骑手，反过来也一样
        Entity v = e.getEntity().getVehicle();
        Tracked o = v == null ? null : mobs.get(v.getUniqueId());
        if (o != null) {
            provoke(v, o, p, until);
        }
        for (Entity rider : e.getEntity().getPassengers()) {
            o = mobs.get(rider.getUniqueId());
            if (o != null) {
                provoke(rider, o, p, until);
            }
        }
    }

    /** 房外的人打了它：几秒内可以锁他。隔得比索敌距离还远时先临时加大距离，不然远处放箭能白打。 */
    private void provoke(Entity e, Tracked t, Player p, int until) {
        t.provoked.put(p.getUniqueId(), until);
        if (!roomOnly() || !(e instanceof Mob m)) {
            return;
        }
        AttributeInstance range = m.getAttribute(Attribute.FOLLOW_RANGE);
        if (range != null && range.getModifier(FAR) == null && m.getLocation().distanceSquared(p.getLocation()) > range.getValue() * range.getValue()) {
            range.addTransientModifier(new AttributeModifier(FAR, 64, AttributeModifier.Operation.ADD_NUMBER));
        }
        if (m.getTarget() == null) {
            // 等这一下伤害结算完再锁
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (m.isValid() && m.getTarget() == null && fair(p, m)) {
                    lock(m, p);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (!(e.getTarget() instanceof Player p) || !roomOnly()) {
            return;
        }
        Tracked t = mobs.get(e.getEntity().getUniqueId());
        if (t == null || mayTarget(t, p)) {
            return;
        }
        Player other = e.getEntity() instanceof Mob m ? pick(m, t) : null;
        if (other != null) {
            e.setTarget(other); // 最近的人在房外，改锁房里的
        } else {
            e.setCancelled(true);
        }
    }

    /** 房里最近的、看得见的玩家。 */
    private static Player pick(Mob m, Tracked t) {
        var attr = m.getAttribute(Attribute.FOLLOW_RANGE);
        double best = attr == null ? 256 : attr.getValue() * attr.getValue();
        Player to = null;
        for (Player p : m.getWorld().getPlayers()) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.isDead() || p.isInvisible()) {
                continue;
            }
            double d = p.getLocation().distanceSquared(m.getLocation());
            if (d < best && holds(t.room, p.getLocation()) && m.hasLineOfSight(p)) {
                best = d;
                to = p;
            }
        }
        return to;
    }

    /** 已经锁着的人走出房间：放弃他。 */
    private void dropOutsider(Entity e, Tracked t) {
        if (!t.provoked.isEmpty()) {
            t.provoked.values().removeIf(u -> u < Bukkit.getCurrentTick());
            if (t.provoked.isEmpty() && e instanceof Mob m && m.getAttribute(Attribute.FOLLOW_RANGE) != null) {
                m.getAttribute(Attribute.FOLLOW_RANGE).removeModifier(FAR);
            }
        }
        if (e instanceof Mob m && m.getTarget() == null && !t.provoked.isEmpty()) {
            // 猪灵蛮兵这类怪的大脑一时还没「看见」远处的人，会把目标丢掉：还手时间内补回去
            for (UUID id : t.provoked.keySet()) {
                Player p = Bukkit.getPlayer(id);
                if (fair(p, m)) {
                    lock(m, p);
                    break;
                }
            }
            return;
        }
        if (e instanceof Mob m && m.getTarget() instanceof Player p && !mayTarget(t, p)) {
            dropped++;
            if (m instanceof Warden w) {
                w.clearAnger(p);
            }
            m.setTarget(null);
            if (m.getTarget() != null) {
                BrainTarget.clear(m);
            }
            m.getPathfinder().stopPathfinding();
            if (m.getVehicle() instanceof Mob v) {
                v.getPathfinder().stopPathfinding();
            }
        }
    }

    /** 骆驼、马这类坐骑不让玩家骑。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMount(EntityMountEvent e) {
        if (e.getEntity() instanceof Player && mobs.containsKey(e.getMount().getUniqueId())) {
            e.setCancelled(true);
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
            if (roomOnly()) {
                dropOutsider(e, t);
            }
            if (e.isInsideVehicle() || !plugin.inWorld(e.getLocation())) {
                continue; // 骑手跟着坐骑走
            }
            String why = wrong(e, t.room);
            if (why == null) {
                t.strikes = 0;
                continue;
            }
            boolean door = why.equals(OUT_OF_DOOR);
            if (++t.strikes < STRIKES && !door) {
                continue;
            }
            t.strikes = 0;
            if (door) {
                walkedOut++;
            } else {
                returned++;
            }
            if (debug()) {
                plugin.getLogger().info("[关房间] " + why + " " + e.getType() + " 在 " + at(e.getLocation()));
            }
            if (on()) {
                putBack(e, t.room);
                if (door) {
                    heal(e);
                    e.getPassengers().forEach(this::heal);
                }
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
        double out = Math.max(Math.abs(l.getX() - r.x - 0.5), Math.abs(l.getZ() - r.z - 0.5)) - r.r;
        // 墙厚 1：还站在门洞里不算出去，过了墙的外侧才算（有的房间不止一个门，所以不认门的位置）
        if (out > 2) {
            // 外面脚下有地板的是走廊；没有地板的是穿墙出去、悬在塔外
            return out <= 8 && l.clone().add(0, -1, 0).getBlock().getType().isSolid() ? OUT_OF_DOOR : "跑出房间";
        }
        return stuck(e) ? "卡在方块里" : null;
    }

    /** 身体（或骑手的身体）和方块重叠。脚底留一点，踩在地毯、雪层上不算。 */
    private static boolean stuck(Entity e) {
        if (e instanceof Shulker || e instanceof org.bukkit.entity.Vex) {
            return false;
        }
        return blocked(e.getWorld(), e.getBoundingBox());
    }

    /** 这么大的身体放在这里会不会和方块重叠。 */
    static boolean blocked(World w, BoundingBox b) {
        double in = Math.min(0.08, b.getWidthX() / 4);
        for (int x = (int) Math.floor(b.getMinX() + in); x <= Math.floor(b.getMaxX() - in); x++) {
            for (int y = (int) Math.floor(b.getMinY() + 0.2); y <= Math.floor(b.getMaxY() - in); y++) {
                for (int z = (int) Math.floor(b.getMinZ() + in); z <= Math.floor(b.getMaxZ() - in); z++) {
                    Block k = w.getBlockAt(x, y, z);
                    if (k.isPassable()) {
                        continue;
                    }
                    BoundingBox in2 = b.clone().expand(-in, 0, -in, -in, -in, -in).shift(-x, -y, -z);
                    for (BoundingBox s : k.getCollisionShape().getBoundingBoxes()) {
                        if (s.getMaxY() > in2.getMinY() + 0.2 && s.overlaps(in2)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** 回复一部分已损失的血，比例看 tower-contain.door-heal。 */
    private void heal(Entity e) {
        double part = Math.clamp(plugin.getConfig().getDouble("tower-contain.door-heal", 0.5), 0, 1);
        if (part > 0 && e instanceof LivingEntity m && !(m instanceof Player) && !m.isDead()) {
            var attr = m.getAttribute(Attribute.MAX_HEALTH);
            if (attr != null && attr.getValue() > m.getHealth()) {
                m.setHealth(m.getHealth() + (attr.getValue() - m.getHealth()) * part);
            }
        }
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
        double height = b.getHeight() + e.getPassengers().stream().mapToDouble(Entity::getHeight).max().orElse(0);
        for (int i = 0; i < 60; i++) {
            Location c = new Location(w, r.x + rnd.nextInt(-6, 7) + 0.5, r.y, r.z + rnd.nextInt(-6, 7) + 0.5, rnd.nextFloat(360), 0);
            if (fits(c, half, height)) {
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
        return "关房间：" + (on() ? "开" : "关") + "，在管 " + mobs.size() + " 只，走出房门拉回 " + walkedOut + " 次，放弃房外的人 " + dropped + " 次，拦下瞬移 " + blocked + " 次，穿墙卡墙放回 " + returned + " 次，刷出时换位 " + moved + " 次，救回卡住的刷怪点 " + unstuck + " 次";
    }

    /** 现在锁着人的怪：查问题用。 */
    List<String> targets() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<UUID, Tracked> en : mobs.entrySet()) {
            if (Bukkit.getEntity(en.getKey()) instanceof Mob m && m.getTarget() != null) {
                boolean in = holds(en.getValue().room, m.getTarget().getLocation());
                out.add(m.getType() + " " + at(m.getLocation()) + " → " + m.getTarget().getName() + (in ? "（房内）" : "（房外）"));
            }
        }
        return out;
    }

    private static String at(Location l) {
        return String.format("%.1f %.1f %.1f", l.getX(), l.getY(), l.getZ());
    }
}
