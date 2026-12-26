package pw.mc1800.sg.abyss;

import org.bukkit.Material;

/** 局外天赋：用深渊碎片升级，永久有效，只在塔里起作用。 */
enum Talent {
    TIPO("体魄", Material.APPLE, "最大生命 &a+%s", 2, 5, 30),
    FENGRUI("锋锐", Material.IRON_SWORD, "伤害 &a+%s%%", 2, 5, 40),
    HUTI("护体", Material.IRON_CHESTPLATE, "受到的伤害 &a-%s%%", 2, 5, 40),
    XUNJIE("迅捷", Material.SUGAR, "移动速度 &a+%s%%", 2, 3, 40),
    YUHE("愈合", Material.GLISTERING_MELON_SLICE, "每清一层多回复 &a%s%%&7 生命", 2, 4, 30),
    XINGNANG("行囊", Material.GOLD_NUGGET, "开局带 &a%s&7 塔币", 25, 4, 20),
    HUIYAN("慧眼", Material.SPYGLASS, "每局 &a%s&7 次重抽祝福", 1, 3, 50),
    ZHENCANG("珍藏", Material.DIAMOND, "祝福出现珍品（直接 2 级）的几率 &a+%s%%", 3, 4, 40),
    XIANSHOU("先手", Material.NETHER_STAR, "开局先选 &a%s&7 个祝福", 1, 2, 120),
    SOUGUA("搜刮", Material.AMETHYST_CLUSTER, "深渊碎片 &a+%s%%", 5, 5, 40),
    JIANBIE("鉴别", Material.BRUSH, "精英和首领的遗物多 &a%s&7 个可选", 1, 1, 250),
    JIANREN("坚韧", Material.TOTEM_OF_UNDYING, "每局 &a%s&7 次：倒下时原地站起，恢复 30%% 生命", 1, 1, 400);

    final String title;
    final Material icon;
    private final String desc;
    private final int per;
    final int max;
    private final int cost;

    Talent(String title, Material icon, String desc, int per, int max, int cost) {
        this.title = "&d" + title;
        this.icon = icon;
        this.desc = desc;
        this.per = per;
        this.max = max;
        this.cost = cost;
    }

    int value(int level) {
        return per * level;
    }

    /** 从 level 升到 level+1 的价钱：第 n 级 = 基价 × n。 */
    int cost(int level) {
        return cost * (level + 1);
    }

    String describe(int level) {
        return "&7" + String.format(desc, value(level));
    }
}
