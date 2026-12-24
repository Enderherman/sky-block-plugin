package pw.mc1800.sg.quest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 新人引导（config.yml 的 guide）：第一次进服在聊天框给几个能点的按钮，做完一步告诉他下一步。
 * 跟着一个章节（guide.chapter）走，只管注册没几天的人；这一章做完就不再出声。
 */
final class Guide {

    private final QuestPlugin pl;
    /** 提醒过「做到了，去领奖」的任务，不重复提醒 */
    private final Map<UUID, String> told = new HashMap<>();

    Guide(QuestPlugin pl) {
        this.pl = pl;
    }

    private ConfigurationSection cfg() {
        return pl.getConfig().getConfigurationSection("guide");
    }

    /** 这个人现在归引导管：返回章节，不归就是 null。 */
    private Chapter chapter(Player p) {
        ConfigurationSection c = cfg();
        if (c == null || !c.getBoolean("enabled", false)) {
            return null;
        }
        Chapter ch = pl.chapters.get(c.getString("chapter", ""));
        long age = System.currentTimeMillis() - p.getFirstPlayed();
        if (ch == null || p.getFirstPlayed() > 0 && age > c.getLong("new-days", 7) * 86_400_000L) {
            return null;
        }
        return pl.chapterDone(ch, pl.data(p)) ? null : ch;
    }

    private Quest current(Chapter ch, PData d) {
        for (Quest q : ch.quests) {
            if (pl.status(q, d) == QuestPlugin.St.OPEN) {
                return q;
            }
        }
        return null;
    }

    private boolean met(Player p, Quest q, PData d) {
        return q.conds.stream().allMatch(c -> c.met(pl, p, d));
    }

    void join(Player p) {
        told.remove(p.getUniqueId());
        if (chapter(p) == null) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            Chapter ch = p.isOnline() ? chapter(p) : null;
            if (ch == null) {
                return;
            }
            PData d = pl.data(p);
            if (d.seen || !d.done.isEmpty()) {
                d.seen = true;
                d.dirty = true;
                next(p, ch);
                return;
            }
            d.seen = true;
            d.dirty = true;
            for (String l : cfg().getStringList("welcome")) {
                p.sendMessage(Text.c(l.replace("{player}", p.getName())));
            }
            Component row = Component.empty();
            for (Map<?, ?> b : cfg().getMapList("buttons")) {
                row = row.append(button(String.valueOf(b.get("text")), String.valueOf(b.get("command")), String.valueOf(b.get("hover"))))
                        .append(Component.text("  "));
            }
            p.sendMessage(row);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.2f);
        }, cfg().getLong("delay-ticks", 100));
    }

    /** 领完一个任务：说下一步做什么。 */
    void claimed(Player p, Quest q) {
        Chapter ch = chapter(p);
        if (ch != null && q.chapter == ch) {
            next(p, ch);
        }
    }

    private void next(Player p, Chapter ch) {
        PData d = pl.data(p);
        Quest q = current(ch, d);
        if (q == null || met(p, q, d)) {
            return;   // 已经做到的由 tick 提醒领奖
        }
        String how = q.desc.stream().filter(s -> !s.startsWith("&7")).findFirst().orElse("");
        Component line = Text.c("&a[新手引导] &f下一步：" + q.name + " &7" + QuestPlugin.strip(how) + " ");
        ConfigurationSection s = cfg().getConfigurationSection("steps." + q.id.substring(ch.id.length() + 1));
        p.sendMessage(line.append(s == null ? button("&b&l[看任务]", "/renwu", "打开生存任务")
                : button(s.getString("text", "&b&l[点我]"), s.getString("command", "/renwu"), s.getString("hover", ""))));
    }

    /** 做到了还没领：提醒一次。 */
    void tick(Player p) {
        Chapter ch = chapter(p);
        if (ch == null) {
            return;
        }
        PData d = pl.data(p);
        Quest q = current(ch, d);
        if (!d.seen || q == null || q.id.equals(told.get(p.getUniqueId())) || !met(p, q, d)) {
            return;
        }
        told.put(p.getUniqueId(), q.id);
        p.sendMessage(Text.c("&a[新手引导] &f「" + QuestPlugin.strip(q.name) + "」做到了！ ")
                .append(button("&6&l[点我领奖]", "/renwu", "打开生存任务领奖")));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
    }

    void quit(Player p) {
        told.remove(p.getUniqueId());
    }

    private static Component button(String text, String command, String hover) {
        Component c = Text.c(text).clickEvent(ClickEvent.runCommand(command));
        return hover.isEmpty() || hover.equals("null") ? c : c.hoverEvent(HoverEvent.showText(Text.c(hover)));
    }
}
