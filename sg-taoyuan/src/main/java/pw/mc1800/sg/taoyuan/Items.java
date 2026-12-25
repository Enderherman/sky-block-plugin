package pw.mc1800.sg.taoyuan;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.FoodProperties;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 物品的认法和做法。配置里的写法：原版材质名、mm:MythicMobs 物品名、good:作物（优质作物）、dish:菜。 */
final class Items {

    private final TaoyuanPlugin plugin;
    private final NamespacedKey key;

    Items(TaoyuanPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "item");
    }

    /** 这件东西在配置里叫什么；改过名、附过魔、带特殊标记又不是我们认识的，返回 null。 */
    String id(ItemStack it) {
        if (it == null || it.isEmpty()) {
            return null;
        }
        if (!it.hasItemMeta()) {
            return it.getType().name();
        }
        String own = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (own != null) {
            return own;
        }
        String type = plugin.mythic() ? MythicHook.type(it) : null;
        if (type != null) {
            return "mm:" + type;
        }
        String brew = plugin.brewing() ? TbpHook.brew(it) : null;
        return brew == null ? null : "brew:" + brew;
    }

    boolean good(ItemStack it) {
        String id = id(it);
        return id != null && id.startsWith("good:");
    }

    ItemStack goodCrop(Material m, int amount) {
        ItemStack it = new ItemStack(m, amount);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.c("&a优质").append(Text.name(m)));
        meta.lore(List.of(Text.c("&7亲手收庄稼时偶尔会掉"), Text.c("&7拿到桃源食肆做菜用，不能种")));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, "good:" + m.name());
        it.setItemMeta(meta);
        return it;
    }

    @SuppressWarnings("UnstableApiUsage")
    ItemStack dish(Dish d, int amount) {
        ItemStack it = new ItemStack(d.look());
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Text.c(d.name()));
        List<Component> lore = new ArrayList<>();
        d.story().forEach(s -> lore.add(Text.c("&7" + s)));
        lore.add(Text.c(""));
        lore.add(Text.c("&f吃了" + plugin.effect(d.kind())));
        lore.add(Text.c("&f管 &e" + Text.minutes(d.seconds()) + "&f，再吃别的菜会换成新的"));
        lore.add(Text.c("&8演武场和深渊之塔里不生效"));
        meta.lore(lore);
        meta.setMaxStackSize(16);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, "dish:" + d.id());
        it.setItemMeta(meta);
        it.setData(DataComponentTypes.FOOD, FoodProperties.food().nutrition(10).saturation(12).canAlwaysEat(true).build());
        it.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable().consumeSeconds(1.6f).build());
        it.unsetData(DataComponentTypes.USE_REMAINDER);
        it.setAmount(amount);
        return it;
    }

    Dish dishOf(ItemStack it) {
        String id = id(it);
        return id != null && id.startsWith("dish:") ? plugin.dishes().get(id.substring(5)) : null;
    }

    Component label(String id) {
        if (id.startsWith("mm:")) {
            ItemStack it = plugin.mythic() ? MythicHook.make(id.substring(3)) : null;
            return it != null && it.getItemMeta().hasDisplayName() ? it.getItemMeta().displayName() : Text.c("&f" + id.substring(3));
        }
        if (id.startsWith("good:")) {
            return Text.c("&a优质").append(Text.name(Material.valueOf(id.substring(5))));
        }
        if (id.startsWith("dish:")) {
            Dish d = plugin.dishes().get(id.substring(5));
            return Text.c(d == null ? id : d.name());
        }
        if (id.startsWith("brew:")) {
            Drink d = plugin.drinks().get(id.substring(5));
            return Text.c(d == null ? id : d.name());
        }
        return Text.name(Material.valueOf(id));
    }

    int count(Player p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (id.equals(id(it))) {
                n += it.getAmount();
            }
        }
        return n;
    }

    /** 从背包（不含副手和装备）里拿走，返回真正拿走的数量。 */
    int take(Player p, String id, int amount) {
        PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getStorageContents();
        int left = amount;
        for (int i = 0; i < all.length && left > 0; i++) {
            if (!id.equals(id(all[i]))) {
                continue;
            }
            int n = Math.min(left, all[i].getAmount());
            left -= n;
            all[i].setAmount(all[i].getAmount() - n);
            if (all[i].getAmount() <= 0) {
                all[i] = null;
            }
        }
        inv.setStorageContents(all);
        return amount - left;
    }

    boolean takeAll(Player p, Map<String, Integer> cost, int times) {
        for (var e : cost.entrySet()) {
            if (count(p, e.getKey()) < e.getValue() * times) {
                return false;
            }
        }
        cost.forEach((k, n) -> take(p, k, n * times));
        return true;
    }

    void give(Player p, ItemStack it) {
        for (ItemStack rest : p.getInventory().addItem(it).values()) {
            p.getWorld().dropItem(p.getLocation(), rest).setOwner(p.getUniqueId());
        }
    }
}
