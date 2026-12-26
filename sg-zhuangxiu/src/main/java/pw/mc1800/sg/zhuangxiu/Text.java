package pw.mc1800.sg.zhuangxiu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;

final class Text {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();

    private Text() {
    }

    static Component c(String s) {
        return AMP.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    static ItemStack icon(Material m, String name, boolean glow, String... lore) {
        return label(new ItemStack(m), name, glow, lore);
    }

    static ItemStack label(ItemStack it, String name, boolean glow, String... lore) {
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        meta.lore(Arrays.stream(lore).map(Text::c).toList());
        meta.addItemFlags(ItemFlag.values());
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        it.setItemMeta(meta);
        return it;
    }
}
