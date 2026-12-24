package pw.mc1800.sg.icewater;

import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 1) Island worlds: survival players breaking ICE (without Silk Touch) leave water even when the block
 *    below is air. Vanilla only does that when there is a block below. Nether stays vanilla.
 * 2) Free enchanting table(s) in the main city (see FreeEnchant / config.yml free-enchant).
 */
public final class IceWaterPlugin extends JavaPlugin implements Listener {

    private static final Set<String> WORLDS = Set.of("daoyu", "daoyu_the_end");
    private FreeEnchant freeEnchant;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        addMissingElevatorSection();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("Enabled: breaking ice leaves water in " + WORLDS);

        Elevator elevator = new Elevator(this);
        elevator.load();
        getServer().getPluginManager().registerEvents(elevator, this);
        if (elevator.enabled()) {
            getLogger().info("Iron elevator enabled: block " + elevator.block() + ", worlds "
                    + (elevator.worlds().isEmpty() ? "all" : elevator.worlds()) + ", debug " + elevator.debugOn());
        } else {
            getLogger().info("Iron elevator disabled (elevator.enabled: false)");
        }

        Baltop baltop = new Baltop(this);
        org.bukkit.command.PluginCommand cmd = getCommand("baltop");
        if (cmd != null) {
            cmd.setExecutor(baltop);
            cmd.setTabCompleter(baltop);
            getLogger().info("Enabled chat /baltop (aliases " + cmd.getAliases() + ")");
        }
        freeEnchant = new FreeEnchant(this);
        // worlds (zhucheng is the main world, others via Multiverse) are loaded by the time the first tick runs
        getServer().getScheduler().runTask(this, freeEnchant::load);
        getServer().getPluginManager().registerEvents(freeEnchant, this);
    }

    /**
     * Upgrading from 1.1.x: the existing config.yml has no elevator section. Append the default block as text,
     * so the rest of the file (free-enchant tables, comments) stays exactly as it is.
     */
    private void addMissingElevatorSection() {
        java.io.File file = new java.io.File(getDataFolder(), "config.yml");
        if ((getConfig().isConfigurationSection("elevator") && getConfig().isSet("elevator.enabled"))
                || YamlHasKey.top(file, "elevator")) {
            addMissingDebugKey(file);
            return;
        }
        String block = "\n# 铁块电梯：单个铁块就是一层。站在铁块上跳 = 去正上方下一个铁块，按 Shift = 去正下方下一个铁块。\n"
                + "# 目标铁块上方两格要能站人（空气、告示牌、地毯等）。worlds: [] = 所有世界。\n"
                + "elevator:\n"
                + "  enabled: true\n"
                + "  worlds: []\n"
                + "  block: IRON_BLOCK\n"
                + "  # true = 每次跳/蹲的电梯判定结果写进服务端日志（排查问题用）\n"
                + "  debug: false\n";
        try {
            java.nio.file.Files.writeString(file.toPath(), block, java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.APPEND);
            reloadConfig();
            getLogger().info("Added default elevator section to config.yml");
        } catch (java.io.IOException e) {
            getLogger().warning("Could not add elevator section to config.yml (using defaults): " + e.getMessage());
        }
    }

    /** Upgrading from 1.2.0: the elevator section exists but has no debug key. Insert it as text after the section's last line. */
    private void addMissingDebugKey(java.io.File file) {
        try {
            java.util.List<String> lines = new java.util.ArrayList<>(
                    java.nio.file.Files.readAllLines(file.toPath(), java.nio.charset.StandardCharsets.UTF_8));
            int start = -1;
            for (int i = 0; i < lines.size(); i++) if (lines.get(i).startsWith("elevator:")) { start = i; break; }
            if (start < 0) return;
            int end = start; // last indented line of the section
            for (int i = start + 1; i < lines.size(); i++) {
                String l = lines.get(i);
                if (l.isBlank() || l.startsWith("#")) continue;
                if (!l.startsWith(" ")) break;
                if (l.trim().startsWith("debug:")) return; // already there
                end = i;
            }
            lines.add(end + 1, "  debug: false");
            lines.add(end + 1, "  # true = 每次跳/蹲的电梯判定结果写进服务端日志（排查问题用）");
            java.nio.file.Files.write(file.toPath(), lines, java.nio.charset.StandardCharsets.UTF_8);
            reloadConfig();
            getLogger().info("Added elevator.debug: false to config.yml");
        } catch (java.io.IOException e) {
            getLogger().warning("Could not add elevator.debug to config.yml (default false): " + e.getMessage());
        }
    }

    /** tiny helper: does the file have a top-level "key:" line */
    private static final class YamlHasKey {
        static boolean top(java.io.File f, String key) {
            try {
                for (String line : java.nio.file.Files.readAllLines(f.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
                    if (line.startsWith(key + ":")) return true;
                }
            } catch (java.io.IOException ignored) {
            }
            return false;
        }
    }

    @Override
    public void onDisable() {
        if (freeEnchant != null) freeEnchant.shutdown();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.ICE) return;
        World world = block.getWorld();
        if (world.getEnvironment() == World.Environment.NETHER) return;
        if (!WORLDS.contains(world.getName())) return;
        Player player = event.getPlayer();
        if (player.getGameMode() != GameMode.SURVIVAL) return;
        if (player.getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH)) return;

        getServer().getScheduler().runTask(this, () -> {
            if (block.getType().isAir()) {
                block.setType(Material.WATER);
            }
        });
    }
}
