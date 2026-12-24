package pw.mc1800.sg.mini;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** /pk 菜单：选图、选关 */
public final class Menus implements Listener {

    private final MiniPlugin plugin;

    public Menus(MiniPlugin plugin) {
        this.plugin = plugin;
    }

    static final class Holder implements InventoryHolder {
        final String course; // null = 选图
        final int page;
        Inventory inv;

        Holder(String course, int page) {
            this.course = course;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.item(name));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(Text.item(s));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    public void openCourses(Player p) {
        Holder h = new Holder(null, 0);
        Inventory inv = Bukkit.createInventory(h, 27, Text.c("&5&l跑酷 &8» &d选择地图"));
        h.inv = inv;
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, item(Material.MAGENTA_STAINED_GLASS_PANE, " "));
            inv.setItem(18 + i, item(Material.MAGENTA_STAINED_GLASS_PANE, " "));
        }
        int slot = 11;
        for (Course c : plugin.courses().values()) {
            Progress pr = plugin.parkour().progress(p, c);
            List<String> lore = new ArrayList<>();
            if (!c.author.isEmpty()) lore.add("&f原作者: &e" + c.author);
            lore.add("&f关卡数: &b" + c.levels());
            if (!c.warning.isEmpty()) lore.add(c.warning.get(0));
            if (!c.titleId.isEmpty()) lore.add("&6通关可得全服称号");
            if (pr != null) {
                lore.add(pr.active ? "&f本轮: &a第 " + pr.level + " 关 &f· &a" + Text.time(pr.runMs) : "&f本轮: &e未开始");
                lore.add("&f最高: &b" + (pr.bestLevel > c.levels() ? "已通关" : "第 " + pr.bestLevel + " 关"));
                lore.add("&f最快通关: &d" + (pr.bestMs > 0 ? Text.time(pr.bestMs) : "暂无"));
            }
            lore.add("");
            lore.add("&e点击进入");
            inv.setItem(slot, item(Material.valueOf(plugin.getConfig().getString("courses." + c.id + ".icon", "FEATHER")),
                    "&b&l" + c.name, lore.toArray(new String[0])));
            slot += 2;
        }
        inv.setItem(15, item(Material.CLOCK, "&a返回主城", "&f回到小游戏主城"));
        p.openInventory(inv);
    }

    public void openLevels(Player p, Course c, int page) {
        Progress pr = plugin.parkour().progress(p, c);
        int pages = Math.max(1, (c.levels() + 44) / 45);
        page = Math.max(0, Math.min(page, pages - 1));
        Holder h = new Holder(c.id, page);
        Inventory inv = Bukkit.createInventory(h, 54, Text.c("&5&l" + c.name + " &8» &d选关 " + (page + 1) + "/" + pages));
        h.inv = inv;
        boolean active = pr != null && pr.active;
        // 本轮进行中：只能回到本轮到过的关；没在跑（没开始/已通关）：到过的最高关都能去练习，不计时
        int max = pr == null ? 0 : active ? pr.maxLevel : Math.min(pr.bestLevel, c.levels());
        int cur = active ? pr.level : 0;
        for (int i = 0; i < 45; i++) {
            int lv = page * 45 + i + 1;
            if (lv > c.levels()) break;
            boolean hi = lv > 64; // 64 关以后换颜色，堆叠数从 1 重新数
            ItemStack it;
            if (lv == cur) it = item(hi ? Material.DIAMOND_BLOCK : Material.GOLD_BLOCK, "&6&l第 " + lv + " 关 &e(当前)", "&f点击回到本关起点");
            else if (lv <= max) it = item(hi ? Material.LIGHT_BLUE_CONCRETE : Material.LIME_CONCRETE, (hi ? "&b" : "&a") + "第 " + lv + " 关",
                    active ? "&f已解锁，点击传送" : "&f点击去练习（不计时）", active ? "" : "&f到第 1 关会重新开始计时");
            else it = item(hi ? Material.BLUE_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE, "&3第 " + lv + " 关", "&3还没解锁");
            it.setAmount(hi ? lv - 64 : lv);
            inv.setItem(i, it);
        }
        for (int i = 45; i < 54; i++) inv.setItem(i, item(Material.PURPLE_STAINED_GLASS_PANE, " "));
        if (page > 0) inv.setItem(45, item(Material.ARROW, "&e上一页"));
        if (page < pages - 1) inv.setItem(53, item(Material.ARROW, "&e下一页"));
        String info = pr != null && pr.active
                ? "&f当前第 &e" + pr.level + "&f/" + c.levels() + " 关 · 累计 &a" + Text.time(pr.runMs)
                : "&f本轮还没开始，到达第 1 关开始计时";
        inv.setItem(47, item(Material.CLOCK, "&a返回主城", "&f计时会暂停，回来接着跑"));
        inv.setItem(49, item(Material.NETHER_STAR, "&b&l" + c.name, info,
                "&f最快通关: &d" + (pr != null && pr.bestMs > 0 ? Text.time(pr.bestMs) : "暂无")));
        inv.setItem(51, item(Material.TNT, "&c重新开始", "&f清空本轮进度和计时，回到起点", "&f历史记录保留", "", "&c按住 Shift 点击确认"));
        p.openInventory(inv);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getInventory()) return;
        int slot = e.getRawSlot();
        if (h.course == null) {
            if (slot == 15) {
                p.closeInventory();
                plugin.toHub(p);
                return;
            }
            if (slot == 11 || slot == 13) {
                int idx = (slot - 11) / 2;
                List<Course> list = new ArrayList<>(plugin.courses().values());
                if (idx < list.size()) {
                    p.closeInventory();
                    plugin.parkour().join(p, list.get(idx));
                }
            }
            return;
        }
        Course c = plugin.courses().get(h.course);
        if (c == null) return;
        if (slot < 45) {
            int lv = h.page * 45 + slot + 1;
            if (lv > c.levels()) return;
            Progress pr = plugin.parkour().progress(p, c);
            boolean active = pr != null && pr.active;
            if (plugin.parkour().teleportLevel(p, c, lv)) {
                p.closeInventory();
                p.sendMessage(Text.c(plugin.prefix() + (active ? "&f已传送到第 &e" + lv + " &f关，本关重新计时，累计耗时不变。"
                        : "&f已传送到第 &e" + lv + " &f关练习（不计时）。想计时就 &e/pk restart &f从头开始。")));
            } else {
                p.sendMessage(Text.c(plugin.prefix() + "&c这一关还没解锁。"));
            }
            return;
        }
        switch (slot) {
            case 45 -> openLevels(p, c, h.page - 1);
            case 53 -> openLevels(p, c, h.page + 1);
            case 47 -> { p.closeInventory(); plugin.toHub(p); }
            case 51 -> {
                if (e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT) {
                    p.closeInventory();
                    if (!c.isIn(p.getWorld())) plugin.parkour().join(p, c);
                    plugin.parkour().restart(p, c);
                } else {
                    p.sendMessage(Text.c(plugin.prefix() + "&e按住 Shift 再点一次确认重新开始。"));
                }
            }
            default -> { }
        }
    }
}
