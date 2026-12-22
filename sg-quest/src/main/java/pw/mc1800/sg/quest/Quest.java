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
    /** 前置章节各要完成几个任务才解锁这一章；0 或不写 = 要整章做完。 */
    int requiresCount;
    /** 章节界面两侧玻璃板颜色（材料名）；不写就用这一章所在行的行标颜色。 */
    String pane;
    List<Quest> quests = new ArrayList<>();
    Reward reward;
    String broadcast;
    /** 整章做完给的称号（SG-Title 的 id）；领过章节奖励的老玩家进服时补发。 */
    String title;
    /** 老版本里这一章的任务（章节内 id）。这些在升级前就全做完的人，当年已经领过章节奖励，不再发。 */
    List<String> legacy = new ArrayList<>();
}
