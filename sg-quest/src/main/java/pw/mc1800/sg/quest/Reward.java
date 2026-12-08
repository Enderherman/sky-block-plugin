package pw.mc1800.sg.quest;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 奖励：money（金币）、exp（经验点）、items、commands（控制台执行，{player} 换成玩家名）。 */
final class Reward {

    final long money;
    final int exp;
    final List<ItemStack> items = new ArrayList<>();
    final List<String> commands;
    /** 界面里显示的奖励行（物品名用客户端翻译，显示中文） */
    final List<net.kyori.adventure.text.Component> lines = new ArrayList<>();

    Reward(ConfigurationSection s) {
        if (s == null) {
            money = 0;
            exp = 0;
            commands = List.of();
            return;
        }
        money = s.getLong("money", 0);
        exp = s.getInt("exp", 0);
        commands = s.getStringList("commands");
        for (Object o : s.getList("items", List.of())) {
            ItemStack it = parse(o);
            if (it != null) {
                items.add(it);
            }
        }
        if (money > 0) {
            lines.add(Text.c("&7 · &6" + Text.num(money) + " 金币"));
        }
        if (exp > 0) {
            lines.add(Text.c("&7 · &a" + Text.num(exp) + " 点经验"));
        }
        for (ItemStack it : items) {
            net.kyori.adventure.text.Component n = it.getItemMeta() != null && it.getItemMeta().hasDisplayName()
                    ? it.getItemMeta().displayName()
                    : net.kyori.adventure.text.Component.translatable(it.getType().translationKey())
                    .color(net.kyori.adventure.text.format.NamedTextColor.WHITE);
            lines.add(Text.c("&7 · ").append(n).append(Text.c(" &7×" + it.getAmount())));
        }
        for (String t : s.getStringList("text")) {
            lines.add(Text.c("&7 · " + t));
        }
    }

    @SuppressWarnings("unchecked")
    private static ItemStack parse(Object o) {
        if (o instanceof String str) {
            String[] a = str.trim().split("\\s+");
            Material m = Text.mat(a[0], null);
            if (m == null) {
                Bukkit.getLogger().warning("[SG-Quest] 奖励里未知物品 " + str);
                return null;
            }
            return new ItemStack(m, a.length > 1 ? Integer.parseInt(a[1]) : 1);
        }
        if (o instanceof Map<?, ?> mp) {
            Map<String, Object> m = (Map<String, Object>) mp;
            Material mat = Text.mat(String.valueOf(m.get("material")), null);
            if (mat == null) {
                return null;
            }
            ItemStack it = new ItemStack(mat, ((Number) m.getOrDefault("amount", 1)).intValue());
            ItemMeta meta = it.getItemMeta();
            if (m.containsKey("name")) {
                meta.displayName(Text.c(String.valueOf(m.get("name"))));
            }
            if (m.containsKey("lore")) {
                List<net.kyori.adventure.text.Component> l = new ArrayList<>();
                for (Object x : (List<Object>) m.get("lore")) {
                    l.add(Text.c(String.valueOf(x)));
                }
                meta.lore(l);
            }
            it.setItemMeta(meta);
            return it;
        }
        return null;
    }

    void give(QuestPlugin pl, Player p) {
        if (money > 0) {
            pl.deposit(p, money);
        }
        if (exp > 0) {
            p.giveExp(exp);
        }
        for (ItemStack it : items) {
            for (ItemStack left : p.getInventory().addItem(it.clone()).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
        for (String c : commands) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", p.getName()));
        }
    }

    /** 给离线/不一定在线的玩家发：金币走 Vault 离线账户，物品和命令要在线。 */
    void giveOffline(QuestPlugin pl, org.bukkit.OfflinePlayer op) {
        Player p = op.getPlayer();
        if (p != null) {
            give(pl, p);
            return;
        }
        if (money > 0) {
            pl.depositOffline(op, money);
        }
        for (String c : commands) {
            if (op.getName() != null) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", op.getName()));
            }
        }
    }
}
