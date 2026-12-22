package pw.mc1800.sg.abyss;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mob;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

/** 小怪和首领的种类。hp / dmg 是相对同层基础值的倍数；minFloor 之前不出现。 */
enum Kind {
    XINGSHI(0, "墓园行尸", EntityType.ZOMBIE, 1.0, 1.0, 1.0, 1, 3),
    GONGSHOU(0, "枯骨弓手", EntityType.SKELETON, 0.7, 0.8, 1.0, 1, 2),
    ZHIZHU(0, "墓穴毒蛛", EntityType.SPIDER, 0.7, 0.8, 1.0, 1, 2),
    SHIGUI(0, "掘墓尸鬼", EntityType.HUSK, 1.5, 1.2, 0.95, 4, 1),

    JIAOSHI(1, "焦炭行尸", EntityType.HUSK, 1.0, 1.0, 1.05, 1, 3),
    RONGJIA(1, "熔甲卫士", EntityType.WITHER_SKELETON, 1.2, 1.0, 0.9, 1, 2),
    YANJIANG(1, "岩浆怪", EntityType.MAGMA_CUBE, 0.9, 0.9, 1.0, 1, 1),
    LIEYAN(1, "烈焰术士", EntityType.BLAZE, 0.6, 0.7, 1.0, 4, 1),
    MANBING(1, "锻场蛮兵", EntityType.PIGLIN_BRUTE, 1.6, 1.3, 0.9, 6, 1),

    DONGSHI(2, "冻僵行尸", EntityType.ZOMBIE, 1.0, 1.0, 0.95, 1, 3),
    LIUDU(2, "冰原流髑", EntityType.STRAY, 0.7, 0.8, 1.0, 1, 2),
    BINGSHI(2, "冰虱", EntityType.SILVERFISH, 0.4, 0.6, 1.1, 1, 2),
    SHUANGFU(2, "霜斧卫", EntityType.VINDICATOR, 1.4, 1.2, 0.85, 4, 1),

    BOSS_JUEMU(3, "掘墓领主", EntityType.HUSK, 1, 1, 1.05, 5, 0),
    BOSS_RONGLU(3, "熔炉之心", EntityType.WITHER_SKELETON, 1, 1, 1.0, 10, 0),
    BOSS_SHUANGYU(3, "霜语者", EntityType.STRAY, 1, 1, 1.0, 15, 0);

    /** 0~2 场景，3 首领。 */
    final int scene;
    final String title;
    final EntityType type;
    final double hp;
    final double dmg;
    final double speed;
    final int minFloor;
    final int weight;

    Kind(int scene, String title, EntityType type, double hp, double dmg, double speed, int minFloor, int weight) {
        this.scene = scene;
        this.title = title;
        this.type = type;
        this.hp = hp;
        this.dmg = dmg;
        this.speed = speed;
        this.minFloor = minFloor;
        this.weight = weight;
    }

    boolean boss() {
        return scene == 3;
    }

    /** 外形：装备、体型、不变成别的东西。 */
    void dress(Mob m) {
        if (m instanceof Ageable a) {
            a.setAdult();
        }
        if (m instanceof PiglinAbstract p) {
            p.setImmuneToZombification(true);
        }
        if (m instanceof MagmaCube c) {
            c.setSize(2);
        }
        EntityEquipment q = m.getEquipment();
        q.clear();
        switch (this) {
            case XINGSHI -> wear(q, Material.IRON_SHOVEL, Color.fromRGB(0x4a4a3a), false);
            case SHIGUI -> wear(q, Material.STONE_SHOVEL, null, true);
            case GONGSHOU, LIUDU -> q.setItemInMainHand(new ItemStack(Material.BOW));
            case JIAOSHI -> wear(q, Material.IRON_PICKAXE, Color.fromRGB(0x331a10), false);
            case RONGJIA -> wear(q, Material.STONE_SWORD, Color.fromRGB(0xc04a10), false);
            case MANBING -> q.setItemInMainHand(new ItemStack(Material.GOLDEN_AXE));
            case DONGSHI -> wear(q, Material.AIR, Color.fromRGB(0xa8d8f0), false);
            case SHUANGFU -> q.setItemInMainHand(new ItemStack(Material.IRON_AXE));
            case BOSS_JUEMU -> {
                wear(q, Material.NETHERITE_SHOVEL, Color.fromRGB(0x2b2b2b), false);
                scale(m, 1.6);
            }
            case BOSS_RONGLU -> {
                wear(q, Material.GOLDEN_AXE, Color.fromRGB(0xff6a00), false);
                scale(m, 1.4);
            }
            case BOSS_SHUANGYU -> {
                wear(q, Material.BOW, Color.fromRGB(0xd8f4ff), false);
                scale(m, 1.6);
            }
            default -> {
            }
        }
        q.setHelmetDropChance(0);
        q.setChestplateDropChance(0);
        q.setLeggingsDropChance(0);
        q.setBootsDropChance(0);
        q.setItemInMainHandDropChance(0);
        q.setItemInOffHandDropChance(0);
    }

    private static void scale(Mob m, double s) {
        m.getAttribute(Attribute.SCALE).setBaseValue(s);
    }

    private static void wear(EntityEquipment q, Material hand, Color color, boolean chain) {
        if (hand != Material.AIR) {
            q.setItemInMainHand(new ItemStack(hand));
        }
        if (chain) {
            q.setHelmet(new ItemStack(Material.CHAINMAIL_HELMET));
            q.setChestplate(new ItemStack(Material.CHAINMAIL_CHESTPLATE));
        } else if (color != null) {
            q.setHelmet(dye(Material.LEATHER_HELMET, color));
            q.setChestplate(dye(Material.LEATHER_CHESTPLATE, color));
            q.setLeggings(dye(Material.LEATHER_LEGGINGS, color));
            q.setBoots(dye(Material.LEATHER_BOOTS, color));
        }
    }

    private static ItemStack dye(Material m, Color c) {
        ItemStack it = new ItemStack(m);
        LeatherArmorMeta meta = (LeatherArmorMeta) it.getItemMeta();
        meta.setColor(c);
        it.setItemMeta(meta);
        return it;
    }
}
