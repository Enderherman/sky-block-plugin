package pw.mc1800.sg.abyss;

import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 塔外的队伍：邀请、加入、退出、出发前大家点准备。只存在内存里，下线就算退队。 */
final class Parties {

    static final int MAX = 4;
    private static final long INVITE_MS = 60_000;
    private static final long READY_MS = 30_000;

    /** 一支队伍，第一个是队长。 */
    static final class Party {
        final List<UUID> members = new ArrayList<>();
        /** 正在等大家准备：谁点过了；null = 没在等。 */
        Set<UUID> ready;
        long readyUntil;
        int floor;
        int heat;

        UUID leader() {
            return members.getFirst();
        }
    }

    private record Invite(Party party, long until) {
    }

    private final AbyssPlugin plugin;
    private final Map<UUID, Party> of = new HashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();

    Parties(AbyssPlugin plugin) {
        this.plugin = plugin;
    }

    Party get(Player p) {
        return of.get(p.getUniqueId());
    }

    private void say(Player p, String s) {
        p.sendMessage(Text.c(Text.TAG + s));
    }

    void sayAll(Party y, String s) {
        for (UUID id : y.members) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                say(p, s);
            }
        }
    }

    void invite(Player from, String name) {
        Player to = Bukkit.getPlayerExact(name);
        if (to == null || !from.canSee(to)) {
            say(from, "&c" + name + " 不在线");
            return;
        }
        if (to == from) {
            say(from, "&c不能邀请自己");
            return;
        }
        Party y = get(from);
        if (y != null && !y.leader().equals(from.getUniqueId())) {
            say(from, "&c只有队长能邀请人");
            return;
        }
        if (of.containsKey(to.getUniqueId())) {
            say(from, "&c" + to.getName() + " 已经在别的队伍里了");
            return;
        }
        if (y != null && y.members.size() >= MAX) {
            say(from, "&c队伍满了，最多 " + MAX + " 个人");
            return;
        }
        if (y == null) {
            y = new Party();
            y.members.add(from.getUniqueId());
            of.put(from.getUniqueId(), y);
        }
        invites.put(to.getUniqueId(), new Invite(y, System.currentTimeMillis() + INVITE_MS));
        say(from, "已邀请 &e" + to.getName());
        to.sendMessage(Text.c(Text.TAG + "&e" + from.getName() + " &f邀请你一起爬塔 &a&n[点这里加入]&7（1 分钟内有效）")
                .clickEvent(ClickEvent.runCommand("/shenyuan jieshou")));
        to.playSound(to, Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.2f);
    }

    void accept(Player p) {
        Invite i = invites.remove(p.getUniqueId());
        if (i == null || i.until < System.currentTimeMillis() || i.party.members.isEmpty()
                || of.get(i.party.leader()) != i.party) {
            say(p, "&c没有可以接受的邀请，或者已经过期了");
            return;
        }
        if (of.containsKey(p.getUniqueId())) {
            say(p, "&c你已经在队伍里了，先退出再加入");
            return;
        }
        if (i.party.members.size() >= MAX) {
            say(p, "&c这个队伍满了");
            return;
        }
        i.party.members.add(p.getUniqueId());
        i.party.ready = null;
        of.put(p.getUniqueId(), i.party);
        sayAll(i.party, "&a" + p.getName() + " 加入了队伍 &7（" + i.party.members.size() + "/" + MAX + "）");
    }

    void leave(Player p) {
        Party y = of.remove(p.getUniqueId());
        if (y == null) {
            return;
        }
        boolean lead = y.leader().equals(p.getUniqueId());
        y.members.remove(p.getUniqueId());
        y.ready = null;
        say(p, "你离开了队伍");
        if (y.members.size() == 1) {
            sayAll(y, "只剩你一个人，队伍解散了");
            of.remove(y.leader());
            y.members.clear();
        } else if (!y.members.isEmpty()) {
            Player now = Bukkit.getPlayer(y.leader());
            sayAll(y, "&7" + p.getName() + " 离开了队伍" + (lead && now != null ? "，现在的队长是 " + now.getName() : ""));
        }
    }

    void kick(Player by, UUID id) {
        Party y = get(by);
        Player p = Bukkit.getPlayer(id);
        if (y == null || p == null || p == by || !y.leader().equals(by.getUniqueId()) || !y.members.contains(id)) {
            return;
        }
        leave(p);
    }

    /** 队长点出发：没人缺席就挨个点准备，都准备好才进塔。 */
    void askReady(Player lead, int floor, int heat) {
        Party y = get(lead);
        if (y == null) {
            return;
        }
        if (!y.leader().equals(lead.getUniqueId())) {
            say(lead, "&c等队长点出发");
            return;
        }
        for (UUID id : y.members) {
            Player p = Bukkit.getPlayer(id);
            String why = p == null ? "不在线" : plugin.cannotEnter(p);
            if (why != null) {
                say(lead, "&c还不能出发：" + (p == null ? "有队员" : p.getName()) + why);
                return;
            }
            if (floor > 1 && plugin.store().best(id) < floor + 4) {
                say(lead, "&c" + p.getName() + " 还没解锁从第 " + floor + " 层开始");
                return;
            }
        }
        y.ready = new HashSet<>(Set.of(lead.getUniqueId()));
        y.readyUntil = System.currentTimeMillis() + READY_MS;
        y.floor = floor;
        y.heat = heat;
        for (UUID id : y.members) {
            Player p = Bukkit.getPlayer(id);
            if (p != lead) {
                p.sendMessage(Text.c(Text.TAG + "&e队长要出发了 &f从第 " + floor + " 层开始" + (heat > 0 ? "，侵蚀 " + heat : "")
                        + " &a&n[点这里准备]&7（30 秒内）").clickEvent(ClickEvent.runCommand("/shenyuan zhunbei")));
                p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.5f);
            }
        }
        say(lead, "等队员点准备，30 秒内有效");
        go(y);
    }

    void ready(Player p) {
        Party y = get(p);
        if (y == null || y.ready == null || System.currentTimeMillis() > y.readyUntil) {
            say(p, "&c现在没有在等你准备");
            return;
        }
        if (y.ready.add(p.getUniqueId())) {
            sayAll(y, "&a" + p.getName() + " 准备好了 &7（" + y.ready.size() + "/" + y.members.size() + "）");
        }
        go(y);
    }

    private void go(Party y) {
        if (y.ready.size() < y.members.size()) {
            return;
        }
        y.ready = null;
        List<Player> l = new ArrayList<>();
        for (UUID id : y.members) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) {
                sayAll(y, "&c有队员不在线，没出发");
                return;
            }
            l.add(p);
        }
        plugin.start(l, y.floor, y.heat, false);
    }

    void quit(Player p) {
        invites.remove(p.getUniqueId());
        leave(p);
    }
}
