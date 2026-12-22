package pw.mc1800.sg.lingdi;

import com.bekvon.bukkit.residence.Residence;
import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import com.bekvon.bukkit.residence.protection.CuboidArea;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

/** 领地管理：/lingdiguanli 打开自己的领地列表，点一块进单块管理（按钮都转成 Residence 自己的指令）。 */
public final class LingdiPlugin extends JavaPlugin implements Listener {

    private static final int LIST = 0;
    private static final int ONE = 1;

    private Flight flight;

    /** 菜单的持有者，记住是哪种菜单、哪块领地。 */
    private static final class Holder implements InventoryHolder {
        final int kind;
        final List<String> names = new ArrayList<>();
        String res;
        Inventory inv;

        Holder(int kind) {
            this.kind = kind;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        flight = new Flight(this);
        Bukkit.getPluginManager().registerEvents(flight, this);
        flight.start();
        getLogger().info("领地飞行已启用：" + getConfig().getStringList("fly.worlds"));
    }

    @Override
    public void onDisable() {
        if (flight != null) {
            flight.stop();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload") && sender.hasPermission("sglingdi.admin")) {
            reloadConfig();
            sender.sendMessage("SG-Lingdi 配置已重载");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("只有玩家能用");
            return true;
        }
        if (args.length >= 1) {
            ClaimedResidence r = mine(p, args[0]);
            if (r != null) {
                openOne(p, r);
                return true;
            }
        }
        openList(p);
        return true;
    }

    // ---------- 数据 ----------

    private static List<ClaimedResidence> mineAll(Player p) {
        List<ClaimedResidence> out = new ArrayList<>();
        for (ClaimedResidence r : Residence.getInstance().getResidenceManager().getResidences().values()) {
            if (r != null && r.getParent() == null && r.isOwner(p.getUniqueId())) {
                out.add(r);
            }
        }
        out.sort(Comparator.comparing(ClaimedResidence::getResidenceName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static ClaimedResidence mine(Player p, String name) {
        ClaimedResidence r = Residence.getInstance().getResidenceManager().getByName(name);
        return r != null && r.isOwner(p.getUniqueId()) ? r : null;
    }

    private static String worldName(String w) {
        if (w == null) {
            return "?";
        }
        if (w.endsWith("_nether")) {
            return "领地下界";
        }
        if (w.endsWith("_the_end")) {
            return "领地末地";
        }
        if (w.equals("lingdi")) {
            return "领地世界";
        }
        return w;
    }

    private static Material icon(String w) {
        if (w != null && w.endsWith("_nether")) {
            return Material.CRIMSON_NYLIUM;
        }
        if (w != null && w.endsWith("_the_end")) {
            return Material.END_STONE;
        }
        return Material.GRASS_BLOCK;
    }

    // ---------- 物品 ----------

    private static Component t(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material m, String name, NamedTextColor c, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(t(name, c).decoration(TextDecoration.BOLD, true));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(t(s, NamedTextColor.WHITE));
        }
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private static void fillGlass(Inventory inv) {
        ItemStack g = item(Material.GREEN_STAINED_GLASS_PANE, " ", NamedTextColor.WHITE);
        for (int i = 0; i < inv.getSize(); i++) {
            if (inv.getItem(i) == null) {
                inv.setItem(i, g);
            }
        }
    }

    // ---------- 列表 ----------

    private void openList(Player p) {
        List<ClaimedResidence> list = mineAll(p);
        Holder h = new Holder(LIST);
        Inventory inv = Bukkit.createInventory(h, 27, t("我的领地（" + list.size() + " 块）", NamedTextColor.DARK_GREEN));
        h.inv = inv;
        int slot = 10;
        for (ClaimedResidence r : list) {
            if (slot > 16) {
                break;
            }
            CuboidArea a = r.getMainArea();
            String size = a == null ? "?" : a.getXSize() + " × " + a.getZSize();
            String where = "?";
            if (a != null) {
                Location lo = a.getLowLocation();
                Location hi = a.getHighLocation();
                where = "(" + lo.getBlockX() + ", " + lo.getBlockZ() + ") ~ (" + hi.getBlockX() + ", " + hi.getBlockZ() + ")";
            }
            inv.setItem(slot, item(icon(r.getWorldName()), r.getResidenceName(), NamedTextColor.GREEN,
                    "世界：" + worldName(r.getWorldName()),
                    "大小：" + size + "（" + r.getXZSize() + " 格）",
                    "范围：" + where,
                    "",
                    "▶ 点击管理这块领地"));
            h.names.add(r.getResidenceName());
            slot++;
        }
        if (list.isEmpty()) {
            inv.setItem(13, item(Material.WOODEN_HOE, "你还没有领地", NamedTextColor.YELLOW,
                    "去领地世界，拿木锄左键、右键点两个角，",
                    "输入 /res create 名字 就能圈地（每格 3 金币）",
                    "",
                    "▶ 点击前往领地世界"));
        }
        inv.setItem(22, item(Material.BARRIER, "关闭", NamedTextColor.RED));
        fillGlass(inv);
        p.openInventory(inv);
    }

    // ---------- 单块 ----------

    private void openOne(Player p, ClaimedResidence r) {
        Holder h = new Holder(ONE);
        h.res = r.getResidenceName();
        Inventory inv = Bukkit.createInventory(h, 36, t("管理领地：" + h.res, NamedTextColor.DARK_GREEN));
        h.inv = inv;
        inv.setItem(4, item(icon(r.getWorldName()), h.res, NamedTextColor.GREEN,
                "世界：" + worldName(r.getWorldName()), "面积：" + r.getXZSize() + " 格"));
        inv.setItem(10, item(Material.ENDER_PEARL, "传送过去", NamedTextColor.AQUA, "传到这块领地的传送点"));
        inv.setItem(11, item(Material.RED_BED, "把传送点设在脚下", NamedTextColor.AQUA,
                "要先站在这块领地里", "公告栏的领地店也用这个点"));
        inv.setItem(12, item(Material.COMPARATOR, "所有人的权限", NamedTextColor.GOLD,
                "打开权限面板：外人能不能进、", "开箱子、用门、传送进来等"));
        inv.setItem(13, item(Material.PLAYER_HEAD, "给某个玩家权限", NamedTextColor.GOLD,
                "点了在聊天栏填玩家名字", "然后打开这个玩家的权限面板"));
        inv.setItem(14, item(Material.OAK_SIGN, "进出提示文字", NamedTextColor.GOLD,
                "别人进入/离开时聊天框显示的话", "点了在聊天栏填"));
        inv.setItem(15, item(Material.BOOK, "领地信息", NamedTextColor.WHITE, "在聊天框显示详细信息"));
        inv.setItem(16, item(Material.NAME_TAG, "改名", NamedTextColor.WHITE, "点了在聊天栏填新名字"));
        inv.setItem(19, item(Material.FEATHER, "飞行开关", NamedTextColor.AQUA, "站在自己的领地里点一下就能飞", "和输 /fly 一样，飞出领地会停"));
        inv.setItem(20, item(Material.TNT, "删除领地", NamedTextColor.RED,
                "退回一半的钱", "点了在聊天栏确认，不会马上删"));
        inv.setItem(31, item(Material.ARROW, "返回领地列表", NamedTextColor.YELLOW));
        inv.setItem(35, item(Material.BARRIER, "关闭", NamedTextColor.RED));
        fillGlass(inv);
        p.openInventory(inv);
    }

    private static void suggest(Player p, String text, String cmd) {
        p.sendMessage(Component.text("[领地] ", NamedTextColor.GOLD)
                .append(Component.text(text, NamedTextColor.WHITE))
                .append(Component.text(" [点这里填]", NamedTextColor.GREEN, TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.suggestCommand(cmd))));
    }

    // ---------- 点击 ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) {
            return;
        }
        int s = e.getRawSlot();
        if (h.kind == LIST) {
            if (s == 22) {
                p.closeInventory();
            } else if (s == 13 && h.names.isEmpty()) {
                p.closeInventory();
                org.bukkit.World w = Bukkit.getWorld("lingdi");
                if (w != null) {
                    p.teleportAsync(w.getSpawnLocation().add(0.5, 0, 0.5));
                }
            } else if (s >= 10 && s - 10 < h.names.size()) {
                ClaimedResidence r = mine(p, h.names.get(s - 10));
                if (r == null) {
                    openList(p);
                } else {
                    openOne(p, r);
                }
            }
            return;
        }
        ClaimedResidence r = mine(p, h.res);
        if (r == null) {
            p.sendMessage(Component.text("[领地] 这块领地已经不是你的了", NamedTextColor.RED));
            openList(p);
            return;
        }
        String n = r.getResidenceName();
        switch (s) {
            case 10 -> { p.closeInventory(); p.performCommand("res tp " + n); }
            case 11 -> {
                p.closeInventory();
                ClaimedResidence here = Residence.getInstance().getResidenceManager().getByLoc(p.getLocation());
                if (here == null || !here.getTopParent().getResidenceName().equals(n)) {
                    p.sendMessage(Component.text("[领地] 先站到「" + n + "」里面，再设传送点", NamedTextColor.RED));
                } else {
                    p.performCommand("res tpset");
                }
            }
            case 12 -> { p.closeInventory(); p.performCommand("res set " + n); }
            case 13 -> { p.closeInventory(); suggest(p, "把「玩家名」换成要给权限的人：", "/res pset " + n + " 玩家名"); }
            case 14 -> { p.closeInventory(); suggest(p, "进入提示（leave 是离开提示）：", "/res message " + n + " enter "); }
            case 15 -> { p.closeInventory(); p.performCommand("res info " + n); }
            case 16 -> { p.closeInventory(); suggest(p, "把「新名字」改掉再回车：", "/res rename " + n + " 新名字"); }
            case 19 -> { p.closeInventory(); flight.toggle(p); }
            case 20 -> { p.closeInventory(); suggest(p, "删除后退一半钱，确认请回车，然后再输 /res confirm：", "/res remove " + n); }
            case 31 -> openList(p);
            case 35 -> p.closeInventory();
            default -> { }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
