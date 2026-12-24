package pw.mc1800.sg.abyss;

import org.bukkit.Material;

/** 遗物：整局有效，每种只能有一件。cost > 0 的要先用深渊碎片在图鉴里解锁，才会在塔里出现。 */
enum Relic {
    JIUHU("旅人的酒壶", Material.HONEY_BOTTLE, "每清一层多回复 10% 生命", 0),
    TANLAN("贪婪金币", Material.GOLD_NUGGET, "塔币 +40%", 0),
    WANGYUAN("猎人的望远镜", Material.SPYGLASS, "对精英和首领伤害 +20%", 0),
    TIEZHEN("沉重铁砧", Material.ANVIL, "伤害 +20%，移动速度 -10%", 0),
    LVYE("不枯的绿叶", Material.OAK_SAPLING, "最大生命 +8", 0),
    SHALOU("流沙沙漏", Material.CLOCK, "势如破竹的时限多 8 秒", 0),
    LANGYA("狼牙", Material.BONE, "每波开始的 8 秒内，伤害 +30%", 0),
    TIDENG("守夜人的提灯", Material.LANTERN, "首领大招的伤害 -30%", 0),
    PIXUE("旧皮靴", Material.LEATHER_BOOTS, "移动速度 +12%", 0),
    ZHUHUO("不灭烛火", Material.CANDLE, "生命低于 30% 时，受到的伤害 -30%", 0),
    HUFU("碎裂的护身符", Material.TOTEM_OF_UNDYING, "本局一次：倒下时原地站起，恢复 40% 生命", 60),
    BOLI("玻璃之心", Material.GLASS, "伤害 +40%，受到的伤害 +20%", 60),
    SIYECAO("四叶草", Material.FERN, "选祝福时多一个选项", 90),
    TOUZI("灌铅骰子", Material.QUARTZ, "立刻获得 3 次重抽", 90),
    HUIZHANG("商会徽章", Material.EMERALD, "商店全部 7 折", 60),
    MAOYAN("猫之眼", Material.ENDER_EYE, "每波受到的第一次伤害完全躲开", 120),
    GONGMING("共鸣石", Material.AMETHYST_SHARD, "所有流派共鸣少要 1 级", 150),
    LIEQUAN("猎头者的绳索", Material.LEAD, "击败精英时多得 60 塔币，并恢复 20% 生命", 120);

    final String title;
    final Material icon;
    final String desc;
    final int cost;

    Relic(String title, Material icon, String desc, int cost) {
        this.title = "&6" + title;
        this.icon = icon;
        this.desc = desc;
        this.cost = cost;
    }
}
