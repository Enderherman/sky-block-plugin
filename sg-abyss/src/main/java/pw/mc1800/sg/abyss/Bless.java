package pw.mc1800.sg.abyss;

import org.bukkit.Material;

/** 祝福。普通祝福最多 3 级，融合祝福只有 1 级；只在本局有效。 */
enum Bless {
    // 血：残血拼命、越杀越强
    SHIXUE(School.XUE, "嗜血", Material.REDSTONE, "攻击时按伤害的 &a%s%%&7 回血（每下最多 3 点）", 2, 1),
    KUANGZHAN(School.XUE, "狂战", Material.NETHERITE_AXE, "生命低于一半时，伤害 &a+%s%%", 30, 30),
    SHENGJI(School.XUE, "生机", Material.GOLDEN_APPLE, "最大生命 &a+%s&7，立刻回复这么多生命", 4, 4),
    XUENU(School.XUE, "血怒", Material.NETHER_WART, "这一层每杀一只怪，伤害 &a+%s%%&7（最多叠 8 次）", 3, 2),
    YUXUE(School.XUE, "浴血", Material.BEETROOT_SOUP, "每杀一只怪回复 &a%s&7 点生命", 1, 1),
    // 雷：快速连击
    LIANSUO(School.LEI, "连锁闪电", Material.LIGHTNING_ROD, "每第 5 次攻击放出闪电，打附近 3 只怪，伤害是这一击的 &a%s%%", 60, 60),
    JIFENG(School.LEI, "疾风", Material.FEATHER, "移动和攻击速度 &a+%s%%", 10, 10),
    JINGDIAN(School.LEI, "静电", Material.COPPER_INGOT, "每 4 秒充能一次，充能后的下一击伤害 &a+%s%%", 60, 50),
    LEIFA(School.LEI, "雷罚", Material.TRIDENT, "击杀时有 &a%s%%&7 几率落雷，劈最近的怪", 35, 25),
    GANDIAN(School.LEI, "感电", Material.GLOWSTONE_DUST, "被闪电打到的怪，3 秒内多受 &a%s%%&7 伤害", 12, 10),
    // 火：持续伤害和范围
    YUJIN(School.HUO, "余烬", Material.FIRE_CHARGE, "怪死后爆炸，对旁边的怪造成它最大生命 &a%s%%&7 的伤害", 25, 20),
    ZHUOSHAO(School.HUO, "灼烧", Material.BLAZE_POWDER, "攻击点燃敌人 4 秒，每秒烧掉这一击伤害的 &a%s%%", 12, 8),
    BAORAN(School.HUO, "爆燃", Material.TNT, "对燃烧中的怪，伤害 &a+%s%%", 15, 12),
    HUOHUAN(School.HUO, "火环", Material.MAGMA_BLOCK, "每 2 秒烧伤 4 格内的怪，伤害是你平时一击的 &a%s%%", 15, 12),
    YUNHUO(School.HUO, "陨火", Material.MAGMA_CREAM, "每 10 秒落下一颗火球，伤害是你平时一击的 &a%s%%", 150, 100),
    // 冰：控制和保命
    HANSHUANG(School.BING, "寒霜", Material.SNOWBALL, "攻击有 &a%s%%&7 几率冻慢敌人，被冻慢的怪多受 20%% 伤害", 25, 20),
    BINGDUN(School.BING, "冰盾", Material.ICE, "每 &a%s&7 秒自动挡下一次伤害", 20, -4),
    BINGJIA(School.BING, "冰甲", Material.DIAMOND_CHESTPLATE, "打到你的怪会被冻慢，被冻慢的怪对你伤害 &a-%s%%", 10, 8),
    SUIBING(School.BING, "碎冰", Material.PRISMARINE_SHARD, "被冻慢的怪死后炸开，对旁边的怪造成它最大生命 &a%s%%&7 的伤害", 20, 15),
    JIHAN(School.BING, "极寒", Material.PACKED_ICE, "攻击有 &a%s%%&7 几率把小怪冻住 2 秒", 5, 4),
    // 影：暴击和爆发
    CHUJUE(School.YING, "处决", Material.WITHER_SKELETON_SKULL, "生命低于 &a%s%%&7 的小怪一击必杀；对残血首领伤害也提高", 12, 8),
    ANXI(School.YING, "暗袭", Material.ENDER_PEARL, "打满血的怪，伤害 &a+%s%%", 60, 50),
    ZHIMING(School.YING, "致命", Material.IRON_SWORD, "&a%s%%&7 几率暴击，伤害 1.75 倍", 10, 8),
    SHANBI(School.YING, "闪避", Material.RABBIT_FOOT, "&a%s%%&7 几率完全躲开伤害", 6, 5),
    YINGBU(School.YING, "影步", Material.PHANTOM_MEMBRANE, "击杀后 4 秒内移动更快，伤害 &a+%s%%", 12, 10),
    // 岩：站得住
    JIANJIA(School.YAN, "坚甲", Material.SHIELD, "受到的伤害 &a-%s%%", 12, 12),
    JINGJI(School.YAN, "荆棘", Material.CACTUS, "被怪打到时，反弹它攻击力 &a%s%%&7 的伤害（按怪的血量封顶）", 100, 100),
    PANSHI(School.YAN, "磐石", Material.STONE, "每层开始时获得 &a%s&7 点护盾", 4, 4),
    BUDONG(School.YAN, "不动", Material.OBSIDIAN, "站着不动时，受到的伤害 &a-%s%%", 12, 10),
    ZHENDI(School.YAN, "震地", Material.MACE, "每第 6 次攻击震伤 4 格内的怪，伤害是这一击的 &a%s%%", 50, 40),

    // 融合：两派各 2 级以上才会出现
    XINGHONG(School.XUE, School.YING, "猩红收割", Material.CRIMSON_FUNGUS, "暴击率 +10%%，每次暴击回复 2 点生命"),
    CHAODAO(School.LEI, School.BING, "超导", Material.HEART_OF_THE_SEA, "闪电会冻慢打到的怪，对已经冻慢的怪伤害翻倍"),
    LEIHUO(School.HUO, School.LEI, "雷火", Material.END_CRYSTAL, "闪电点燃打到的怪，每秒烧掉闪电伤害的 30%%"),
    RONGYAN(School.HUO, School.YAN, "熔岩之躯", Material.LAVA_BUCKET, "被打到时，点燃 4 格内所有的怪"),
    BAOLEI(School.BING, School.YAN, "冰封堡垒", Material.BLUE_ICE, "每层开始多 6 点护盾；冰盾挡下伤害时，冻住周围的小怪 2 秒"),
    FEIXUE(School.XUE, School.HUO, "沸血", Material.DRAGON_BREATH, "生命低于一半时灼烧、火环伤害翻倍；火焰伤害的 5%% 用来回血");

    static final int MAX = 3;

    final School school;
    /** 融合祝福的第二个流派，普通祝福是 null。 */
    final School other;
    final String title;
    final Material icon;
    private final String desc;
    private final int base;
    private final int step;

    Bless(School school, String title, Material icon, String desc, int base, int step) {
        this.school = school;
        this.other = null;
        this.title = school.title.substring(0, 2) + title;
        this.icon = icon;
        this.desc = desc;
        this.base = base;
        this.step = step;
    }

    Bless(School a, School b, String title, Material icon, String desc) {
        this.school = a;
        this.other = b;
        this.title = "&d&l" + title;
        this.icon = icon;
        this.desc = desc;
        this.base = 1;
        this.step = 0;
    }

    boolean fusion() {
        return other != null;
    }

    int max() {
        return fusion() ? 1 : MAX;
    }

    /** 这一级的数值（百分比或点数），0 级是 0。 */
    int value(int level) {
        return level <= 0 ? 0 : base + step * (level - 1);
    }

    String describe(int level) {
        return "&7" + String.format(desc, value(level));
    }

    String schoolText() {
        return fusion() ? "&d融合 &8· " + school.title + "&8+" + other.title : school.title + "&8派";
    }
}
