package pw.mc1800.sg.quest;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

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
    int lowestY = Integer.MAX_VALUE;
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
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection s = y.getConfigurationSection("done");
        if (s != null) {
            for (String k : s.getKeys(false)) {
                d.done.put(k, s.getLong(k));
            }
        }
        d.worlds.addAll(y.getStringList("worlds"));
        d.structures.addAll(y.getStringList("structures"));
        d.lowestY = y.getInt("lowest-y", Integer.MAX_VALUE);
        return d;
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
        y.set("lowest-y", lowestY);
        try {
            dir.mkdirs();
            y.save(new File(dir, id + ".yml"));
            dirty = false;
        } catch (IOException ignored) {
            // 下次再存
        }
    }
}
