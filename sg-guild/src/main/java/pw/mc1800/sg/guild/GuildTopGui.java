package pw.mc1800.sg.guild;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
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
import pw.mc1800.sg.guild.model.Guild;
import pw.mc1800.sg.guild.model.Land;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 公会排行界面（/g top 不带参数时打开）：按累计捐献排前 28 名，
 * 开放了传送点的公会点一下就传送过去（/g visit）。
 */
final class GuildTopGui implements Listener {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    private static final int CLOSE = 49;

    private static final Material[] TOP_BANNERS = {Material.YELLOW_BANNER, Material.LIGHT_GRAY_BANNER, Material.ORANGE_BANNER};

    private final GuildPlugin plugin;

    GuildTopGui(GuildPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class Holder implements InventoryHolder {
        final Map<Integer, Integer> guildBySlot = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p) {
        GuildManager gm = plugin.manager();
        List<Guild> all = new ArrayList<>(gm.guilds());
        all.sort(Comparator.comparingDouble((Guild g) -> g.fundsTotal()).reversed());
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("公会排行 · 累计捐献"));
        h.inv = inv;
        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, pane);
        }
        inv.setItem(4, item(Material.EMERALD, gold("公会排行"), List.of(
                white("按公会累计捐献排名"),
                white("公会开放了传送点的，点一下就能过去参观"),
                Component.text("会长/副会长：/g warp 开放或关闭传送点", NamedTextColor.AQUA)
                        .decoration(TextDecoration.ITALIC, false))));
        if (all.isEmpty()) {
            inv.setItem(22, item(Material.BARRIER, white("还没有公会"), List.of()));
        }
        for (int i = 0; i < Math.min(all.size(), SLOTS.length); i++) {
            Guild g = all.get(i);
            Land land = gm.land(g.id());
            boolean canGo = g.warpOpen() && land != null && !land.frozen();
            List<Component> lore = new ArrayList<>();
            lore.add(white("等级：Lv" + g.level() + "  人数：" + g.members().size()));
            lore.add(white("累计捐献：" + plugin.economy().format(g.fundsTotal())));
            lore.add(white("公会岛：" + (land == null ? "还没有" : land.side() + "×" + land.side())));
            lore.add(Component.empty());
            lore.add(canGo
                    ? Component.text("传送点已开放，点击传送", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false)
                    : Component.text("传送点未开放", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
            Material m = i < TOP_BANNERS.length ? TOP_BANNERS[i] : Material.WHITE_BANNER;
            inv.setItem(SLOTS[i], item(m, gold("#" + (i + 1) + " " + g.name()), lore));
            h.guildBySlot.put(SLOTS[i], g.id());
        }
        inv.setItem(CLOSE, item(Material.BARRIER, Component.text("关闭", NamedTextColor.RED)
                .decoration(TextDecoration.BOLD, true).decoration(TextDecoration.ITALIC, false), List.of()));
        p.openInventory(inv);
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
        if (slot == CLOSE) {
            p.closeInventory();
            return;
        }
        Integer id = h.guildBySlot.get(slot);
        if (id == null) {
            return;
        }
        Guild g = plugin.manager().guild(id);
        p.closeInventory();
        if (g != null) {
            plugin.service().visit(p, g);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof Holder) {
            e.setCancelled(true);
        }
    }

    private static Component gold(String s) {
        return Component.text(s, NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true).decoration(TextDecoration.ITALIC, false);
    }

    private static Component white(String s) {
        return Component.text(s, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack item(Material m, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }
}
