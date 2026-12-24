package pw.mc1800.sg.icewater;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Iron block elevator: every single elevator block (default IRON_BLOCK) is one floor.
 * Standing on one: jump = go to the next one straight above, start sneaking = go to the next one straight below.
 * A target floor needs two passable blocks above it (air, signs, carpets...). No limit on distance.
 * Teleports with cause PLUGIN so island protection (BentoBox lock / ban) still applies.
 */
final class Elevator implements Listener {

    private static final long COOLDOWN_MS = 400;

    private final JavaPlugin plugin;
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private boolean enabled;
    private List<String> worlds;
    private Material block;
    private boolean debug;

    Elevator(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        enabled = plugin.getConfig().getBoolean("elevator.enabled", true);
        worlds = plugin.getConfig().getStringList("elevator.worlds");
        String name = plugin.getConfig().getString("elevator.block", "IRON_BLOCK");
        Material m = name == null ? null : Material.matchMaterial(name);
        if (m == null || !m.isBlock()) {
            plugin.getLogger().warning("elevator.block '" + name + "' is not a block, using IRON_BLOCK");
            m = Material.IRON_BLOCK;
        }
        block = m;
        debug = plugin.getConfig().getBoolean("elevator.debug", false);
    }

    boolean debugOn() { return debug; }

    boolean enabled() { return enabled; }
    Material block() { return block; }
    List<String> worlds() { return worlds; }

    /*
     * 1.2.1: going up did not work. Paper fires PlayerJumpEvent while it is handling the move packet, and a
     * cancelled jump makes Paper pull the player back to getFrom() - which overwrote a teleport done inside
     * the event (log: "moved too quickly! ...,-81.0,..."). Now the event only decides and cancels; the
     * teleport runs on the next tick, after Paper has finished with that packet. Sneak uses the same path.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        if (prepare(event.getPlayer(), event.getFrom(), true)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        prepare(event.getPlayer(), event.getPlayer().getLocation(), false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastUse.remove(event.getPlayer().getUniqueId());
    }

    private void debug(String msg) {
        if (debug) plugin.getLogger().info("[elevator] " + msg);
    }

    /**
     * Decide whether this jump/sneak uses the elevator and, if so, schedule the teleport for the next tick.
     * @param from where the player stood (for a jump: the position before the jump started)
     * @return true if a teleport was scheduled (the jump should be cancelled)
     */
    private boolean prepare(Player player, Location from, boolean up) {
        String dir = up ? "up" : "down";
        if (!enabled || player.getGameMode() == GameMode.SPECTATOR) return false;
        World world = from.getWorld();
        if (world == null || (!worlds.isEmpty() && !worlds.contains(world.getName()))) return false;
        // the block the feet stand on: just below the feet position (feet y is the top face of that block)
        Block base = world.getBlockAt(from.getBlockX(), (int) Math.floor(from.getY() - 0.05), from.getBlockZ());
        if (base.getType() != block) {
            debug(player.getName() + " " + dir + ": standing on " + base.getType() + " at " + xyz(base) + ", not an elevator");
            return false;
        }

        long now = System.currentTimeMillis();
        Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < COOLDOWN_MS) {
            debug(player.getName() + " " + dir + ": cooldown");
            return false;
        }

        Block target = find(base, up);
        if (target == null) {
            debug(player.getName() + " " + dir + ": no usable " + block + " " + (up ? "above " : "below ") + xyz(base));
            return false;
        }
        lastUse.put(player.getUniqueId(), now);
        debug(player.getName() + " " + dir + ": " + xyz(base) + " -> " + xyz(target));

        UUID id = player.getUniqueId();
        float yaw = from.getYaw(), pitch = from.getPitch();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player p = plugin.getServer().getPlayer(id);
            if (p == null || !p.isOnline() || p.getWorld() != world) return;
            Location dest = new Location(world, target.getX() + 0.5, target.getY() + 1, target.getZ() + 0.5, yaw, pitch);
            boolean ok = p.teleport(dest, PlayerTeleportEvent.TeleportCause.PLUGIN);
            debug(p.getName() + " " + dir + ": teleport " + (ok ? "ok" : "cancelled by another plugin"));
            if (!ok) return;
            p.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
            p.sendActionBar(up ? Component.text("⬆ 电梯上行", NamedTextColor.GREEN)
                               : Component.text("⬇ 电梯下行", NamedTextColor.AQUA));
        });
        return true;
    }

    private static String xyz(Block b) {
        return b.getX() + "," + b.getY() + "," + b.getZ();
    }

    private Block find(Block base, boolean up) {
        World w = base.getWorld();
        int x = base.getX(), z = base.getZ();
        if (up) {
            for (int y = base.getY() + 1; y < w.getMaxHeight(); y++) {
                Block b = w.getBlockAt(x, y, z);
                if (b.getType() == block && standable(b)) return b;
            }
        } else {
            for (int y = base.getY() - 1; y >= w.getMinHeight(); y--) {
                Block b = w.getBlockAt(x, y, z);
                if (b.getType() == block && standable(b)) return b;
            }
        }
        return null;
    }

    /** two blocks above the floor must not be solid: air, signs, carpets, flowers, etc. */
    private static boolean standable(Block floor) {
        World w = floor.getWorld();
        int top = w.getMaxHeight();
        for (int i = 1; i <= 2; i++) {
            int y = floor.getY() + i;
            if (y >= top) continue; // above build limit is open air
            Block b = floor.getRelative(0, i, 0);
            if (!(b.isPassable() || b.getType().name().endsWith("_CARPET"))) return false;
        }
        return true;
    }
}
