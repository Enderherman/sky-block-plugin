package pw.mc1800.sg.mini;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Rotatable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/**
 * 一张跑酷图。points[0] 是第 1 关的起点，points[i] 是第 i+1 关的起点（记录点）。
 * 玩家进入某个点的判定范围 = 到达该关；全部关卡数 = points.size()，再碰到终点算通关。
 */
public final class Course {

    public enum PointType { PLATE, SIGN, EXACT }

    public final String id;
    public final String name;
    public final String worldName;
    public final String author;
    public final PointType pointType;
    /** 离开本图（含 <世界>_nether/_the_end）和踩第 1 关点时清空背包（保留菜单物品），防止地图发的鞘翅等带出去 */
    public final boolean clearInventory;
    /** 进图时的提示（标题第一行 + 聊天几行），空表示没有 */
    public final List<String> warning;
    /** 通关发的全服称号 id（SG-Title），空表示不发 */
    public final String titleId;
    /** 图里走地狱门传送到的位置（同一世界），null 表示门不传送 */
    public final Location portalTo;
    public final double radius;
    public final double radiusY;
    public final List<Vector> points = new ArrayList<>();
    /** 每个点的传送落脚处，运行时根据方块算出来（第一次用到时） */
    private final Location[] spots;
    public final Location entry;
    public final String finishType; // sphere | portal
    public final Vector finishCenter;
    public final double finishRadius;
    public final double voidY;
    public final boolean noFallDamage;

    Course(String id, ConfigurationSection s, Logger log) {
        this.id = id;
        this.name = s.getString("name", id);
        this.worldName = s.getString("world", id);
        this.author = s.getString("author", "");
        this.pointType = PointType.valueOf(s.getString("point-type", "plate").toUpperCase());
        this.clearInventory = s.getBoolean("clear-inventory", false);
        this.warning = s.getStringList("warning");
        this.titleId = s.getString("title", "");
        this.portalTo = s.isString("portal-to") ? parseLoc(s.getString("portal-to")) : null;
        this.radius = s.getDouble("radius", 1.5);
        this.radiusY = s.getDouble("radius-y", 2.0);
        for (String p : s.getStringList("points")) {
            String[] a = p.split("[ ,]+");
            points.add(new Vector(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
        }
        this.spots = new Location[points.size()];
        this.entry = parseLoc(s.getString("entry", "0 64 0 0"));
        this.finishType = s.getString("finish.type", "sphere");
        String fc = s.getString("finish.center", "0 0 0");
        String[] f = fc.split("[ ,]+");
        this.finishCenter = new Vector(Double.parseDouble(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]));
        this.finishRadius = s.getDouble("finish.radius", 3);
        this.voidY = s.getDouble("void-y", -1000);
        this.noFallDamage = s.getBoolean("no-fall-damage", true);
        // 手动写的落脚点（覆盖自动计算）："关号: x y z yaw"
        ConfigurationSection over = s.getConfigurationSection("spot-override");
        if (over != null) {
            for (String k : over.getKeys(false)) {
                int lv = Integer.parseInt(k);
                if (lv >= 1 && lv <= spots.length) {
                    spots[lv - 1] = parseLoc(over.getString(k));
                }
            }
        }
        if (points.isEmpty()) {
            log.warning("跑酷图 " + id + " 没有配置 points");
        }
    }

    private Location parseLoc(String str) {
        String[] a = str.split("[ ,]+");
        Location l = new Location(null, Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2]));
        if (a.length > 3) l.setYaw(Float.parseFloat(a[3]));
        if (a.length > 4) l.setPitch(Float.parseFloat(a[4]));
        return l;
    }

    public int levels() {
        return points.size();
    }

    public World world() {
        return Bukkit.getWorld(worldName);
    }

    /** 本图的世界族：主世界名或以「主世界名_」开头（地图自带下界/末地） */
    public boolean isFamily(World w) {
        return w != null && (w.getName().equals(worldName) || w.getName().startsWith(worldName + "_"));
    }

    public boolean isIn(World w) {
        return w != null && w.getName().equals(worldName);
    }

    public Location entryLocation() {
        Location l = entry.clone();
        l.setWorld(world());
        return l;
    }

    /** 玩家位置落在第几个点的判定范围内（1 起），不在任何点返回 0 */
    public int pointAt(Location loc) {
        double x = loc.getX(), y = loc.getY(), z = loc.getZ();
        for (int i = 0; i < points.size(); i++) {
            Vector p = points.get(i);
            double dx = x - (p.getX() + 0.5), dz = z - (p.getZ() + 0.5), dy = y - p.getY();
            if (dx * dx + dz * dz <= radius * radius && dy >= -radiusY && dy <= radiusY) {
                return i + 1;
            }
        }
        return 0;
    }

    public boolean atFinish(Location loc) {
        if (!"sphere".equals(finishType)) return false;
        return loc.toVector().distanceSquared(finishCenter) <= finishRadius * finishRadius;
    }

    /** 第 level 关的传送点 */
    public Location spot(int level) {
        World w = world();
        if (w == null || level < 1 || level > points.size()) return entryLocation();
        Location cached = spots[level - 1];
        if (cached == null) {
            cached = computeSpot(w, level);
            spots[level - 1] = cached;
        }
        Location l = cached.clone();
        l.setWorld(w);
        return l;
    }

    private Location computeSpot(World w, int level) {
        Vector p = points.get(level - 1);
        if (pointType == PointType.SIGN) {
            // 告示牌挂在两个房间之间的门洞里：站在门洞里，面朝新房间（上一关 → 本关的方向）
            Block sign = w.getBlockAt(p.getBlockX(), p.getBlockY(), p.getBlockZ());
            Vector from = level > 1 ? points.get(level - 2) : p;
            Vector to = level > 1 ? p : (points.size() > 1 ? points.get(1) : p);
            double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
            BlockFace dir = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? BlockFace.EAST : BlockFace.WEST)
                    : (dz >= 0 ? BlockFace.SOUTH : BlockFace.NORTH);
            Block feet = findStand(sign);
            if (feet == null) feet = findStand(sign.getRelative(dir));
            if (feet != null) {
                Location l = feet.getLocation().add(0.5, 0, 0.5);
                l.setDirection(dir.getDirection());
                return l;
            }
            return new Location(w, p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        }
        // PLATE / EXACT：站在点上，朝向下一关
        Location l = new Location(w, p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        if (level < points.size()) {
            Vector next = points.get(level).clone().add(new Vector(0.5, 0, 0.5));
            Vector dir = next.subtract(l.toVector());
            dir.setY(0);
            if (dir.lengthSquared() > 0.01) l.setDirection(dir);
            l.setPitch(0);
        }
        return l;
    }

    @SuppressWarnings("unused")
    private static BlockFace facingOf(BlockData d) {
        if (d instanceof Directional dir) return dir.getFacing();
        if (d instanceof Rotatable rot) {
            BlockFace f = rot.getRotation();
            // 立式告示牌只取四个正方向
            return switch (f) {
                case NORTH, NORTH_NORTH_EAST, NORTH_NORTH_WEST -> BlockFace.NORTH;
                case SOUTH, SOUTH_SOUTH_EAST, SOUTH_SOUTH_WEST -> BlockFace.SOUTH;
                case EAST, EAST_NORTH_EAST, EAST_SOUTH_EAST, NORTH_EAST, SOUTH_EAST -> BlockFace.EAST;
                default -> BlockFace.WEST;
            };
        }
        return null;
    }

    /** 从 b 往下（最多 4 格）找能站的位置：脚下实心、脚和头是空的 */
    private static Block findStand(Block b) {
        for (int dy = 1; dy >= -4; dy--) {
            Block feet = b.getRelative(0, dy, 0);
            Block below = feet.getRelative(BlockFace.DOWN);
            Block head = feet.getRelative(BlockFace.UP);
            if (passable(feet) && passable(head) && below.getType().isSolid()) {
                return feet;
            }
        }
        return null;
    }

    private static boolean passable(Block b) {
        Material m = b.getType();
        return b.isPassable() && m != Material.LAVA && m != Material.WATER;
    }
}
