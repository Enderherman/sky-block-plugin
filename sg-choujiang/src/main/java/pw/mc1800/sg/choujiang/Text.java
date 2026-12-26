package pw.mc1800.sg.choujiang;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

final class Text {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();

    private Text() {
    }

    static Component c(String s) {
        return AMP.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    /** 去掉颜色码，写日志用。 */
    static String plain(String s) {
        return s.replaceAll("&[0-9a-fk-or]", "");
    }

    static ItemStack icon(Material m, String name, boolean glow, List<String> lore) {
        return label(new ItemStack(m), name, glow, lore);
    }

    static ItemStack label(ItemStack it, String name, boolean glow, List<String> lore) {
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        meta.lore(lore.stream().map(Text::c).toList());
        meta.addItemFlags(ItemFlag.values());
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        it.setItemMeta(meta);
        return it;
    }
}
