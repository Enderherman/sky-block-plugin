package pw.mc1800.sg.island;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

import world.bentobox.bentobox.BentoBox;
import world.bentobox.bentobox.api.flags.Flag;

/**
 * 在 BentoBox 的 /is settings 里加「幻翼生成」岛屿设置。
 * 关闭后，该岛范围内（整个岛屿格子）不再自然生成幻翼；刷怪蛋、刷怪笼、指令召唤不受影响。
 * 显示名和说明在 plugins/BentoBox/locales/BentoBox/zh-CN.yml 的 protection.flags.PHANTOM_SPAWN。
 */
public final class IslandPlugin extends JavaPlugin implements Listener {

    public static final String PHANTOM_FLAG_ID = "PHANTOM_SPAWN";

    private Flag phantomFlag;

    @Override
    public void onEnable() {
        BentoBox bentoBox = BentoBox.getInstance();
        phantomFlag = bentoBox.getFlagsManager().getFlag(PHANTOM_FLAG_ID).orElse(null);
        if (phantomFlag == null) {
            phantomFlag = new Flag.Builder(PHANTOM_FLAG_ID, Material.PHANTOM_MEMBRANE)
                    .type(Flag.Type.SETTING)
                    .mode(Flag.Mode.BASIC)
                    .defaultSetting(true)
                    .build();
            if (!bentoBox.getFlagsManager().registerFlag(phantomFlag)) {
                getLogger().warning("注册岛屿设置 " + PHANTOM_FLAG_ID + " 失败");
            }
        }
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("已加载岛屿设置：幻翼生成（" + PHANTOM_FLAG_ID + "）");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPhantomSpawn(CreatureSpawnEvent event) {
        if (event.getEntityType() != EntityType.PHANTOM
                || event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL) {
            return;
        }
        BentoBox bentoBox = BentoBox.getInstance();
        if (!bentoBox.getIWM().inWorld(event.getLocation())) {
            return;
        }
        // 幻翼在玩家头顶 20~34 格、水平 ±10 格处生成，可能在保护范围外，所以按整个岛屿格子判断
        bentoBox.getIslands().getIslandAt(event.getLocation())
                .filter(island -> !island.isAllowed(phantomFlag))
                .ifPresent(island -> event.setCancelled(true));
    }
}
