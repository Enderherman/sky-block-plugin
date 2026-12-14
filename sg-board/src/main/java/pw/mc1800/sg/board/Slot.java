package pw.mc1800.sg.board;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.World;

/** 一块告示牌的租约（内存里的一份，和 sg_board_slot 一行对应）。只在主线程改。 */
public final class Slot {

    public static final int EMPTY = 0;
    public static final int ACTIVE = 1;
    public static final int GRACE = 2;

    public static final String KIND_FEET = "feet";
    public static final String KIND_RES = "res";

    final int no;
    UUID owner;
    String ownerName;
    int status = EMPTY;
    final String[] lines = new String[4];
    /** 默认字色和发光（config display.default-color / default-glow，用户 12-14：蓝色荧光字）。 */
    static DyeColor defaultColor = DyeColor.BLUE;
    static boolean defaultGlow = true;

    DyeColor color = defaultColor;
    boolean glow = defaultGlow;
    String warpWorld;
    double warpX;
    double warpY;
    double warpZ;
    float warpYaw;
    float warpPitch;
    String warpKind = KIND_FEET;
    String resUuid;
    String resName;
    long rentId;
    long rentedAt;
    long expiresAt;
    long graceUntil;
    boolean autoRenew;
    boolean closed;
    String warpBad;
    /** 已经提醒过的「剩几天」（避免重复提醒），0 = 没提醒过。 */
    int remindedDays;
    /** 本期来过的人数（缓存，进服时从库里数）。 */
    int visits;

    Slot(int no) {
        this.no = no;
    }

    public int no() { return no; }
    public UUID owner() { return owner; }
    public String ownerName() { return ownerName; }
    public int status() { return status; }
    public String line(int i) { return lines[i] == null ? "" : lines[i]; }
    public DyeColor color() { return color; }
    public boolean glow() { return glow; }
    public long expiresAt() { return expiresAt; }
    public long graceUntil() { return graceUntil; }
    public boolean autoRenew() { return autoRenew; }
    public boolean closed() { return closed; }
    public String warpBad() { return warpBad; }
    public int visits() { return visits; }
    public long rentId() { return rentId; }
    public String warpKind() { return warpKind; }
    public String resName() { return resName; }
    public String warpWorld() { return warpWorld; }

    public boolean isEmpty() { return status == EMPTY; }
    public boolean isActive() { return status == ACTIVE; }
    public boolean isGrace() { return status == GRACE; }

    public boolean hasText() {
        for (String s : lines) {
            if (s != null && !s.isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** 数据库里存的传送点（领地店是快照）。世界没加载时返回 null。 */
    public Location storedWarp() {
        if (warpWorld == null) {
            return null;
        }
        World w = Bukkit.getWorld(warpWorld);
        return w == null ? null : new Location(w, warpX, warpY, warpZ, warpYaw, warpPitch);
    }

    void setWarp(Location loc) {
        warpWorld = loc.getWorld().getName();
        warpX = loc.getX();
        warpY = loc.getY();
        warpZ = loc.getZ();
        warpYaw = loc.getYaw();
        warpPitch = loc.getPitch();
    }

    /** 清成空位（保留期结束、退租、收回）。 */
    void clear() {
        owner = null;
        ownerName = null;
        status = EMPTY;
        for (int i = 0; i < 4; i++) {
            lines[i] = null;
        }
        color = defaultColor;
        glow = defaultGlow;
        warpWorld = null;
        warpKind = KIND_FEET;
        resUuid = null;
        resName = null;
        rentId = 0;
        rentedAt = 0;
        expiresAt = 0;
        graceUntil = 0;
        autoRenew = false;
        closed = false;
        warpBad = null;
        remindedDays = 0;
        visits = 0;
    }
}
