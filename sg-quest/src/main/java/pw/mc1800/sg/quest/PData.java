package pw.mc1800.sg.quest;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 一个玩家的任务数据：data/<uuid>.yml */
final class PData {

    final UUID id;
    /** 任务 id → 完成时间（每日委托是上次完成时间） */
    final Map<String, Long> done = new HashMap<>();
    final Set<String> worlds = new HashSet<>();
    final Set<String> structures = new HashSet<>();
    final Set<String> commands = new HashSet<>();
    /** 已经领过章节奖励的章节 id（1.0.5 起记账，章节加了任务也不会重发） */
    final Set<String> chapterRewards = new HashSet<>();
    /** 已经发过的章节称号 */
    final Set<String> titles = new HashSet<>();
    /** 委托板：daily / weekly / city */
    final Map<String, Daily.Board> boards = new HashMap<>();
    /** 委托用到的 PAPI 数值到过的最高点（变量 → 数值） */
    final Map<String, Long> highs = new HashMap<>();
    int lowestY = Integer.MAX_VALUE;
    /** 进过服（新手引导只在第一次弹界面） */
    boolean seen;
    boolean dirty;

    PData(UUID id) {
        this.id = id;
    }

    static PData load(File dir, UUID id) {
        PData d = new PData(id);
        File f = new File(dir, id + ".yml");
        if (!f.exists()) {
            return d;
        }
        YamlConfiguration y = SafeYaml.load(f, org.bukkit.Bukkit.getLogger());
        ConfigurationSection s = y.getConfigurationSection("done");
        if (s != null) {
            // 任务 id 形如「章节.任务」，YAML 里会存成嵌套结构，所以要读到最深一层。
            // 1.0.2 及以前只读第一层，读到的是章节名 = 0，再存盘就把整章记录抹掉了（任务能重复领）。
            for (String k : s.getKeys(true)) {
                if (s.isConfigurationSection(k)) {
                    continue;
                }
                long t = s.getLong(k);
                if (t > 0) {
                    d.done.put(k, t);
                }
            }
        }
        d.worlds.addAll(y.getStringList("worlds"));
        d.structures.addAll(y.getStringList("structures"));
        d.commands.addAll(y.getStringList("commands"));
        d.chapterRewards.addAll(y.getStringList("chapter-rewards"));
        d.titles.addAll(y.getStringList("titles"));
        for (String h : y.getStringList("highs")) {
            int i = h.lastIndexOf(' ');
            if (i > 0) {
                d.highs.put(h.substring(0, i), Long.parseLong(h.substring(i + 1)));
            }
        }
        d.lowestY = y.getInt("lowest-y", Integer.MAX_VALUE);
        d.seen = y.getBoolean("seen", false);
        ConfigurationSection bs = y.getConfigurationSection("boards");
        if (bs != null) {
            for (String k : bs.getKeys(false)) {
                d.boards.put(k, Daily.Board.load(bs.getConfigurationSection(k)));
            }
        }
        d.mergeRestore(dir);
        return d;
    }

    /**
     * 补回被 1.0.2 及以前抹掉的完成记录：插件目录下 restore/<uuid>.yml（旧备份）里有、现在没有的，
     * 按较晚的时间并回来。并完把备份改名成 .merged，只做一次。
     */
    private void mergeRestore(File dir) {
        File f = new File(new File(dir.getParentFile(), "restore"), id + ".yml");
        if (!f.exists()) {
            return;
        }
        ConfigurationSection s = YamlConfiguration.loadConfiguration(f).getConfigurationSection("done");
        int n = 0;
        if (s != null) {
            for (String k : s.getKeys(true)) {
                if (s.isConfigurationSection(k)) {
                    continue;
                }
                long t = s.getLong(k);
                if (t > 0 && done.getOrDefault(k, 0L) < t) {
                    done.put(k, t);
                    n++;
                }
            }
        }
        dirty = true;
        save(dir);
        f.renameTo(new File(f.getParentFile(), id + ".yml.merged"));
        org.bukkit.Bukkit.getLogger().info("[SG-Quest] 补回 " + id + " 的任务记录 " + n + " 条");
    }

    void save(File dir) {
        if (!dirty) {
            return;
        }
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Long> e : done.entrySet()) {
            y.set("done." + e.getKey(), e.getValue());
        }
        y.set("worlds", worlds.stream().sorted().toList());
        y.set("structures", structures.stream().sorted().toList());
        y.set("commands", commands.stream().sorted().toList());
        y.set("chapter-rewards", chapterRewards.stream().sorted().toList());
        y.set("titles", new java.util.ArrayList<>(titles));
        y.set("highs", highs.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).sorted().toList());
        y.set("lowest-y", lowestY);
        y.set("seen", seen);
        for (Map.Entry<String, Daily.Board> e : boards.entrySet()) {
            y.createSection("boards." + e.getKey(), e.getValue().save());
        }
        try {
            SafeYaml.save(y, new File(dir, id + ".yml"));
            dirty = false;
        } catch (IOException e) {   // 下次再存
            org.bukkit.Bukkit.getLogger().warning("[SG-Quest] " + id + " 的任务记录保存失败：" + e.getMessage());
        }
    }
}
