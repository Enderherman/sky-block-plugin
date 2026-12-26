package pw.mc1800.sg.choujiang;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 一样奖品，读自 config.yml 的 prizes。写错了直接抛异常，整个抽奖不开，免得抽到空的。 */
record Prize(String id, Kind kind, String ref, String name, Material icon, String text, boolean once, int price,
             Particle particle, Map<String, String> fits, List<ItemStack> items) {

    enum Kind {GEAR, TITLE, TRAIL, JOIN, SKIN, ITEMS}

    static Prize read(String id, ConfigurationSection c) {
        Kind kind = Kind.valueOf(c.getString("kind", "").toUpperCase());
        Material icon = Material.matchMaterial(c.getString("icon", ""));
        if (icon == null) {
            throw new IllegalArgumentException(id + " 的 icon 不对");
        }
        Particle particle = kind == Kind.TRAIL || kind == Kind.SKIN && c.contains("particle") ? Particle.valueOf(c.getString("particle")) : null;
        if (particle != null && particle.getDataType() != Void.class) {
            throw new IllegalArgumentException(id + " 的粒子要带参数，用不了");
        }
        Map<String, String> fits = new HashMap<>();
        if (kind == Kind.SKIN) {
            ConfigurationSection f = c.getConfigurationSection("fits");
            if (f == null) {
                throw new IllegalArgumentException(id + " 没写 fits");
            }
            for (String k : f.getKeys(false)) {
                if (Material.matchMaterial(f.getString(k)) == null) {
                    throw new IllegalArgumentException(id + " 的 fits 里没有这种样子：" + f.getString(k));
                }
                fits.put(k, f.getString(k));
            }
        }
        List<ItemStack> items = new ArrayList<>();
        for (String s : c.getStringList("items")) {
            items.addAll(stacks(s));
        }
        if (kind == Kind.ITEMS && items.isEmpty() || (kind == Kind.GEAR || kind == Kind.TITLE) && c.getString("id") == null) {
            throw new IllegalArgumentException(id + " 没写清楚给什么");
        }
        return new Prize(id, kind, c.getString("id"), c.getString("name", id), icon, c.getString("text", ""),
                kind != Kind.ITEMS || c.getBoolean("once"), c.getInt("price"), particle, fits, items);
    }

    /** 往期柜卖不卖。 */
    boolean sold() {
        return once && price > 0;
    }

    private static List<ItemStack> stacks(String s) {
        int cut = s.lastIndexOf(' ');
        int n = Integer.parseInt(s.substring(cut + 1));
        String what = s.substring(0, cut);
        ItemStack one = what.startsWith("head:") ? head(what.substring(5)) : Bukkit.getItemFactory().createItemStack(what);
        List<ItemStack> out = new ArrayList<>();
        for (int left = n; left > 0; left -= one.getMaxStackSize()) {
            out.add(one.asQuantity(Math.min(left, one.getMaxStackSize())));
        }
        return out;
    }

    /** 和 SG-Zhuangxiu 杂货铺的写法一样，同一种头颅两边能叠在一起。 */
    private static ItemStack head(String s) {
        String[] a = s.split("\\|");
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + a[1] + "\"}}}";
        PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(a[1].getBytes(StandardCharsets.UTF_8)));
        profile.setProperty(new ProfileProperty("textures", Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8))));
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) it.getItemMeta();
        meta.setPlayerProfile(profile);
        meta.displayName(Text.c("&f" + a[0]));
        it.setItemMeta(meta);
        return it;
    }
}
