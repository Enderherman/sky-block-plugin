package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Material;
import org.bukkit.entity.ArmorStand;
import org.bukkit.util.EulerAngle;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** 盔甲架的六个部位和现成姿势，角度都用度。 */
final class Poses {

    enum Part {
        HEAD("头", Material.PLAYER_HEAD, ArmorStand::getHeadPose, ArmorStand::setHeadPose),
        BODY("身体", Material.LEATHER_CHESTPLATE, ArmorStand::getBodyPose, ArmorStand::setBodyPose),
        RIGHT_ARM("右手", Material.IRON_SWORD, ArmorStand::getRightArmPose, ArmorStand::setRightArmPose),
        LEFT_ARM("左手", Material.SHIELD, ArmorStand::getLeftArmPose, ArmorStand::setLeftArmPose),
        RIGHT_LEG("右腿", Material.IRON_LEGGINGS, ArmorStand::getRightLegPose, ArmorStand::setRightLegPose),
        LEFT_LEG("左腿", Material.IRON_BOOTS, ArmorStand::getLeftLegPose, ArmorStand::setLeftLegPose);

        final String label;
        final Material icon;
        private final Function<ArmorStand, EulerAngle> get;
        private final BiConsumer<ArmorStand, EulerAngle> set;

        Part(String label, Material icon, Function<ArmorStand, EulerAngle> get, BiConsumer<ArmorStand, EulerAngle> set) {
            this.label = label;
            this.icon = icon;
            this.get = get;
            this.set = set;
        }

        /** 前后、左右转、侧歪三个角度。 */
        int[] get(ArmorStand s) {
            EulerAngle a = get.apply(s);
            return new int[]{deg(a.getX()), deg(a.getY()), deg(a.getZ())};
        }

        void set(ArmorStand s, int x, int y, int z) {
            set.accept(s, new EulerAngle(Math.toRadians(x), Math.toRadians(y), Math.toRadians(z)));
        }

        private static int deg(double rad) {
            int d = (int) Math.round(Math.toDegrees(rad)) % 360;
            return d > 180 ? d - 360 : d <= -180 ? d + 360 : d;
        }
    }

    /** 角度按 Part 的顺序，每个部位三个数。 */
    record Preset(String name, Material icon, int... a) {
        void apply(ArmorStand s) {
            write(s, a);
        }
    }

    static final List<Preset> PRESETS = List.of(
            new Preset("原来的样子", Material.ARMOR_STAND, 0, 0, 0, 0, 0, 0, -15, 0, 10, -10, 0, -10, 1, 0, 1, -1, 0, -1),
            new Preset("立正", Material.IRON_CHESTPLATE, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            new Preset("走路", Material.LEATHER_BOOTS, 0, 0, 0, 0, 0, 0, 25, 0, 5, -25, 0, -5, -25, 0, 0, 25, 0, 0),
            new Preset("奔跑", Material.SUGAR, 5, 0, 0, 10, 0, 0, -60, 0, 5, 50, 0, -5, 45, 0, 0, -45, 0, 0),
            new Preset("挥手", Material.FEATHER, 0, 0, 5, 0, 0, 0, -10, 0, 150, -5, 0, -8, 0, 0, 2, 0, 0, -2),
            new Preset("举剑", Material.DIAMOND_SWORD, -5, 0, 0, 0, 0, 0, -150, 0, 10, 10, 0, -15, 10, 0, 3, -10, 0, -3),
            new Preset("持剑备战", Material.STONE_SWORD, 0, 10, 0, 0, -10, 0, -65, -15, 0, -40, 25, 0, 15, 0, 5, -15, 0, -5),
            new Preset("拉弓", Material.BOW, 0, -5, 0, 0, 0, 0, -90, -5, 0, -90, 45, 0, 5, 0, 5, -5, 0, -5),
            new Preset("敬礼", Material.GOLDEN_HELMET, 0, 0, 0, 0, 0, 0, -120, -35, 0, 0, 0, -3, 0, 0, 0, 0, 0, 0),
            new Preset("指路", Material.COMPASS, 0, 20, 0, 0, 0, 0, -90, 20, 0, 0, 0, -10, 0, 0, 2, 0, 0, -2),
            new Preset("端盘子", Material.BOWL, 5, 0, 0, 0, 0, 0, -75, -10, 0, -75, 10, 0, 0, 0, 2, 0, 0, -2),
            new Preset("坐着", Material.OAK_STAIRS, 0, 0, 0, 0, 0, 0, -30, 0, 5, -30, 0, -5, -88, 10, 0, -88, -10, 0),
            new Preset("跳舞", Material.JUKEBOX, 0, 0, 10, 0, 0, 5, -20, 0, 120, -20, 0, -60, 0, 0, 20, -30, 0, -5),
            new Preset("低头沉思", Material.BOOK, 30, 10, 0, 0, 0, 0, -110, -40, 0, -45, 50, 0, 0, 0, 2, 0, 0, -2));

    private Poses() {
    }

    static int[] read(ArmorStand s) {
        int[] a = new int[18];
        for (Part p : Part.values()) {
            System.arraycopy(p.get(s), 0, a, p.ordinal() * 3, 3);
        }
        return a;
    }

    static void write(ArmorStand s, int[] a) {
        for (Part p : Part.values()) {
            int i = p.ordinal() * 3;
            p.set(s, a[i], a[i + 1], a[i + 2]);
        }
    }
}
