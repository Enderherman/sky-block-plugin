package pw.mc1800.sg.zhuangxiu;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

import java.util.function.Consumer;

/** 一个盔甲架的调整界面。每次点击都重新查一遍盔甲架还在不在、这块地能不能动。 */
final class StandMenu extends Menu {

    private static final double STEP = 1 / 16.0;

    private final ZhuangxiuPlugin plugin;
    private final ArmorStand stand;
    private Poses.Part part = Poses.Part.HEAD;

    StandMenu(ZhuangxiuPlugin plugin, ArmorStand stand) {
        super(6, "&0摆盔甲架");
        this.plugin = plugin;
        this.stand = stand;
    }

    @Override
    void draw(Player p) {
        toggle(p, 0, Material.STICK, "手臂", stand.hasArms(), stand::setArms, "显示手臂，手里才能拿东西");
        toggle(p, 1, Material.SMOOTH_STONE_SLAB, "底座", stand.hasBasePlate(), stand::setBasePlate, "脚下那块石板");
        toggle(p, 2, Material.SPYGLASS, "身体", stand.isVisible(), stand::setVisible, "关掉只剩身上的东西，架子看不见");
        toggle(p, 3, Material.EGG, "小号", stand.isSmall(), stand::setSmall, "缩成一半大小");
        toggle(p, 4, Material.SLIME_BALL, "浮空", !stand.hasGravity(), on -> stand.setGravity(!on), "不会往下掉，往上挪要先打开");
        put(7, Text.icon(Material.MAP, "&b复制姿势", false, "&f记住现在的姿势"), t -> edit(p, () -> plugin.copied().put(p.getUniqueId(), Poses.read(stand))));
        int[] saved = plugin.copied().get(p.getUniqueId());
        if (saved != null) {
            put(8, Text.icon(Material.FILLED_MAP, "&b粘贴姿势", false, "&f摆成刚才复制的样子"), t -> edit(p, () -> Poses.write(stand, saved)));
        }

        for (int i = 0; i < Poses.PRESETS.size(); i++) {
            Poses.Preset s = Poses.PRESETS.get(i);
            put(9 + i, Text.icon(s.icon(), "&e" + s.name(), false, "&f点一下摆成这样"), t -> edit(p, () -> {
                s.apply(stand);
                if (s != Poses.PRESETS.getFirst()) {
                    stand.setArms(true);
                }
            }));
        }

        for (Poses.Part x : Poses.Part.values()) {
            put(27 + x.ordinal(), Text.icon(x.icon, "&a调" + x.label, x == part, x == part ? "&f正在调这里" : "&f点一下改调这里"), t -> {
                part = x;
                refresh(p);
            });
        }
        int[] a = part.get(stand);
        axis(p, 36, "前后抬", a, 0);
        axis(p, 37, "左右转", a, 1);
        axis(p, 38, "侧着歪", a, 2);

        put(40, Text.icon(Material.CLOCK, "&d转身", false, "&f左键往右转，右键往左转", "&f每次 15 度，按住 Shift 45 度"), t -> edit(p, () -> {
            Location l = stand.getLocation();
            l.setYaw(l.getYaw() + step(t, 15, 45));
            stand.teleport(l);
        }));
        move(p, 42, Material.RED_CARPET, "东西挪", "往东", "往西", 1, 0, 0);
        move(p, 43, Material.BLUE_CARPET, "南北挪", "往南", "往北", 0, 0, 1);
        move(p, 44, Material.LADDER, "上下挪", "往上", "往下", 0, 1, 0);
        put(49, Text.icon(Material.OAK_SIGN, "&f怎么换装备", false, "&f关掉界面，拿着东西右键盔甲架就穿上", "&f空手右键取下来，蹲下空手右键打开这里"), null);
        put(53, Text.icon(Material.BARRIER, "&c关闭", false), t -> plugin.later(p::closeInventory));
    }

    private void toggle(Player p, int slot, Material m, String name, boolean on, Consumer<Boolean> set, String what) {
        put(slot, Text.icon(m, "&f" + name + "：" + (on ? "&a开" : "&c关"), on, "&f" + what, "&e点一下切换"), t -> edit(p, () -> set.accept(!on)));
    }

    private void axis(Player p, int slot, String name, int[] a, int i) {
        put(slot, Text.icon(new Material[]{Material.RED_DYE, Material.LIME_DYE, Material.BLUE_DYE}[i], "&f" + part.label + name + "：&e" + a[i] + " 度", false,
                "&f左键加，右键减", "&f每次 15 度，按住 Shift 只动 3 度"), t -> edit(p, () -> {
            int[] b = part.get(stand);
            b[i] += step(t, 15, 3);
            part.set(stand, b[0], b[1], b[2]);
        }));
    }

    private void move(Player p, int slot, Material m, String name, String plus, String minus, int x, int y, int z) {
        put(slot, Text.icon(m, "&d" + name, false, "&f左键" + plus + "，右键" + minus, "&f每次一个像素，按住 Shift 四个像素"), t -> edit(p, () -> {
            if (y != 0 && stand.hasGravity()) {
                fail(p, "&e先把「浮空」打开，才能上下挪");
                return;
            }
            int n = step(t, 1, 4);
            Location to = stand.getLocation().add(x * n * STEP, y * n * STEP, z * n * STEP);
            if (to.getY() < to.getWorld().getMinHeight() || to.getY() > to.getWorld().getMaxHeight() || !plugin.canEdit(p, to)) {
                fail(p, "&c那边不能放");
                return;
            }
            stand.teleport(to);
        }));
    }

    private static int step(ClickType t, int normal, int shift) {
        int n = t.isShiftClick() ? shift : normal;
        return t.isRightClick() ? -n : n;
    }

    private void edit(Player p, Runnable act) {
        if (!stand.isValid() || !stand.getWorld().equals(p.getWorld()) || stand.getLocation().distanceSquared(p.getLocation()) > 100) {
            fail(p, "&c盔甲架不在旁边了");
            plugin.later(p::closeInventory);
            return;
        }
        if (!plugin.canEdit(p, stand.getLocation())) {
            fail(p, "&c这里不是你的地方，不能动");
            plugin.later(p::closeInventory);
            return;
        }
        act.run();
        p.playSound(p, Sound.UI_BUTTON_CLICK, 0.3f, 1.4f);
        refresh(p);
    }

    private static void fail(Player p, String msg) {
        p.sendMessage(Text.c(msg));
    }
}
