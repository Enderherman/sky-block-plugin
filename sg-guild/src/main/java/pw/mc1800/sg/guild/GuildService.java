package pw.mc1800.sg.guild;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import pw.mc1800.sg.common.hook.EconomyHook;
import pw.mc1800.sg.common.lang.Messages;
import pw.mc1800.sg.common.util.Cooldowns;
import pw.mc1800.sg.guild.land.LandCleaner;
import pw.mc1800.sg.guild.land.LandGrid;
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;
import pw.mc1800.sg.guild.model.Member;
import pw.mc1800.sg.guild.model.Role;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/** 公会的全部玩家操作。所有方法在主线程调用，提示文字都在 messages_zh_CN.yml。 */
public final class GuildService {

    private record Invite(int guildId, String inviter, long expires) {
    }

    private record Pending(String what, Runnable action, long expires) {
    }

    private final GuildPlugin plugin;
    private final GuildManager gm;
    private final Map<UUID, Invite> invites = new HashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Set<UUID> chatMode = new HashSet<>();
    private final Cooldowns<UUID> homeCooldown = new Cooldowns<>();
    private final Map<UUID, BukkitTask> homeWarmups = new HashMap<>();
    private final Set<Integer> cleaning = new HashSet<>();

    GuildService(GuildPlugin plugin, GuildManager gm) {
        this.plugin = plugin;
        this.gm = gm;
    }

    private GuildSettings s() {
        return plugin.settings();
    }

    private Messages msg() {
        return plugin.messages();
    }

    private EconomyHook eco() {
        return plugin.economy();
    }

    private String money(double v) {
        return eco().format(v);
    }

    /** 当前玩家的成员身份，没公会时提示并返回 null。 */
    private Member requireMember(Player p) {
        Member m = gm.member(p.getUniqueId());
        if (m == null) {
            msg().send(p, "no-guild");
        }
        return m;
    }

    private boolean requireRole(Player p, Member m, Role role) {
        if (!m.role().atLeast(role)) {
            msg().send(p, "no-permission-role", Messages.text("role", roleName(role)));
            return false;
        }
        return true;
    }

    private boolean lock(Player p, Guild g) {
        if (!gm.lock(g.id())) {
            msg().send(p, "busy");
            return false;
        }
        return true;
    }

    public String roleName(Role r) {
        return msg().raw("role." + r.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** 给公会所有在线成员发消息。 */
    void notifyGuild(Guild g, String key, TagResolver... r) {
        Component c = msg().get(key, r);
        for (Player p : gm.onlineMembers(g)) {
            p.sendMessage(c);
        }
    }

    // ================= 二次确认 =================

    private void askConfirm(Player p, String what, Runnable action, TagResolver... r) {
        pending.put(p.getUniqueId(), new Pending(what, action, System.currentTimeMillis() + s().confirmMillis()));
        msg().send(p, "confirm." + what, r);
        msg().send(p, "confirm.hint", Messages.text("seconds", s().confirmMillis() / 1000));
    }

    public void confirm(Player p) {
        Pending x = pending.remove(p.getUniqueId());
        if (x == null || x.expires() < System.currentTimeMillis()) {
            msg().send(p, "confirm.nothing");
            return;
        }
        x.action().run();
    }

    // ================= 创建 / 解散 =================

    public void create(Player p, String name) {
        if (gm.member(p.getUniqueId()) != null) {
            msg().send(p, "already-in-guild");
            return;
        }
        GuildSettings s = s();
        if (!checkName(p, name)) {
            return;
        }
        double cost = s.createCost();
        if (!eco().available()) {
            msg().send(p, "economy-unavailable");
            return;
        }
        if (!eco().has(p, cost)) {
            msg().send(p, "not-enough-money", Messages.text("cost", money(cost)));
            return;
        }
        if (!gm.reserveName(name) || !eco().withdraw(p, cost)) {
            gm.releaseName(name);
            msg().send(p, "not-enough-money", Messages.text("cost", money(cost)));
            return;
        }
        UUID uuid = p.getUniqueId();
        String pname = p.getName();
        int level = s.levels().getFirst().level();
        // 建会的人增益立刻生效：加入时间往前算
        LocalDateTime joined = LocalDateTime.now().minusHours(plugin.perkConfig().joinHours());
        gm.call("创建公会 " + name, c -> {
            int id = gm.repo().insertGuild(c, name, uuid, level);
            gm.repo().upsertMember(c, new Member(uuid, id, pname, Role.LEADER, 0, null, joined));
            gm.repo().log(c, id, uuid, "create", cost, name);
            return id;
        }, id -> {
            gm.releaseName(name);
            Guild g = new Guild(id, name, null, uuid, level, 0, 0, null, false, true, LocalDateTime.now());
            gm.putGuild(g);
            gm.putMember(g, new Member(uuid, id, pname, Role.LEADER, 0, null, joined));
            msg().send(p, "create.success", Messages.text("name", name), Messages.text("cost", money(cost)));
            Bukkit.broadcast(msg().get("create.broadcast", Messages.text("player", pname), Messages.text("name", name)));
            giveFreeLand(g, p);
        }, t -> {
            gm.releaseName(name);
            if (!eco().deposit(p, cost)) {
                plugin.getLogger().severe("创建公会失败后退款也失败！玩家 " + pname + " 应退 " + cost);
            }
            boolean dup = t.getCause() != null && t.getCause().getCause() instanceof SQLIntegrityConstraintViolationException;
            msg().send(p, dup ? "create.name-taken" : "db-busy", Messages.text("name", name));
        });
    }

    /** 名字长度、字符、是否重名；不合格时提示并返回 false。 */
    private boolean checkName(Player p, String name) {
        GuildSettings s = s();
        int len = name.codePointCount(0, name.length());
        if (len < s.nameMin() || len > s.nameMax() || !s.namePattern().matcher(name).matches()) {
            msg().send(p, "create.bad-name", Messages.text("min", s.nameMin()), Messages.text("max", s.nameMax()));
            return false;
        }
        if (gm.nameTaken(name)) {
            msg().send(p, "create.name-taken", Messages.text("name", name));
            return false;
        }
        return true;
    }

    // ================= 改名 =================

    /** 会长改公会名：默认从公会资金扣 rename.cost（rename.pay-from: player 时扣会长个人金币），二次确认。 */
    public void rename(Player p, String newName) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.LEADER)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        if (g.name().equals(newName)) {
            msg().send(p, "rename.same");
            return;
        }
        if (!checkName(p, newName)) {
            return;
        }
        double cost = s().renameCost();
        boolean fromGuild = s().renameFromGuildFunds();
        if (fromGuild ? g.funds() < cost : !eco().has(p, cost)) {
            sendNotEnough(p, g, cost, fromGuild);
            return;
        }
        askConfirm(p, fromGuild ? "rename-guild" : "rename-player", () -> doRename(p, g, newName),
                Messages.text("old", g.name()), Messages.text("name", newName), Messages.text("cost", money(cost)));
    }

    private void sendNotEnough(Player p, Guild g, double cost, boolean fromGuild) {
        if (fromGuild) {
            msg().send(p, "funds-not-enough", Messages.text("cost", money(cost)), Messages.text("funds", money(g.funds())));
        } else {
            msg().send(p, "not-enough-money", Messages.text("cost", money(cost)));
        }
    }

    private void doRename(Player p, Guild g, String newName) {
        Member m = gm.member(p.getUniqueId());
        if (gm.guild(g.id()) == null || m == null || m.guildId() != g.id() || m.role() != Role.LEADER) {
            return;
        }
        if (gm.nameTaken(newName)) {
            msg().send(p, "create.name-taken", Messages.text("name", newName));
            return;
        }
        double cost = s().renameCost();
        boolean fromGuild = s().renameFromGuildFunds();
        if (!lock(p, g)) {
            return;
        }
        if (!gm.reserveName(newName)) {
            gm.unlock(g.id());
            msg().send(p, "create.name-taken", Messages.text("name", newName));
            return;
        }
        if (!fromGuild && !eco().withdraw(p, cost)) {
            gm.releaseName(newName);
            gm.unlock(g.id());
            sendNotEnough(p, g, cost, false);
            return;
        }
        String oldName = g.name();
        UUID actor = p.getUniqueId();
        gm.call("公会改名", c -> {
            if (fromGuild && !gm.repo().addFunds(c, g.id(), -cost, false)) {
                return false;
            }
            gm.repo().rename(c, g.id(), newName);
            gm.repo().log(c, g.id(), actor, "rename", cost, oldName + " -> " + newName);
            return true;
        }, ok -> {
            gm.releaseName(newName);
            gm.unlock(g.id());
            if (!ok) {
                sendNotEnough(p, g, cost, true);
                return;
            }
            if (fromGuild) {
                g.funds(g.funds() - cost);
            }
            g.name(newName);
            Bukkit.broadcast(msg().get("rename.broadcast", Messages.text("old", oldName), Messages.text("name", newName)));
        }, t -> {
            gm.releaseName(newName);
            gm.unlock(g.id());
            if (!fromGuild && !eco().deposit(p, cost)) {
                plugin.getLogger().severe("改名失败后退款也失败！玩家 " + p.getName() + " 应退 " + cost);
            }
            boolean dup = t.getCause() != null && t.getCause().getCause() instanceof SQLIntegrityConstraintViolationException;
            msg().send(p, dup ? "create.name-taken" : "db-busy", Messages.text("name", newName));
        });
    }

    public void disband(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.LEADER)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        askConfirm(p, "disband", () -> doDisband(p, g, p.getUniqueId()), Messages.text("name", g.name()));
    }

    /** 解散（会长或管理员）。公会岛冻结 freeze-after-disband 后清空。 */
    void doDisband(CommandSender who, Guild g, UUID actor) {
        if (gm.guild(g.id()) == null) {
            return;
        }
        if (!gm.lock(g.id())) {
            msg().send(who, "busy");
            return;
        }
        LocalDateTime until = LocalDateTime.now().plusSeconds(s().freezeMillis() / 1000);
        gm.call("解散公会 " + g.name(), c -> {
            gm.repo().disband(c, g.id(), until);
            gm.repo().log(c, g.id(), actor, "disband", g.funds(), g.name());
            return null;
        }, v -> {
            gm.unlock(g.id());
            notifyGuild(g, "disband.notify", Messages.text("name", g.name()));
            gm.removeGuild(g);
            Land land = gm.land(g.id());
            if (land != null) {
                land.frozenUntil(until);
            }
            for (UUID u : g.members().keySet()) {
                chatMode.remove(u);
            }
            msg().send(who, "disband.success", Messages.text("name", g.name()));
        }, t -> {
            gm.unlock(g.id());
            msg().send(who, "db-busy");
        });
    }

    // ================= 成员 =================

    public void invite(Player p, String targetName) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.ELITE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            msg().send(p, "player-offline", Messages.text("player", targetName));
            return;
        }
        if (gm.member(target.getUniqueId()) != null) {
            msg().send(p, "invite.target-has-guild", Messages.text("player", target.getName()));
            return;
        }
        if (g.members().size() >= s().level(g.level()).maxMembers()) {
            msg().send(p, "guild-full");
            return;
        }
        invites.put(target.getUniqueId(), new Invite(g.id(), p.getName(), System.currentTimeMillis() + s().inviteMillis()));
        msg().send(p, "invite.sent", Messages.text("player", target.getName()));
        msg().send(target, "invite.received", Messages.text("player", p.getName()), Messages.text("name", g.name()),
                Messages.text("minutes", s().inviteMillis() / 60000));
    }

    public void accept(Player p) {
        Invite inv = invites.remove(p.getUniqueId());
        if (inv == null || inv.expires() < System.currentTimeMillis()) {
            msg().send(p, "invite.none");
            return;
        }
        if (gm.member(p.getUniqueId()) != null) {
            msg().send(p, "already-in-guild");
            return;
        }
        Guild g = gm.guild(inv.guildId());
        if (g == null) {
            msg().send(p, "invite.none");
            return;
        }
        if (g.members().size() >= s().level(g.level()).maxMembers()) {
            msg().send(p, "guild-full");
            return;
        }
        Member m = new Member(p.getUniqueId(), g.id(), p.getName(), Role.MEMBER, 0, null, LocalDateTime.now());
        gm.putMember(g, m);
        gm.saveMember(m);
        gm.log(g.id(), p.getUniqueId(), "join", null, p.getName());
        notifyGuild(g, "join.notify", Messages.text("player", p.getName()), Messages.text("name", g.name()));
        if (plugin.perkConfig().enabled()) {
            msg().send(p, "perks.join", Messages.text("hours", plugin.perkConfig().joinHours()));
        }
    }

    public void deny(Player p) {
        Invite inv = invites.remove(p.getUniqueId());
        if (inv == null) {
            msg().send(p, "invite.none");
            return;
        }
        msg().send(p, "invite.denied");
        Player inviter = Bukkit.getPlayerExact(inv.inviter());
        if (inviter != null) {
            msg().send(inviter, "invite.denied-notify", Messages.text("player", p.getName()));
        }
    }

    public void leave(Player p) {
        Member m = requireMember(p);
        if (m == null) {
            return;
        }
        if (m.role() == Role.LEADER) {
            msg().send(p, "leave.leader");
            return;
        }
        Guild g = gm.guild(m.guildId());
        removeMember(g, m, p.getUniqueId(), "leave");
        msg().send(p, "leave.success", Messages.text("name", g.name()));
        notifyGuild(g, "leave.notify", Messages.text("player", m.name()));
    }

    public void kick(Player p, String targetName) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        Member t = findMember(g, targetName);
        if (t == null) {
            msg().send(p, "member-not-found", Messages.text("player", targetName));
            return;
        }
        if (t.role().code() >= m.role().code()) {
            msg().send(p, "kick.higher");
            return;
        }
        removeMember(g, t, p.getUniqueId(), "kick");
        notifyGuild(g, "kick.notify", Messages.text("player", t.name()), Messages.text("by", p.getName()));
        Player tp = Bukkit.getPlayer(t.uuid());
        if (tp != null) {
            msg().send(tp, "kick.you", Messages.text("name", g.name()));
        }
    }

    private void removeMember(Guild g, Member t, UUID actor, String type) {
        gm.removeMember(g, t.uuid());
        chatMode.remove(t.uuid());
        gm.write("删除成员 " + t.name(), c -> gm.repo().deleteMember(c, t.uuid()));
        gm.log(g.id(), actor, type, null, t.name());
    }

    private Member findMember(Guild g, String name) {
        for (Member x : g.members().values()) {
            if (x.name().equalsIgnoreCase(name)) {
                return x;
            }
        }
        return null;
    }

    public void setRole(Player p, String targetName, String roleText) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Role role = Role.parse(roleText);
        if (role == null || role == Role.LEADER) {
            msg().send(p, "setrole.bad-role");
            return;
        }
        Guild g = gm.guild(m.guildId());
        Member t = findMember(g, targetName);
        if (t == null) {
            msg().send(p, "member-not-found", Messages.text("player", targetName));
            return;
        }
        boolean ok = m.role() == Role.LEADER
                ? t.role() != Role.LEADER
                : t.role().code() < Role.VICE.code() && role.code() < Role.VICE.code();
        if (!ok || t.uuid().equals(p.getUniqueId())) {
            msg().send(p, "setrole.cannot");
            return;
        }
        t.role(role);
        gm.saveMember(t);
        gm.log(g.id(), p.getUniqueId(), "role", null, t.name() + " -> " + role.name());
        notifyGuild(g, "setrole.notify", Messages.text("player", t.name()), Messages.text("role", roleName(role)));
    }

    public void transfer(Player p, String targetName) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.LEADER)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        Member t = findMember(g, targetName);
        if (t == null || t.uuid().equals(p.getUniqueId())) {
            msg().send(p, "member-not-found", Messages.text("player", targetName));
            return;
        }
        askConfirm(p, "transfer", () -> {
            if (gm.member(t.uuid()) != t || gm.member(m.uuid()) != m || m.role() != Role.LEADER) {
                return;
            }
            m.role(Role.VICE);
            t.role(Role.LEADER);
            g.leader(t.uuid());
            gm.saveMember(m);
            gm.saveMember(t);
            gm.saveGuild(g);
            gm.log(g.id(), p.getUniqueId(), "role", null, "transfer -> " + t.name());
            notifyGuild(g, "transfer.notify", Messages.text("player", t.name()));
        }, Messages.text("player", t.name()));
    }

    // ================= 资金 / 等级 / 签到 =================

    public void donate(Player p, double amount) {
        Member m = requireMember(p);
        if (m == null) {
            return;
        }
        amount = Math.floor(amount * 100) / 100;
        if (amount <= 0) {
            msg().send(p, "donate.bad-amount");
            return;
        }
        Guild g = gm.guild(m.guildId());
        if (!eco().available()) {
            msg().send(p, "economy-unavailable");
            return;
        }
        if (!eco().has(p, amount)) {
            msg().send(p, "not-enough-money", Messages.text("cost", money(amount)));
            return;
        }
        if (!lock(p, g)) {
            return;
        }
        if (!eco().withdraw(p, amount)) {
            gm.unlock(g.id());
            msg().send(p, "not-enough-money", Messages.text("cost", money(amount)));
            return;
        }
        double amt = amount;
        gm.call("捐献", c -> {
            gm.repo().addFunds(c, g.id(), amt, true);
            gm.repo().addDonated(c, p.getUniqueId(), amt);
            gm.repo().log(c, g.id(), p.getUniqueId(), "donate", amt, null);
            return null;
        }, v -> {
            gm.unlock(g.id());
            g.funds(g.funds() + amt);
            g.fundsTotal(g.fundsTotal() + amt);
            m.donated(m.donated() + amt);
            notifyGuild(g, "donate.notify", Messages.text("player", p.getName()), Messages.text("amount", money(amt)),
                    Messages.text("funds", money(g.funds())));
        }, t -> {
            gm.unlock(g.id());
            if (!eco().deposit(p, amt)) {
                plugin.getLogger().severe("捐献失败后退款也失败！玩家 " + p.getName() + " 应退 " + amt);
            }
            msg().send(p, "db-busy");
        });
    }

    public void upgrade(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        GuildSettings.LevelInfo next = s().nextLevel(g.level());
        if (next == null) {
            msg().send(p, "upgrade.max");
            return;
        }
        double cost = next.cost();
        if (g.funds() < cost) {
            msg().send(p, "funds-not-enough", Messages.text("cost", money(cost)), Messages.text("funds", money(g.funds())));
            return;
        }
        spendFunds(p, g, cost, "upgrade", "Lv" + next.level(), () -> {
            g.level(next.level());
            gm.saveGuild(g);
            notifyGuild(g, "upgrade.notify", Messages.text("level", next.level()),
                    Messages.text("members", next.maxMembers()), Messages.text("side", next.maxSide()));
            if (plugin.perkConfig().enabled()) {
                notifyGuild(g, "perks.upgraded", Messages.text("perks", String.join("；", plugin.infoGui().perkLines(next.level()))));
            }
        });
    }

    /** 从公会资金里扣钱（库里余额不够会失败），成功后在主线程执行 then。 */
    private void spendFunds(Player p, Guild g, double cost, String type, String detail, Runnable then) {
        if (!lock(p, g)) {
            return;
        }
        gm.call("公会花费 " + type, c -> {
            boolean ok = gm.repo().addFunds(c, g.id(), -cost, false);
            if (ok) {
                gm.repo().log(c, g.id(), p.getUniqueId(), type, cost, detail);
            }
            return ok;
        }, ok -> {
            gm.unlock(g.id());
            if (!ok) {
                msg().send(p, "funds-not-enough", Messages.text("cost", money(cost)), Messages.text("funds", money(g.funds())));
                return;
            }
            g.funds(g.funds() - cost);
            then.run();
        }, t -> {
            gm.unlock(g.id());
            msg().send(p, "db-busy");
        });
    }

    /** 系统给公会加资金（周目标、世界 BOSS），不算捐献。 */
    void systemFunds(Guild g, double amount, String type, String detail) {
        if (amount <= 0) {
            return;
        }
        gm.call("公会奖励 " + type, c -> {
            gm.repo().addFunds(c, g.id(), amount, false);
            gm.repo().log(c, g.id(), null, type, amount, detail);
            return null;
        }, v -> g.funds(g.funds() + amount),
                t -> plugin.getLogger().severe("公会 " + g.name() + " 的奖励没入账，应补 " + amount + "（" + type + "）"));
    }

    /** 公会宴：花公会资金，在线成员吃饱，全公会一段时间急迫 I。 */
    public void banquet(Player p) {
        Member m = requireMember(p);
        if (m == null) {
            return;
        }
        GuildPerks.Config c = plugin.perkConfig();
        if (!c.enabled() || c.banquetCost() <= 0) {
            msg().send(p, "perks.disabled");
            return;
        }
        if (!requireRole(p, m, Role.VICE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        if (banquetRunning(p, g)) {
            return;
        }
        if (g.funds() < c.banquetCost()) {
            sendNotEnough(p, g, c.banquetCost(), true);
            return;
        }
        askConfirm(p, "banquet", () -> doBanquet(p, g), Messages.text("cost", money(c.banquetCost())),
                Messages.text("minutes", c.banquetMillis() / 60_000));
    }

    private boolean banquetRunning(Player p, Guild g) {
        long left = plugin.weekly().banquetUntil(g.id()) - System.currentTimeMillis();
        if (left > 0) {
            msg().send(p, "banquet.running", Messages.text("minutes", left / 60_000 + 1));
        }
        return left > 0;
    }

    private void doBanquet(Player p, Guild g) {
        Member m = gm.member(p.getUniqueId());
        if (gm.guild(g.id()) == null || m == null || m.guildId() != g.id() || !m.role().atLeast(Role.VICE) || banquetRunning(p, g)) {
            return;
        }
        GuildPerks.Config c = plugin.perkConfig();
        spendFunds(p, g, c.banquetCost(), "banquet", null, () -> {
            plugin.weekly().banquet(g.id(), System.currentTimeMillis() + c.banquetMillis());
            for (Player q : gm.onlineMembers(g)) {
                q.setFoodLevel(20);
                q.setSaturation(20);
            }
            notifyGuild(g, "banquet.start", Messages.text("player", p.getName()), Messages.text("minutes", c.banquetMillis() / 60_000));
        });
    }

    public void signin(Player p) {
        Member m = requireMember(p);
        if (m == null) {
            return;
        }
        LocalDate today = LocalDate.now();
        if (today.equals(m.lastSignin()) || plugin.weekly().signedToday(p.getUniqueId())) {   // 退会再进也算签过
            msg().send(p, "signin.already");
            return;
        }
        int need = s().signinMinOnline();
        int have = plugin.weekly().onlineMinutes(p.getUniqueId());
        if (have < need) {
            msg().send(p, "signin.too-early", Messages.text("need", need), Messages.text("left", need - have));
            return;
        }
        Guild g = gm.guild(m.guildId());
        if (!lock(p, g)) {
            return;
        }
        double amount = s().signinFunds();
        LocalDate before = m.lastSignin();
        m.lastSignin(today);
        plugin.weekly().signed(p.getUniqueId(), true);
        gm.call("签到", c -> {
            gm.repo().addFunds(c, g.id(), amount, false);
            gm.repo().upsertMember(c, m);
            gm.repo().log(c, g.id(), p.getUniqueId(), "signin", amount, null);
            return null;
        }, v -> {
            gm.unlock(g.id());
            g.funds(g.funds() + amount);
            msg().send(p, "signin.success", Messages.text("amount", money(amount)), Messages.text("funds", money(g.funds())));
        }, t -> {
            gm.unlock(g.id());
            m.lastSignin(before);
            plugin.weekly().signed(p.getUniqueId(), false);
            msg().send(p, "db-busy");
        });
    }

    // ================= 设置 =================

    public void notice(Player p, String text) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        if (text.length() > s().noticeMax()) {
            msg().send(p, "notice.too-long", Messages.text("max", s().noticeMax()));
            return;
        }
        Guild g = gm.guild(m.guildId());
        g.notice(text);
        gm.saveGuild(g);
        notifyGuild(g, "notice.notify", Messages.text("notice", text));
    }

    public void toggleFriendlyFire(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        g.friendlyFire(!g.friendlyFire());
        gm.saveGuild(g);
        notifyGuild(g, g.friendlyFire() ? "ff.on" : "ff.off");
    }

    public void toggleMemberBuild(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.LEADER)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        g.memberBuild(!g.memberBuild());
        gm.saveGuild(g);
        notifyGuild(g, g.memberBuild() ? "build.on" : "build.off");
    }

    /** 开放/关闭公会传送点：开放后别人能在公会排行里点击传送到本公会岛的传送点。 */
    public void toggleWarp(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        if (!g.warpOpen() && gm.land(g.id()) == null) {
            msg().send(p, "land.none");
            return;
        }
        g.warpOpen(!g.warpOpen());
        gm.saveGuild(g);
        notifyGuild(g, g.warpOpen() ? "warp.on" : "warp.off");
    }

    /** 按名字去别的公会岛参观（对方要开放传送点；自己公会等同 /g home）。 */
    public void visit(Player p, String name) {
        Guild g = gm.guildByName(name);
        if (g == null) {
            msg().send(p, "guild-not-found", Messages.text("name", name));
            return;
        }
        visit(p, g);
    }

    public void visit(Player p, Guild g) {
        Member m = gm.member(p.getUniqueId());
        if (m != null && m.guildId() == g.id()) {
            home(p);
            return;
        }
        Land land = gm.land(g.id());
        World world = Bukkit.getWorld(s().worldName());
        if (land == null || land.frozen() || world == null) {
            msg().send(p, "warp.no-land", Messages.text("name", g.name()));
            return;
        }
        if (!g.warpOpen() && !p.hasPermission("sg.guild.admin")) {
            msg().send(p, "warp.closed", Messages.text("name", g.name()));
            return;
        }
        teleportWithWarmup(p, land, world, "warp.done", Messages.text("name", g.name()));
    }

    // ================= 聊天 =================

    public boolean inChatMode(UUID uuid) {
        return chatMode.contains(uuid);
    }

    public void toggleChat(Player p) {
        if (requireMember(p) == null) {
            return;
        }
        if (chatMode.remove(p.getUniqueId())) {
            msg().send(p, "chat.mode-off");
        } else {
            chatMode.add(p.getUniqueId());
            msg().send(p, "chat.mode-on");
        }
    }

    /** 可以在异步聊天线程调用。 */
    public void chat(Player p, String text) {
        Member m = gm.member(p.getUniqueId());
        if (m == null) {
            msg().send(p, "no-guild");
            return;
        }
        Guild g = gm.guild(m.guildId());
        if (g == null) {
            return;
        }
        Component c = msg().get("chat.format", Messages.text("name", g.name()), Messages.text("role", roleName(m.role())),
                Messages.text("player", p.getName()), Messages.text("message", text));
        for (Player x : gm.onlineMembers(g)) {
            x.sendMessage(c);
        }
        Bukkit.getConsoleSender().sendMessage(c);
    }

    void forget(UUID uuid) {
        chatMode.remove(uuid);
        pending.remove(uuid);
        BukkitTask t = homeWarmups.remove(uuid);
        if (t != null) {
            t.cancel();
        }
    }

    // ================= 查询 =================

    public void info(CommandSender to, String name) {
        Guild g;
        if (name == null) {
            if (!(to instanceof Player p) || (g = gm.guildOf(p.getUniqueId())) == null) {
                msg().send(to, "no-guild");
                return;
            }
        } else {
            g = gm.guildByName(name);
            if (g == null) {
                msg().send(to, "guild-not-found", Messages.text("name", name));
                return;
            }
        }
        GuildSettings.LevelInfo lv = s().level(g.level());
        Member leader = g.members().get(g.leader());
        Land land = gm.land(g.id());
        msg().send(to, "info.header", Messages.text("name", g.name()));
        msg().send(to, "info.leader", Messages.text("player", leader == null ? "?" : leader.name()));
        msg().send(to, "info.level", Messages.text("level", g.level()), Messages.text("members", g.members().size()),
                Messages.text("max", lv.maxMembers()));
        msg().send(to, "info.funds", Messages.text("funds", money(g.funds())), Messages.text("total", money(g.fundsTotal())));
        msg().send(to, "info.land", Messages.text("side", land == null ? 0 : land.side()), Messages.text("max", lv.maxSide()));
        msg().send(to, "info.settings", Messages.parsed("ff", msg().raw(g.friendlyFire() ? "word.on" : "word.off")),
                Messages.parsed("build", msg().raw(g.memberBuild() ? "word.on" : "word.off")));
        if (g.notice() != null && !g.notice().isEmpty()) {
            msg().send(to, "info.notice", Messages.text("notice", g.notice()));
        }
        List<Member> ms = new ArrayList<>(g.members().values());
        ms.sort(Comparator.comparingInt((Member x) -> -x.role().code()).thenComparing((Member x) -> x.name()));
        StringBuilder sb = new StringBuilder();
        for (Member x : ms) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(x.name()).append('(').append(roleName(x.role())).append(')');
        }
        msg().send(to, "info.members", Messages.text("list", sb.toString()));
    }

    public void list(CommandSender to, int page) {
        List<Guild> all = new ArrayList<>(gm.guilds());
        all.sort(Comparator.comparing(Guild::createdAt));
        page(to, all, page, "list.header", g -> msg().get("list.line", Messages.text("name", g.name()),
                Messages.text("level", g.level()), Messages.text("members", g.members().size())));
    }

    public void top(CommandSender to, String type) {
        ToDoubleFunction<Guild> key = switch (type) {
            case "members" -> g -> g.members().size();
            case "land" -> g -> {
                Land l = gm.land(g.id());
                return l == null ? 0 : (double) l.side() * l.side();
            };
            default -> Guild::fundsTotal;
        };
        List<Guild> all = new ArrayList<>(gm.guilds());
        all.sort(Comparator.comparingDouble(key).reversed());
        String t = switch (type) {
            case "members", "land" -> type;
            default -> "funds";
        };
        msg().send(to, "top.header." + t);
        int i = 0;
        for (Guild g : all) {
            if (++i > 10) {
                break;
            }
            double v = key.applyAsDouble(g);
            msg().send(to, "top.line", Messages.text("pos", i), Messages.text("name", g.name()),
                    Messages.text("value", t.equals("funds") ? money(v) : String.valueOf((long) v)));
        }
        if (i == 0) {
            msg().send(to, "list.empty");
        }
    }

    private <T> void page(CommandSender to, List<T> all, int page, String header, java.util.function.Function<T, Component> line) {
        int size = 10;
        int pages = Math.max(1, (all.size() + size - 1) / size);
        page = Math.min(Math.max(1, page), pages);
        msg().send(to, header, Messages.text("page", page), Messages.text("pages", pages));
        if (all.isEmpty()) {
            msg().send(to, "list.empty");
        }
        for (int i = (page - 1) * size; i < Math.min(all.size(), page * size); i++) {
            to.sendMessage(line.apply(all.get(i)));
        }
    }

    // ================= 公会地 =================

    public void landInfo(Player p) {
        Member m = requireMember(p);
        if (m == null) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        Land land = gm.land(g.id());
        GuildSettings s = s();
        if (land == null) {
            int first = s.nextTier(0);
            msg().send(p, "land.info-none", Messages.text("side", first),
                    Messages.text("cost", money(LandGrid.price(0, first, s.pricePerBlock()))));
            return;
        }
        int cx = s.grid().centerX(land.gridX());
        int cz = s.grid().centerZ(land.gridZ());
        msg().send(p, "land.info", Messages.text("side", land.side()), Messages.text("x", cx), Messages.text("z", cz),
                Messages.text("max", s.level(g.level()).maxSide()));
        int next = s.nextTier(land.side());
        if (next > 0) {
            msg().send(p, "land.info-next", Messages.text("side", next),
                    Messages.text("cost", money(LandGrid.price(land.side(), next, s.pricePerBlock()))));
        }
    }

    public void landBuy(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Guild g = gm.guild(m.guildId());
        GuildSettings s = s();
        Land land = gm.land(g.id());
        int current = land == null ? 0 : land.side();
        int next = s.nextTier(current);
        if (next < 0) {
            msg().send(p, "land.max");
            return;
        }
        int maxSide = s.level(g.level()).maxSide();
        if (next > maxSide) {
            msg().send(p, "land.need-upgrade", Messages.text("side", next), Messages.text("max", maxSide));
            return;
        }
        double cost = LandGrid.price(current, next, s.pricePerBlock());
        if (g.funds() < cost) {
            msg().send(p, "funds-not-enough", Messages.text("cost", money(cost)), Messages.text("funds", money(g.funds())));
            return;
        }
        if (land == null && Bukkit.getWorld(s.worldName()) == null) {
            msg().send(p, "land.no-world", Messages.text("world", s.worldName()));
            return;
        }
        askConfirm(p, current == 0 ? "land-buy" : "land-expand",
                () -> doLandBuy(p, g, current, next, cost),
                Messages.text("side", next), Messages.text("cost", money(cost)));
    }

    private void doLandBuy(Player p, Guild g, int from, int to, double cost) {
        if (gm.guild(g.id()) == null) {
            return;
        }
        Land existing = gm.land(g.id());
        if ((existing == null ? 0 : existing.side()) != from) {
            msg().send(p, "busy");
            return;
        }
        GuildSettings s = s();
        World world = Bukkit.getWorld(s.worldName());
        if (existing == null && world == null) {
            msg().send(p, "land.no-world", Messages.text("world", s.worldName()));
            return;
        }
        Land land;
        if (existing == null) {
            int[] cell = s.grid().nextFree(gm::cellUsed);
            land = new Land(g.id(), s.worldName(), cell[0], cell[1], to);
            gm.putLand(land); // 先占住格子，防止同时有两个公会分到同一格
        } else {
            land = existing;
        }
        if (!lock(p, g)) {
            if (existing == null) {
                gm.removeLand(land);
            }
            return;
        }
        int oldSide = land.side();
        land.side(to);
        gm.call("买地", c -> {
            boolean ok = gm.repo().addFunds(c, g.id(), -cost, false);
            if (ok) {
                gm.repo().upsertLand(c, land);
                gm.repo().log(c, g.id(), p.getUniqueId(), "buy_land", cost, from + " -> " + to);
            }
            return ok;
        }, ok -> {
            gm.unlock(g.id());
            if (!ok) {
                rollbackLand(existing, land, oldSide);
                msg().send(p, "funds-not-enough", Messages.text("cost", money(cost)), Messages.text("funds", money(g.funds())));
                return;
            }
            g.funds(g.funds() - cost);
            if (existing == null) {
                createIsland(land, world);
                notifyGuild(g, "land.bought", Messages.text("side", to), Messages.text("cost", money(cost)));
                if (p.isOnline()) {
                    p.teleportAsync(homeOf(land, world));
                }
            } else {
                notifyGuild(g, "land.expanded", Messages.text("side", to), Messages.text("cost", money(cost)));
            }
        }, t -> {
            gm.unlock(g.id());
            rollbackLand(existing, land, oldSide);
            msg().send(p, "db-busy");
        });
    }

    private void rollbackLand(Land existing, Land land, int oldSide) {
        if (existing == null) {
            gm.removeLand(land);
        } else {
            land.side(oldSide);
        }
    }

    /** 在格子中心生成初始岛并把传送点设在岛上。 */
    private void createIsland(Land land, World world) {
        GuildSettings s = s();
        int cx = s.grid().centerX(land.gridX());
        int cz = s.grid().centerZ(land.gridZ());
        if (s.flat()) {
            // 平地模式：地已经是平的，传送点放在地中心的地面上
            land.home(cx + 0.5, (double) s.flatGroundY() + 1, cz + 0.5, 0f, 0f);
            gm.saveLand(land);
            return;
        }
        plugin.islandBuilder().build(world, cx, s.islandY(), cz, s.islandSize(), s.schematic());
        int y = world.getHighestBlockYAt(cx, cz) + 1;
        if (y <= world.getMinHeight() + 1) {
            y = s.islandY() + 1;
        }
        land.home(cx + 0.5, (double) y, cz + 0.5, 0f, 0f);
        gm.saveLand(land);
    }

    Location homeOf(Land land, World world) {
        if (land.hasHome()) {
            return new Location(world, land.homeX(), land.homeY(), land.homeZ(), land.homeYaw(), land.homePitch());
        }
        GuildSettings s = s();
        return new Location(world, s.grid().centerX(land.gridX()) + 0.5, (s.flat() ? s.flatGroundY() : s.islandY()) + 1,
                s.grid().centerZ(land.gridZ()) + 0.5);
    }

    public void home(Player p) {
        Member m = requireMember(p);
        if (m == null) {
            return;
        }
        Land land = gm.land(m.guildId());
        World world = Bukkit.getWorld(s().worldName());
        if (land == null || world == null) {
            msg().send(p, "land.none");
            return;
        }
        teleportWithWarmup(p, land, world, "home.done");
    }

    /** 冷却 + 读条（不能移动）后传送到公会岛传送点。 */
    private void teleportWithWarmup(Player p, Land land, World world, String doneKey, TagResolver... r) {
        long left = homeCooldown.remaining(p.getUniqueId());
        if (left > 0 && !p.hasPermission("sg.guild.admin")) {
            msg().send(p, "home.cooldown", Messages.text("seconds", (left + 999) / 1000));
            return;
        }
        long warm = s().homeWarmupMillis();
        if (warm <= 0 || p.hasPermission("sg.guild.admin")) {
            teleportHome(p, land, world, doneKey, r);
            return;
        }
        BukkitTask old = homeWarmups.remove(p.getUniqueId());
        if (old != null) {
            old.cancel();
        }
        msg().send(p, "home.warmup", Messages.text("seconds", warm / 1000.0));
        Location start = p.getLocation();
        long end = System.currentTimeMillis() + warm;
        BukkitTask[] holder = new BukkitTask[1];
        holder[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline()) {
                holder[0].cancel();
                homeWarmups.remove(p.getUniqueId());
                return;
            }
            if (!p.getWorld().equals(start.getWorld()) || p.getLocation().distanceSquared(start) > 0.25) {
                holder[0].cancel();
                homeWarmups.remove(p.getUniqueId());
                msg().send(p, "home.moved");
                return;
            }
            long remain = end - System.currentTimeMillis();
            if (remain <= 0) {
                holder[0].cancel();
                homeWarmups.remove(p.getUniqueId());
                teleportHome(p, land, world, doneKey, r);
            } else {
                msg().actionBar(p, "home.countdown", Messages.text("seconds", (remain + 999) / 1000));
            }
        }, 5L, 5L);
        homeWarmups.put(p.getUniqueId(), holder[0]);
    }

    private void teleportHome(Player p, Land land, World world, String doneKey, TagResolver... r) {
        homeCooldown.start(p.getUniqueId(), s().homeCooldownMillis());
        p.teleportAsync(homeOf(land, world)).thenAccept(ok -> {
            if (ok) {
                msg().send(p, doneKey, r);
            }
        });
    }

    public void setHome(Player p) {
        Member m = requireMember(p);
        if (m == null || !requireRole(p, m, Role.VICE)) {
            return;
        }
        Land here = gm.landAt(p.getLocation());
        if (here == null || here.guildId() != m.guildId()) {
            msg().send(p, "home.not-in-land");
            return;
        }
        Location l = p.getLocation();
        here.home(l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        gm.saveLand(here);
        msg().send(p, "home.set");
    }

    // ================= 免费初始公会岛 =================

    /**
     * 送一块免费的初始公会岛（边长 land.free-initial-side，默认 50）。已有地或公会世界没加载时什么都不做。
     * 写库成功后才生成岛；who 不为 null 时把他传送上去。
     *
     * @return 是否开始发放
     */
    boolean giveFreeLand(Guild g, Player who) {
        GuildSettings s = s();
        int side = s.freeInitialSide();
        if (side <= 0 || gm.land(g.id()) != null) {
            return false;
        }
        World world = Bukkit.getWorld(s.worldName());
        if (world == null) {
            plugin.getLogger().warning("公会世界 " + s.worldName() + " 没加载，公会 " + g.name() + " 的免费公会岛等下次启动再补");
            return false;
        }
        int[] cell = s.grid().nextFree(gm::cellUsed);
        Land land = new Land(g.id(), s.worldName(), cell[0], cell[1], side);
        gm.putLand(land); // 先占格子
        gm.call("发放免费公会岛", c -> {
            gm.repo().upsertLand(c, land);
            gm.repo().log(c, g.id(), null, "free_land", 0.0, String.valueOf(side));
            return null;
        }, v -> {
            createIsland(land, world);
            notifyGuild(g, "land.free", Messages.text("side", side));
            if (who != null && who.isOnline()) {
                who.teleportAsync(homeOf(land, world));
            }
        }, t -> gm.removeLand(land));
        return true;
    }

    /** 开服时调用：给还没有公会岛的公会补发免费初始岛。 */
    void backfillFreeLands() {
        int n = 0;
        for (Guild g : List.copyOf(gm.guilds())) {
            if (gm.land(g.id()) == null && giveFreeLand(g, null)) {
                n++;
            }
        }
        if (n > 0) {
            plugin.getLogger().info("已给 " + n + " 个没有公会岛的公会补发免费初始岛");
        }
    }

    public void adminGiveLand(CommandSender sender, String name) {
        Guild g = gm.guildByName(name);
        if (g == null) {
            msg().send(sender, "guild-not-found", Messages.text("name", name));
            return;
        }
        if (gm.land(g.id()) != null) {
            msg().send(sender, "admin.has-land", Messages.text("name", g.name()));
            return;
        }
        if (!giveFreeLand(g, null)) {
            msg().send(sender, "land.no-world", Messages.text("world", s().worldName()));
            return;
        }
        msg().send(sender, "admin.giveland-done", Messages.text("name", g.name()));
    }

    // ================= 冻结到期清理 =================

    /** 定时调用：冻结到期的公会岛开始清空，清完删掉记录、释放格子。 */
    void tickFrozenLands() {
        World world = Bukkit.getWorld(s().worldName());
        if (world == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (Land land : List.copyOf(gm.lands())) {
            if (!land.frozen() || land.frozenUntil().isAfter(now) || !cleaning.add(land.guildId())) {
                continue;
            }
            GuildSettings s = s();
            int cx = s.grid().centerX(land.gridX());
            int cz = s.grid().centerZ(land.gridZ());
            int side = land.side();
            plugin.getLogger().info("开始清空已解散公会 #" + land.guildId() + " 的公会岛（" + cx + ", " + cz + "，边长 " + side + "）");
            new LandCleaner(world, s.grid().min(cx, side), s.grid().max(cx, side), s.grid().min(cz, side), s.grid().max(cz, side),
                    s.clearBlocksPerTick(), () -> {
                gm.removeLand(land);
                cleaning.remove(land.guildId());
                gm.write("删除公会地", c -> gm.repo().deleteLand(c, land.guildId()));
                plugin.getLogger().info("公会岛 #" + land.guildId() + " 已清空，格子已释放");
            }, s.flatPattern()).runTaskTimer(plugin, 1L, 1L);
        }
    }

    // ================= 管理员 =================

    public void adminDisband(CommandSender sender, String name) {
        Guild g = gm.guildByName(name);
        if (g == null) {
            msg().send(sender, "guild-not-found", Messages.text("name", name));
            return;
        }
        doDisband(sender, g, sender instanceof Player p ? p.getUniqueId() : null);
    }

    public void adminFunds(CommandSender sender, String name, boolean set, double amount) {
        Guild g = gm.guildByName(name);
        if (g == null) {
            msg().send(sender, "guild-not-found", Messages.text("name", name));
            return;
        }
        if (!gm.lock(g.id())) {
            msg().send(sender, "busy");
            return;
        }
        double target = set ? amount : g.funds() + amount;
        double value = Math.max(0, target);
        UUID actor = sender instanceof Player p ? p.getUniqueId() : null;
        gm.call("管理员改资金", c -> {
            gm.repo().setFunds(c, g.id(), value);
            gm.repo().log(c, g.id(), actor, "admin_funds", value, set ? "set" : "add " + amount);
            return null;
        }, v -> {
            gm.unlock(g.id());
            g.funds(value);
            msg().send(sender, "admin.funds-done", Messages.text("name", g.name()), Messages.text("funds", money(value)));
        }, t -> {
            gm.unlock(g.id());
            msg().send(sender, "db-busy");
        });
    }

    public void adminLand(CommandSender sender, String name, int side) {
        Guild g = gm.guildByName(name);
        Land land = g == null ? null : gm.land(g.id());
        if (land == null) {
            msg().send(sender, "guild-not-found", Messages.text("name", name));
            return;
        }
        if (side < 1 || side > s().grid().spacing()) {
            msg().send(sender, "admin.bad-side", Messages.text("max", s().grid().spacing()));
            return;
        }
        land.side(side);
        gm.saveLand(land);
        gm.log(g.id(), sender instanceof Player p ? p.getUniqueId() : null, "admin_land", null, String.valueOf(side));
        msg().send(sender, "admin.land-done", Messages.text("name", g.name()), Messages.text("side", side));
    }

    public void adminTp(Player p, String name) {
        Guild g = gm.guildByName(name);
        Land land = g == null ? null : gm.land(g.id());
        World world = Bukkit.getWorld(s().worldName());
        if (land == null || world == null) {
            msg().send(p, "guild-not-found", Messages.text("name", name));
            return;
        }
        p.teleportAsync(homeOf(land, world));
    }

    static String date(LocalDateTime t) {
        return t == null ? "-" : t.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }
}
