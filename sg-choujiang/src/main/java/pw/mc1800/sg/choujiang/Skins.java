package pw.mc1800.sg.choujiang;

import io.papermc.paper.event.player.PlayerArmSwingEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 武器外观：只改物品的模型和流光，不碰材质、附魔、属性和 SG-RPG 的标记，随时能换回来。
 * 只能套在绑定自己的兑换装备上，这样外观不会跟着武器卖给别人。
 */
final class Skins implements Listener {

    /** SG-RPG 升级装备时按这两个标记把外观带过去，改名要两边一起改。 */
    private static final NamespacedKey SKIN = new NamespacedKey("sgchoujiang", "skin");
    /** 套外观以前有没有写死流光，换回来时照原样还。 */
    private static final NamespacedKey GLINT = new NamespacedKey("sgchoujiang", "skin_glint");
    private static final NamespacedKey OWNER = new NamespacedKey("sgrpg", "gear_owner");

    private final ChoujiangPlugin plugin;
    private final Map<UUID, Long> last = new HashMap<>();

    Skins(ChoujiangPlugin plugin) {
        this.plugin = plugin;
    }

    /** 这件东西身上的外观 id，没有是空的。 */
    static String on(ItemStack it) {
        return it == null || it.isEmpty() ? "" : it.getPersistentDataContainer().getOrDefault(SKIN, PersistentDataType.STRING, "");
    }

    /** 这款外观套在这件东西上用哪个模型，套不了返回 null。fits 里先认装备 id，再认 sword / axe。 */
    private static String model(Prize z, ItemStack it) {
        String gear = it.getPersistentDataContainer().get(ChoujiangPlugin.GEAR, PersistentDataType.STRING);
        if (gear == null) {
            return null;
        }
        Material m = it.getType();
        return z.fits().getOrDefault(gear, z.fits().get(Tag.ITEMS_SWORDS.isTagged(m) ? "sword" : Tag.ITEMS_AXES.isTagged(m) ? "axe" : ""));
    }

    /** 点外观：主手上已经是这款就换回原样，不是就套上。 */
    void toggle(Player p, Prize z) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (z.id().equals(on(it))) {
            strip(it);
            p.getInventory().setItemInMainHand(it);
            p.playSound(p, Sound.ITEM_ARMOR_EQUIP_GENERIC, 1, 1);
            p.sendMessage(Text.c("&a换回原来的样子了"));
            return;
        }
        String model = it.isEmpty() ? null : model(z, it);
        if (model == null) {
            p.sendMessage(Text.c("&e先把要换的武器拿在主手：" + z.text()));
            return;
        }
        if (!p.getUniqueId().toString().equals(it.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING))) {
            p.sendMessage(Text.c("&e这件不是绑定你的，换不了外观"));
            return;
        }
        strip(it);
        ItemMeta meta = it.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(SKIN, PersistentDataType.STRING, z.id());
        if (meta.hasEnchantmentGlintOverride()) {
            pdc.set(GLINT, PersistentDataType.BOOLEAN, meta.getEnchantmentGlintOverride());
        }
        meta.setItemModel(NamespacedKey.minecraft(model));
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
        p.getInventory().setItemInMainHand(it);
        p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1, 1.2f);
        p.sendMessage(Text.c("&a换上 " + z.name() + "&a，伤害和附魔都没变。再点一下换回来"));
    }

    private static void strip(ItemStack it) {
        if (on(it).isEmpty()) {
            return;
        }
        ItemMeta meta = it.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        meta.setItemModel(null);
        meta.setEnchantmentGlintOverride(pdc.get(GLINT, PersistentDataType.BOOLEAN));
        pdc.remove(SKIN);
        pdc.remove(GLINT);
        it.setItemMeta(meta);
    }

    /** 挥动时飘几片，半秒最多一次。 */
    @EventHandler(ignoreCancelled = true)
    public void onSwing(PlayerArmSwingEvent e) {
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Prize z = plugin.pool().prizes().get(on(p.getInventory().getItemInMainHand()));
        if (z == null || z.particle() == null || Looks.hidden(p)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - last.getOrDefault(p.getUniqueId(), 0L) < 500) {
            return;
        }
        last.put(p.getUniqueId(), now);
        Location at = p.getEyeLocation();
        at.add(at.getDirection().multiply(1.2)).subtract(0, 0.35, 0);
        at.getWorld().spawnParticle(z.particle(), at, 6, 0.35, 0.2, 0.35, 0);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        last.remove(e.getPlayer().getUniqueId());
    }
}
