package pw.mc1800.sg.abyss;

import org.bukkit.Material;

/** 祝福流派。同一派的祝福等级加起来够数，就触发共鸣。 */
enum School {
    XUE("&c血", Material.REDSTONE,
            "嗜血每下上限 3 → 5 点，再 +2% 吸血",
            "每层一次：致命伤害不倒下，回复 25% 生命"),
    LEI("&e雷", Material.LIGHTNING_ROD,
            "连锁闪电从每 5 次攻击改成每 4 次",
            "闪电多打 2 只怪，伤害 +50%"),
    HUO("&6火", Material.BLAZE_POWDER,
            "灼烧、火环、陨火伤害 +50%",
            "燃烧的怪死后，把火传给 5 格内的怪"),
    BING("&b冰", Material.BLUE_ICE,
            "被冻慢的怪多受 15% 伤害",
            "每波小怪出现时先冻住 3 秒"),
    YING("&8影", Material.ENDER_PEARL,
            "暴击率 +10%，暴击伤害 1.75 倍 → 2.2 倍",
            "闪避或击杀后，下一击必定暴击"),
    YAN("&7岩", Material.SHIELD,
            "荆棘反弹翻倍，受伤再 -8%",
            "每 15 秒获得 6 点护盾");

    static final int NEED_1 = 4;
    static final int NEED_2 = 8;

    final String title;
    final Material icon;
    final String one;
    final String two;

    School(String title, Material icon, String one, String two) {
        this.title = title;
        this.icon = icon;
        this.one = one;
        this.two = two;
    }
}
