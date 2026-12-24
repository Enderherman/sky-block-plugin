package pw.mc1800.sg.guild.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** 公会成员。 */
public final class Member {

    private final UUID uuid;
    private final int guildId;
    private String name;
    private Role role;
    private double donated;
    private LocalDate lastSignin;
    private final LocalDateTime joinedAt;

    public Member(UUID uuid, int guildId, String name, Role role, double donated, LocalDate lastSignin,
                  LocalDateTime joinedAt) {
        this.uuid = uuid;
        this.guildId = guildId;
        this.name = name;
        this.role = role;
        this.donated = donated;
        this.lastSignin = lastSignin;
        this.joinedAt = joinedAt;
    }

    public LocalDateTime joinedAt() { return joinedAt; }
    public UUID uuid() { return uuid; }
    public int guildId() { return guildId; }
    public String name() { return name; }
    public void name(String name) { this.name = name; }
    public Role role() { return role; }
    public void role(Role role) { this.role = role; }
    public double donated() { return donated; }
    public void donated(double donated) { this.donated = donated; }
    public LocalDate lastSignin() { return lastSignin; }
    public void lastSignin(LocalDate lastSignin) { this.lastSignin = lastSignin; }
}
