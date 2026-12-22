package pw.mc1800.sg.abyss;

import org.bukkit.Material;

/** 层的类型。 */
enum Room {
    FIGHT("战斗", Material.IRON_SWORD, "&f2~3 波小怪，清完选一个祝福"),
    ELITE("精英", Material.DIAMOND_SWORD, "&f带词缀的强敌，清完给 &d祝福 &f和 &6遗物"),
    CHEST("宝箱", Material.CHEST, "&f不打怪，三样宝物选一样"),
    SHOP("商人", Material.EMERALD, "&f用塔币买祝福、遗物和治疗"),
    CAMP("营地", Material.CAMPFIRE, "&f回血，或者把一个祝福升一级"),
    EVENT("奇遇", Material.ENCHANTED_BOOK, "&f不知道会碰到什么，有好有坏"),
    BOSS("首领", Material.WITHER_SKELETON_SKULL, "&c地上的预警要躲开&f，打赢给祝福和遗物");

    final String title;
    final Material icon;
    final String desc;

    Room(String title, Material icon, String desc) {
        this.title = title;
        this.icon = icon;
        this.desc = desc;
    }

    boolean fight() {
        return this == FIGHT || this == ELITE || this == BOSS;
    }
}
