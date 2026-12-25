package pw.mc1800.sg.taoyuan;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/** 颜色和图标小工具：配置里一律用 & 颜色码。 */
final class Text {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();

    private Text() {
    }

    static Component c(String s) {
        return AMP.deserialize(s == null ? "" : s).decoration(TextDecoration.ITALIC, false);
    }

    /** 原版物品名交给客户端翻译，显示中文。 */
    static Component name(Material m) {
        return Component.translatable(m.translationKey()).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack icon(Material m, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        it.setItemMeta(meta);
        return it;
    }

    static String num(long n) {
        return String.format("%,d", n);
    }

    static String bar(double part) {
        int n = (int) Math.floor(Math.clamp(part, 0, 1) * 10);
        return "&a" + "■".repeat(n) + "&8" + "■".repeat(10 - n);
    }

    static String minutes(int seconds) {
        return seconds >= 60 ? (seconds + 59) / 60 + " 分钟" : seconds + " 秒";
    }
}
