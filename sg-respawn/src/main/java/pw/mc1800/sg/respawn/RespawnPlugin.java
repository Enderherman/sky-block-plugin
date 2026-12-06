package pw.mc1800.sg.respawn;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.api.addons.GameModeAddon;
import world.bentobox.bentobox.database.objects.Island;

/**
 * 在主城等「不是岛屿」的世界死亡、又没有床/重生锚时，复活到自己岛上的家。
 * 岛屿世界（含下界/末地）里死亡由 BentoBox 的 ISLAND_RESPAWN 处理，这里不管。
 */
public final class RespawnPlugin extends JavaPlugin implements Listener {

    private final Map<UUID, String> deathWorld = new HashMap<>();
    private String gamemode;
    private boolean respectBed;
    private List<String> worlds;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        gamemode = getConfig().getString("gamemode", "AcidIsland");
        respectBed = getConfig().getBoolean("respect-bed", true);
        worlds = getConfig().getStringList("worlds");
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("已启用：非岛屿世界死亡后复活到 " + gamemode + " 岛屿");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        deathWorld.put(e.getPlayer().getUniqueId(), e.getPlayer().getWorld().getName());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        deathWorld.remove(e.getPlayer().getUniqueId());
    }

    // HIGHEST：在 EssentialsSpawn（HIGH）之后执行，覆盖它的「回主城出生点」
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        String died = deathWorld.remove(p.getUniqueId());
        if (died == null) {
            died = p.getWorld().getName();
        }
        if (respectBed && (e.isBedSpawn() || e.isAnchorSpawn())) {
            return;
        }
        GameModeAddon gm = findGameMode();
        if (gm == null) {
            return;
        }
        World diedWorld = getServer().getWorld(died);
        if (diedWorld != null && gm.inWorld(diedWorld)) {
            return; // 岛屿世界交给 BentoBox
        }
        if (!worlds.isEmpty() && !worlds.contains(died)) {
            return;
        }
        World over = gm.getOverWorld();
        if (over == null) {
            return;
        }
        BentoBox bb = BentoBox.getInstance();
        Island island = bb.getIslands().getIsland(over, p.getUniqueId());
        if (island == null) {
            return; // 还没有岛：留在主城
        }
        Location home = bb.getIslands().getHomeLocation(over, p.getUniqueId());
        if (home == null) {
            home = island.getSpawnPoint(org.bukkit.World.Environment.NORMAL);
        }
        if (home == null) {
            home = island.getProtectionCenter().clone().add(0.5, 1, 0.5);
        }
        e.setRespawnLocation(home);
    }

    private GameModeAddon findGameMode() {
        for (GameModeAddon a : BentoBox.getInstance().getAddonsManager().getGameModeAddons()) {
            if (a.getDescription().getName().equalsIgnoreCase(gamemode)) {
                return a;
            }
        }
        return null;
    }
}
