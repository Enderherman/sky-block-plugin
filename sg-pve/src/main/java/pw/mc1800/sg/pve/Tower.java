package pw.mc1800.sg.pve;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 杀戮尖塔几何：哪层、哪个房间、门槛。 */
final class Tower {
    record Floor(int n, int y, String name, int rank, int fighting) {
    }

    final String world;
    final int cx, cz, radius;
    final TreeMap<Integer, Floor> floors = new TreeMap<>();
    final Map<String, int[]> rooms = new LinkedHashMap<>();

    Tower(FileConfiguration c) {
        world = c.getString("world", "shuaguai");
        List<Integer> center = c.getIntegerList("tower.center");
        cx = center.size() > 0 ? center.get(0) : 0;
        cz = center.size() > 1 ? center.get(1) : 300;
        radius = c.getInt("tower.radius", 60);
        ConfigurationSection fs = c.getConfigurationSection("tower.floors");
        if (fs != null) {
            for (String k : fs.getKeys(false)) {
                int n = Integer.parseInt(k);
                floors.put(n, new Floor(n, fs.getInt(k + ".y"), fs.getString(k + ".name", k + "F"), fs.getInt(k + ".rank"), fs.getInt(k + ".fighting")));
            }
        }
        ConfigurationSection rs = c.getConfigurationSection("tower.rooms");
        if (rs != null) {
            for (String k : rs.getKeys(false)) {
                List<Integer> xz = rs.getIntegerList(k);
                rooms.put(k, new int[]{xz.get(0), xz.get(1)});
            }
        }
    }

    /** 在塔里返回层号，不在返回 0。 */
    int floorOf(Location l) {
        if (l.getWorld() == null || !l.getWorld().getName().equals(world)) {
            return 0;
        }
        if (Math.abs(l.getBlockX() - cx) > radius || Math.abs(l.getBlockZ() - cz) > radius) {
            return 0;
        }
        for (Floor f : floors.values()) {
            if (l.getY() >= f.y() - 3 && l.getY() < f.y() + 21) {
                return f.n();
            }
        }
        return 0;
    }

    /** 玩家能进的最高层 */
    int maxFloor(int rank, int fighting) {
        int best = 1;
        for (Floor f : floors.values()) {
            if (f.rank() <= 0 && f.fighting() <= 0 || rank >= f.rank() && f.rank() > 0 || fighting >= f.fighting() && f.fighting() > 0) {
                best = Math.max(best, f.n());
            }
        }
        return best;
    }

    static String roomName(String r) {
        return switch (r) {
            case "N" -> "北";
            case "S" -> "南";
            case "W" -> "西";
            case "E" -> "东";
            default -> r;
        };
    }

    /** 去掉房间后缀：SG_T1_JiangShi_N → SG_T1_JiangShi */
    static String baseId(String id) {
        if (id.length() > 2 && id.charAt(id.length() - 2) == '_' && "NSWE".indexOf(id.charAt(id.length() - 1)) >= 0) {
            return id.substring(0, id.length() - 2);
        }
        return id;
    }
}
