package pw.mc1800.sg.yewai;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import pw.mc1800.sg.yaml.SafeYaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 探索图鉴：找到一种遗迹、打倒一种精英就点亮一格，集齐一排领奖。进度存 codex.yml。 */
final class Codex implements Listener {

    private static final class Menu implements InventoryHolder {
        private Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final YewaiPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    Codex(YewaiPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "codex.yml");
        this.data = SafeYaml.load(file, plugin.getLogger());
    }

    private ConfigurationSection rows() {
        return plugin.section("codex.rows");
    }

    /** 这一排有哪些格：id -> 名字。 */
    private List<String> cells(String row) {
        return new ArrayList<>(plugin.section("codex.rows." + row + ".cells").getKeys(false));
    }

    private boolean known(String id) {
        return rows().getKeys(false).stream().anyMatch(r -> cells(r).contains(id));
    }

    private List<String> lit(UUID u) {
        return data.getStringList(u + ".cells");
    }

    /** 点亮一格；已经亮过或图鉴里没有这一格就什么都不做。 */
    void light(Player p, String id) {
        List<String> lit = lit(p.getUniqueId());
        if (!plugin.getConfig().getBoolean("codex.enabled", true) || lit.contains(id) || !known(id)) {
            return;
        }
        lit.add(id);
        data.set(p.getUniqueId() + ".name", p.getName());
        data.set(p.getUniqueId() + ".cells", lit);
        List<String> done = data.getStringList(p.getUniqueId() + ".rows");
        List<String> won = new ArrayList<>();
        for (String r : rows().getKeys(false)) {
            if (cells(r).contains(id)) {
                List<String> cs = cells(r);
                plugin.msg(p, "&f图鉴点亮：&e" + rows().getString(r + ".cells." + id) + " &7（" + rows().getString(r + ".name", r) + " "
                        + cs.stream().filter(lit::contains).count() + "/" + cs.size() + "，&e/yewai tujian &7查看）");
            }
            if (!done.contains(r) && lit.containsAll(cells(r))) {
                done.add(r);
                won.add(r);
            }
        }
        boolean all = !won.isEmpty() && done.containsAll(rows().getKeys(false)) && !done.contains("all");
        if (all) {
            done.add("all");
        }
        data.set(p.getUniqueId() + ".rows", done);
        save(); // 先记下已领再发奖，中途出错也不会重复领
        for (String r : won) {
            reward(p, "codex.rows." + r, "集齐图鉴「" + rows().getString(r + ".name", r) + "」");
        }
        if (all) {
            reward(p, "codex.all", "集齐全部野外图鉴");
        }
    }

    private void reward(Player p, String path, String what) {
        for (String cmd : plugin.getConfig().getStringList(path + ".commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()));
        }
        plugin.msg(p, "&a" + what + "&f！奖励：" + plugin.getConfig().getString(path + ".reward", ""));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
    }

    private void save() {
        try {
            SafeYaml.save(data, file);
        } catch (IOException e) {
            plugin.getLogger().severe("codex.yml 存不进去：" + e);
        }
    }

    void open(Player p) {
        List<String> rows = new ArrayList<>(rows().getKeys(false));
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, Math.min(6, Math.max(1, rows.size())) * 9, YewaiPlugin.c("&8野外图鉴"));
        List<String> lit = lit(p.getUniqueId());
        Set<String> done = Set.copyOf(data.getStringList(p.getUniqueId() + ".rows"));
        for (int i = 0; i < rows.size() && i < 6; i++) {
            String r = rows.get(i);
            List<String> cs = cells(r);
            long n = cs.stream().filter(lit::contains).count();
            m.inv.setItem(i * 9, icon(done.contains(r) ? Material.ENCHANTED_BOOK : Material.BOOK, "&6&l" + rows().getString(r + ".name", r),
                    List.of("&7进度 &f" + n + "/" + cs.size(), "&7集齐奖励：" + rows().getString(r + ".reward", ""), done.contains(r) ? "&a已领取" : "&7集齐时自动发放",
                            "&7全部集齐另有：" + plugin.getConfig().getString("codex.all.reward", ""))));
            for (int j = 0; j < cs.size() && j < 8; j++) {
                boolean on = lit.contains(cs.get(j));
                m.inv.setItem(i * 9 + 1 + j, icon(on ? Material.LIME_DYE : Material.GRAY_DYE, (on ? "&a" : "&7") + rows().getString(r + ".cells." + cs.get(j)),
                        List.of(on ? "&a已点亮" : "&7" + rows().getString(r + ".hint", "还没找到"))));
            }
        }
        p.openInventory(m.inv);
    }

    private static ItemStack icon(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(plain(name));
        meta.lore(lore.stream().map(Codex::plain).toList());
        it.setItemMeta(meta);
        return it;
    }

    private static Component plain(String s) {
        return YewaiPlugin.c(s).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder(false) instanceof Menu) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof Menu) {
            e.setCancelled(true);
        }
    }
}
