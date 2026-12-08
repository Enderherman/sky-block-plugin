package pw.mc1800.sg.quest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** 颜色和物品小工具：配置里一律用 & 颜色码。 */
final class Text {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();

    private Text() {
    }

    static Component c(String s) {
        return AMP.deserialize(s == null ? "" : s).decoration(TextDecoration.ITALIC, false);
    }

    static Material mat(String name, Material def) {
        if (name == null) {
            return def;
        }
        Material m = Material.matchMaterial(name.trim());
        return m == null ? def : m;
    }

    static ItemStack icon(Material m, String name, List<String> lore, boolean glow) {
        ItemStack it = new ItemStack(m == null || !m.isItem() ? Material.PAPER : m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(c(s));
        }
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        it.setItemMeta(meta);
        return it;
    }

    static ItemStack iconC(Material m, String name, List<Component> lore, boolean glow) {
        ItemStack it = icon(m, name, List.of(), glow);
        ItemMeta meta = it.getItemMeta();
        meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }

    static String num(long n) {
        return String.format("%,d", n);
    }

    static String dur(long ms) {
        long s = Math.max(0, ms / 1000);
        long d = s / 86400, h = s % 86400 / 3600, m = s % 3600 / 60;
        if (d > 0) {
            return d + " 天 " + h + " 小时";
        }
        if (h > 0) {
            return h + " 小时 " + m + " 分";
        }
        if (m > 0) {
            return m + " 分 " + (s % 60) + " 秒";
        }
        return (s % 60) + " 秒";
    }
}
