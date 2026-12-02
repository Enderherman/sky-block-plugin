package pw.mc1800.sg.guild.model;

import java.time.LocalDateTime;

/** 公会岛（公会世界里的一个格子）。解散后 frozenUntil 不为空，到期后清空格子并删掉这行。 */
public final class Land {

    private final int guildId;
    private final String world;
    private final int gridX;
    private final int gridZ;
    private int side;
    private Double homeX;
    private Double homeY;
    private Double homeZ;
    private float homeYaw;
    private float homePitch;
    private LocalDateTime frozenUntil;

    public Land(int guildId, String world, int gridX, int gridZ, int side) {
        this.guildId = guildId;
        this.world = world;
        this.gridX = gridX;
        this.gridZ = gridZ;
        this.side = side;
    }

    public int guildId() { return guildId; }
    public String world() { return world; }
    public int gridX() { return gridX; }
    public int gridZ() { return gridZ; }
    public int side() { return side; }
    public void side(int side) { this.side = side; }
    public boolean hasHome() { return homeX != null && homeY != null && homeZ != null; }
    public Double homeX() { return homeX; }
    public Double homeY() { return homeY; }
    public Double homeZ() { return homeZ; }
    public float homeYaw() { return homeYaw; }
    public float homePitch() { return homePitch; }

    public void home(Double x, Double y, Double z, float yaw, float pitch) {
        this.homeX = x;
        this.homeY = y;
        this.homeZ = z;
        this.homeYaw = yaw;
        this.homePitch = pitch;
    }

    public LocalDateTime frozenUntil() { return frozenUntil; }
    public void frozenUntil(LocalDateTime frozenUntil) { this.frozenUntil = frozenUntil; }
    public boolean frozen() { return frozenUntil != null; }
}
