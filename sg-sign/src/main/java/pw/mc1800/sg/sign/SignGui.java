package pw.mc1800.sg.sign;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 签到日历（6 行箱子）：左边 5 行 × 6 列 = 第 1~30 天，右边一列是信息和签到按钮。
 * 天数格子数 = max-streak 前 30 天；max-streak 更大时只显示 30 天。
 */
final class SignGui implements Listener {

    private static final int SLOT_INFO = 17;
    private static final int SLOT_SIGN = 35;
    private static final int SLOT_CLOSE = 53;

    private final SignPlugin plugin;

    SignGui(SignPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class Holder implements InventoryHolder {
        private Inventory inv;
        private int todaySlot = -1;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** 第 d 天（1~30）的格子：第 1~5 行，第 1~6 列。 */
    private static int slotOf(int d) {
        int i = d - 1;
        return (i / 6 + 1) * 9 + 1 + i % 6;
    }

    void open(Player p) {
        Holder h = new Holder();
        LocalDate today = plugin.today();
        SignData.Rec r = plugin.data().get(p.getUniqueId());
        boolean signed = r.signedOn(today);
        int cur = r.currentStreak(today);
        int shown = Math.min(30, plugin.rewards().maxStreak());
        // done：已领到第几天；todayDay：今天能领的是第几天（已签就是 -1）
        int done;
        int todayDay;
        if (signed) {
            done = Math.min(cur, shown);
            todayDay = -1;
        } else {
            int next = Math.min(r.nextStreak(today), shown);
            done = next - 1;
            todayDay = next;
        }
        String title = SignPlugin.fill(plugin.getConfig().getString("gui.title", "&8每日签到"), "{streak}", String.valueOf(cur));
        Inventory inv = Bukkit.createInventory(h, 54, Text.color(title));
        h.inv = inv;

        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, 1, Component.text(" "), List.of());
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, pane);
        }
        for (int d = 1; d <= shown; d++) {
            Rewards.Bundle b = plugin.rewards().daily(d);
            Rewards.Milestone m = plugin.rewards().extra(d);
            List<Component> lore = new ArrayList<>();
            lore.add(Text.color("&7奖励：").append(SignPlugin.describe(b)));
            if (m != null) {
                lore.add(Text.color("&d额外：").append(SignPlugin.describe(m.money(), m.exp(), m.items())));
            }
            if (d == shown && plugin.rewards().maxStreak() <= 30) {
                lore.add(Text.color("&8连续超过 " + shown + " 天后每天都按这一天发"));
            }
            Material mat;
            String name;
            if (d <= done) {
                mat = Material.LIME_STAINED_GLASS_PANE;
                name = "&a第 " + d + " 天 &7(已领取)";
            } else if (d == todayDay) {
                mat = Material.CHEST;
                name = "&e&l第 " + d + " 天 &a(点击签到)";
                lore.add(Component.empty());
                lore.add(Text.color("&e▶ 点击签到"));
                h.todaySlot = slotOf(d);
            } else {
                mat = m != null ? Material.DIAMOND : Material.PAPER;
                name = (m != null ? "&d" : "&f") + "第 " + d + " 天";
            }
            ItemStack it = item(mat, Math.min(d, 64), Text.color(name), lore);
            if (d == todayDay) {
                ItemMeta meta = it.getItemMeta();
                meta.setEnchantmentGlintOverride(true);
                it.setItemMeta(meta);
            }
            inv.setItem(slotOf(d), it);
        }

        inv.setItem(SLOT_INFO, item(Material.CLOCK, 1, Text.color("&e&l我的签到"), List.of(
                Text.color("&7当前连续：&a" + cur + " &7天"),
                Text.color("&7最长连续：&f" + r.best() + " &7天"),
                Text.color("&7累计签到：&f" + r.total() + " &7天"),
                Text.color("&7今天：" + plugin.msg(signed ? "today-yes" : "today-no")),
                Component.empty(),
                Text.color("&8断签后从第 1 天重新开始"))));
        if (signed) {
            inv.setItem(SLOT_SIGN, item(Material.LIME_DYE, 1, Text.color("&a今天已签到"), List.of(Text.color("&7明天再来吧"))));
        } else {
            ItemStack s = item(Material.EMERALD, 1, Text.color("&a&l点击签到"), List.of(Text.color("&7今天可领：").append(
                    SignPlugin.describe(plugin.rewards().daily(r.nextStreak(today))))));
            ItemMeta meta = s.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            s.setItemMeta(meta);
            inv.setItem(SLOT_SIGN, s);
        }
        inv.setItem(SLOT_CLOSE, item(Material.BARRIER, 1, Text.color("&c关闭"), List.of()));
        p.openInventory(inv);
    }

    private static ItemStack item(Material m, int amount, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(m, Math.max(1, Math.min(amount, m.getMaxStackSize())));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        List<Component> l = new ArrayList<>();
        for (Component c : lore) {
            l.add(c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        }
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Holder h)) {
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) {
            return;
        }
        int slot = e.getRawSlot();
        if (slot == SLOT_CLOSE) {
            plugin.getServer().getScheduler().runTask(plugin, () -> p.closeInventory());
        } else if (slot == SLOT_SIGN || (h.todaySlot >= 0 && slot == h.todaySlot)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                plugin.sign(p);
                open(p);
            });
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof Holder) {
            e.setCancelled(true);
        }
    }
}
