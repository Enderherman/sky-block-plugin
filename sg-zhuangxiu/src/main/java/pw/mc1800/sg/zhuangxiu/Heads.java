package pw.mc1800.sg.zhuangxiu;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/** 杂货铺的货架，读自 heads.yml。 */
final class Heads {

    record Head(String name, ItemStack item) {
    }

    record Shelf(String name, Material icon, int price, List<Head> heads) {
    }

    private Heads() {
    }

    static List<Shelf> load(ConfigurationSection all, Logger log) {
        List<Shelf> out = new ArrayList<>();
        for (String id : all == null ? List.<String>of() : all.getKeys(false)) {
            ConfigurationSection c = all.getConfigurationSection(id);
            int price = c.getInt("price");
            if (price <= 0) {
                log.warning("杂货铺「" + id + "」没写价格，整类不卖");
                continue;
            }
            List<Head> heads = new ArrayList<>();
            for (String line : c.getStringList("heads")) {
                String[] a = line.split("\\|");
                if (a.length != 2 || !a[1].matches("[0-9a-f]{50,64}")) {
                    log.warning("杂货铺「" + id + "」这行看不懂，跳过：" + line);
                    continue;
                }
                heads.add(new Head(a[0], item(a[0], a[1])));
            }
            Material icon = Material.matchMaterial(c.getString("icon", ""));
            out.add(new Shelf(id, icon == null ? Material.PLAYER_HEAD : icon, price, heads));
        }
        return out;
    }

    /** 同一个贴图永远是同一个编号，买两次、放下再挖起来都能叠在一起。 */
    private static ItemStack item(String name, String texture) {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + texture + "\"}}}";
        PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(texture.getBytes(StandardCharsets.UTF_8)));
        profile.setProperty(new ProfileProperty("textures", Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8))));
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) it.getItemMeta();
        meta.setPlayerProfile(profile);
        meta.displayName(Text.c("&f" + name));
        it.setItemMeta(meta);
        return it;
    }
}
