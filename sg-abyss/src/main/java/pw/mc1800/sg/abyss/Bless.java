package pw.mc1800.sg.abyss;

import org.bukkit.Material;

/** 祝福。每种最多叠 3 级，只在本局有效。 */
enum Bless {
    SHIXUE("&c嗜血", Material.REDSTONE, "攻击时按伤害的 &a%s%%&7 回血（每下最多 3 点）", 2, 1),
    KUANGZHAN("&4狂战", Material.NETHERITE_AXE, "生命低于一半时，伤害 &a+%s%%", 30, 30),
    JIFENG("&b疾风", Material.FEATHER, "移动和攻击速度 &a+%s%%", 10, 10),
    JIANJIA("&7坚甲", Material.SHIELD, "受到的伤害 &a-%s%%", 12, 12),
    LIANSUO("&e连锁闪电", Material.LIGHTNING_ROD, "每第 5 次攻击放出闪电，打附近 3 只怪，伤害是这一击的 &a%s%%", 60, 60),
    YUJIN("&6余烬", Material.FIRE_CHARGE, "怪死后爆炸，对旁边的怪造成它最大生命 &a%s%%&7 的伤害", 25, 20),
    HANSHUANG("&3寒霜", Material.SNOWBALL, "攻击有 &a%s%%&7 几率冻慢敌人，被冻慢的怪多受 20%% 伤害", 25, 20),
    SHENGJI("&d生机", Material.GOLDEN_APPLE, "最大生命 &a+%s&7，立刻回复这么多生命", 4, 4),
    JINGJI("&2荆棘", Material.CACTUS, "被怪打到时，反弹它攻击力 &a%s%%&7 的伤害", 100, 100),
    CHUJUE("&8处决", Material.WITHER_SKELETON_SKULL, "生命低于 &a%s%%&7 的小怪一击必杀；对残血首领伤害也提高", 12, 8);

    static final int MAX = 3;

    final String title;
    final Material icon;
    private final String desc;
    private final int base;
    private final int step;

    Bless(String title, Material icon, String desc, int base, int step) {
        this.title = title;
        this.icon = icon;
        this.desc = desc;
        this.base = base;
        this.step = step;
    }

    /** 这一级的数值（百分比或点数），0 级是 0。 */
    int value(int level) {
        return level <= 0 ? 0 : base + step * (level - 1);
    }

    String describe(int level) {
        return "&7" + String.format(desc, value(level));
    }
}
