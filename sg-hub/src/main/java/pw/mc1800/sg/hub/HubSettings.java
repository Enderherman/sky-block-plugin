package pw.mc1800.sg.hub;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** 读 config.yml。 */
record HubSettings(
        boolean shiftF, String shiftFCommand,
        String joinTitle, String joinSubtitle, int fadeIn, int stay, int fadeOut, int titleDelay,
        String joinMessage, String quitMessage,
        boolean tips, int tipInterval, int tipStay, List<String> tipMessages, List<String> tipBeforeLogin,
        boolean chat, String chatFormat,
        Lobby lobby) {

    record Lobby(boolean enabled, boolean teleportOnJoin, double voidY, GameMode gamemode,
                 boolean noDamage, boolean noHunger, boolean protectBlocks, boolean protectInteract, boolean lockInventory,
                 boolean clearOnJoin, List<HubItem> items) {
    }

    record HubItem(String id, int slot, Material material, String name, List<String> lore, String command) {
    }

    static HubSettings load(FileConfiguration c, Logger log) {
        ConfigurationSection l = c.getConfigurationSection("lobby");
        Lobby lobby;
        if (l == null) {
            lobby = new Lobby(false, false, -10, null, false, false, false, false, false, false, List.of());
        } else {
            GameMode gm = null;
            String gms = l.getString("gamemode", "");
            if (!gms.isBlank()) {
                try {
                    gm = GameMode.valueOf(gms.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    log.warning("lobby.gamemode 不认识：" + gms);
                }
            }
            List<HubItem> items = new ArrayList<>();
            ConfigurationSection is = l.getConfigurationSection("items");
            if (is != null) {
                for (String id : is.getKeys(false)) {
                    ConfigurationSection s = is.getConfigurationSection(id);
                    if (s == null) {
                        continue;
                    }
                    Material m = Material.matchMaterial(s.getString("material", "STONE"));
                    if (m == null || !m.isItem()) {
                        log.warning("大厅道具 " + id + " 的 material 不认识：" + s.getString("material"));
                        continue;
                    }
                    int slot = s.getInt("slot", 0);
                    if (slot < 0 || slot > 35) {
                        log.warning("大厅道具 " + id + " 的 slot 要在 0~35 之间");
                        continue;
                    }
                    items.add(new HubItem(id, slot, m, s.getString("name", ""), s.getStringList("lore"),
                            s.getString("command", "")));
                }
            }
            lobby = new Lobby(l.getBoolean("enabled", false), l.getBoolean("teleport-on-join", true),
                    l.getDouble("void-y", -10), gm, l.getBoolean("no-damage", true), l.getBoolean("no-hunger", true),
                    l.getBoolean("protect-blocks", true), l.getBoolean("protect-interact", true), l.getBoolean("lock-inventory", true),
                    l.getBoolean("clear-inventory-on-join", true), List.copyOf(items));
        }
        return new HubSettings(
                c.getBoolean("shift-f.enabled", true), stripSlash(c.getString("shift-f.command", "caidan")),
                c.getString("join.title", ""), c.getString("join.subtitle", ""),
                c.getInt("join.fade-in", 10), c.getInt("join.stay", 60), c.getInt("join.fade-out", 20),
                Math.max(0, c.getInt("join.delay-ticks", 20)),
                c.getString("join.join-message", "default"), c.getString("join.quit-message", "default"),
                c.getBoolean("tips.enabled", false), Math.max(5, c.getInt("tips.interval-seconds", 40)),
                Math.max(1, c.getInt("tips.stay-seconds", 5)), List.copyOf(c.getStringList("tips.messages")),
                List.copyOf(c.getStringList("tips.before-login-messages")),
                c.getBoolean("chat.enabled", false), c.getString("chat.format", "&f%player_name%&7: &f{message}"),
                lobby);
    }

    static String stripSlash(String s) {
        s = s == null ? "" : s.trim();
        return s.startsWith("/") ? s.substring(1) : s;
    }
}
