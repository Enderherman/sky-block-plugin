package pw.mc1800.sg.mini;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.List;

/** 主城：圣诞雪球（丢不完、不能扔到地上，砸中有击退）+ 方块不可交互（箱子、活板门等） */
public final class HubFun implements Listener {

    private final MiniPlugin plugin;
    private final NamespacedKey key;

    HubFun(MiniPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "snowball");
    }

    private String hubWorld() { return plugin.getConfig().getString("hub.world", "zhucheng"); }
    private boolean inHub(World w) { return w != null && w.getName().equals(hubWorld()); }
    private boolean snowOn() { return plugin.getConfig().getBoolean("hub.snowball.enabled", true); }
    private int amount() { return Math.max(1, Math.min(16, plugin.getConfig().getInt("hub.snowball.amount", 16))); }
    private static boolean admin(Player p) { return p.hasPermission("sg.mini.admin"); }

    boolean isOurs(ItemStack it) {
        return it != null && it.getType() == Material.SNOWBALL && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private ItemStack make() {
        ItemStack it = new ItemStack(Material.SNOWBALL, amount());
        ItemMeta m = it.getItemMeta();
        m.displayName(Text.item("&b&l❄ 圣诞雪球 ❄"));
        m.lore(List.of(Text.item("&f右键丢出去，砸中别人会把他推开"), Text.item("&f丢不完，自动补满"), Text.item("&f只在主城里有")));
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    /** 每 10 tick：主城里的人补雪球，离开主城的收走 */
    void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerInventory inv = p.getInventory();
            boolean want = snowOn() && inHub(p.getWorld());
            int slot = -1;
            for (int i = 0; i < inv.getSize(); i++) {
                if (!isOurs(inv.getItem(i))) continue;
                if (!want || slot >= 0) inv.setItem(i, null); // 不在主城/多出来的都收掉
                else slot = i;
            }
            if (!want) continue;
            if (slot >= 0) {
                ItemStack it = inv.getItem(slot);
                if (it.getAmount() != amount()) it.setAmount(amount());
                continue;
            }
            int target = plugin.getConfig().getInt("hub.snowball.slot", 1);
            ItemStack cur = inv.getItem(target);
            if (cur == null || cur.getType().isAir()) inv.setItem(target, make());
            else {
                int free = inv.firstEmpty();
                if (free >= 0) inv.setItem(free, make());
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (!(e.getEntity() instanceof Snowball) || !(e.getEntity().getShooter() instanceof Player p)) return;
        if (!inHub(p.getWorld())) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (ItemStack it : p.getInventory().getContents()) {
                if (isOurs(it)) { it.setAmount(amount()); return; }
            }
        });
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Snowball ball) || !(e.getHitEntity() instanceof Player hit)) return;
        if (!inHub(hit.getWorld())) return;
        Vector dir = ball.getVelocity().clone().setY(0);
        if (dir.lengthSquared() < 1e-4) return;
        double kb = plugin.getConfig().getDouble("hub.snowball.knockback", 0.45);
        hit.setVelocity(hit.getVelocity().add(dir.normalize().multiply(kb)).setY(0.28));
        hit.getWorld().spawnParticle(Particle.SNOWFLAKE, hit.getLocation().add(0, 1.2, 0), 18, 0.3, 0.4, 0.3, 0.02);
        hit.getWorld().playSound(hit.getLocation(), Sound.BLOCK_SNOW_BREAK, 1f, 1.2f);
        if (ball.getShooter() instanceof Player from && !from.equals(hit)) {
            hit.sendActionBar(Text.c("&b❄ 被 &f" + from.getName() + " &b的雪球砸中了！"));
            from.playSound(from.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.6f);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isOurs(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    // ---------------- 主城方块不可交互 ----------------

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!inHub(e.getPlayer().getWorld()) || admin(e.getPlayer())) return;
        if (!plugin.getConfig().getBoolean("hub.no-interact", true)) return;
        if (e.getClickedBlock().getType().isInteractable()) {
            e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY); // 手里的东西照常用（雪球还能丢）
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntity(PlayerInteractEntityEvent e) {
        if (!inHub(e.getPlayer().getWorld()) || admin(e.getPlayer())) return;
        if (e.getRightClicked() instanceof Hanging || e.getRightClicked() instanceof ArmorStand) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onStand(PlayerArmorStandManipulateEvent e) {
        if (inHub(e.getPlayer().getWorld()) && !admin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        if (inHub(e.getEntity().getWorld()) && e.getRemover() instanceof Player p && !admin(p)) e.setCancelled(true);
    }
}
