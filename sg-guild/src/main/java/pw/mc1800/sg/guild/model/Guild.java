package pw.mc1800.sg.guild.model;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 一个公会（内存里的真实状态；本区只有这一个服务端写它）。 */
public final class Guild {

    private final int id;
    private String name;
    private String tag;
    private UUID leader;
    private int level;
    private double funds;
    private double fundsTotal;
    private String notice;
    private boolean friendlyFire;
    private boolean memberBuild;
    /** 公会传送点是否对外开放（开放后别人能从公会排行点击传送过来） */
    private boolean warpOpen;
    private final LocalDateTime createdAt;
    private final Map<UUID, Member> members = new ConcurrentHashMap<>();

    public Guild(int id, String name, String tag, UUID leader, int level, double funds, double fundsTotal,
                 String notice, boolean friendlyFire, boolean memberBuild, LocalDateTime createdAt) {
        this.id = id;
        this.name = name;
        this.tag = tag;
        this.leader = leader;
        this.level = level;
        this.funds = funds;
        this.fundsTotal = fundsTotal;
        this.notice = notice;
        this.friendlyFire = friendlyFire;
        this.memberBuild = memberBuild;
        this.createdAt = createdAt;
    }

    public int id() { return id; }
    public String name() { return name; }
    public void name(String name) { this.name = name; }
    public String tag() { return tag; }
    public void tag(String tag) { this.tag = tag; }
    public UUID leader() { return leader; }
    public void leader(UUID leader) { this.leader = leader; }
    public int level() { return level; }
    public void level(int level) { this.level = level; }
    public double funds() { return funds; }
    public void funds(double funds) { this.funds = funds; }
    public double fundsTotal() { return fundsTotal; }
    public void fundsTotal(double fundsTotal) { this.fundsTotal = fundsTotal; }
    public String notice() { return notice; }
    public void notice(String notice) { this.notice = notice; }
    public boolean friendlyFire() { return friendlyFire; }
    public void friendlyFire(boolean friendlyFire) { this.friendlyFire = friendlyFire; }
    public boolean memberBuild() { return memberBuild; }
    public void memberBuild(boolean memberBuild) { this.memberBuild = memberBuild; }
    public boolean warpOpen() { return warpOpen; }
    public void warpOpen(boolean warpOpen) { this.warpOpen = warpOpen; }
    public LocalDateTime createdAt() { return createdAt; }
    public Map<UUID, Member> members() { return members; }

    public String displayTag() {
        return tag == null || tag.isEmpty() ? name : tag;
    }
}
