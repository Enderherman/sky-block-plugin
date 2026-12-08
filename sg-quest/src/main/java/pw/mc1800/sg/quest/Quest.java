package pw.mc1800.sg.quest;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

final class Quest {
    String id;
    String name;
    Material icon;
    List<String> desc = new ArrayList<>();
    List<Cond> conds = new ArrayList<>();
    Reward reward;
    /** 每日/可重复任务的冷却（小时），0 = 一次性 */
    double cooldownHours;
    Chapter chapter;
    int index;

    boolean repeatable() {
        return cooldownHours > 0;
    }
}

final class Chapter {
    String id;
    String name;
    Material icon;
    int slot;
    List<String> desc = new ArrayList<>();
    boolean ordered;
    List<String> requires = new ArrayList<>();
    List<Quest> quests = new ArrayList<>();
    Reward reward;
    String broadcast;
}
