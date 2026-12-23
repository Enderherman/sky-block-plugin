package pw.mc1800.sg.carry;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashSet;
import java.util.Set;

record CarrySettings(Set<String> allowedWorlds, Set<String> plotWorlds, String plotDenied, boolean chineseNames, String worldDenied, String placeDenied,
                     String mythicDenied, String pickedUp, Set<String> residenceWorlds, String residenceFlag, boolean residenceWild,
                     String residenceDenied, String plotFull) {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    CarrySettings(FileConfiguration c) {
        this(new HashSet<>(c.getStringList("allowed-worlds")),
                new HashSet<>(c.getStringList("plot-worlds")),
                c.getString("messages.plot-denied", "<red>只能抱自己地皮上的生物（或被 trust/add 的地皮）</red>"),
                c.getBoolean("chinese-names", true),
                c.getString("messages.world-denied", "<red>这里不能抱生物</red>"),
                c.getString("messages.place-denied", "<red>这里不能放下生物</red>"),
                c.getString("messages.mythic-denied", "<red>这只生物抱不起来</red>"),
                c.getString("messages.picked-up", "<green>你抱起了</green> <yellow><mob></yellow>"),
                new HashSet<>(c.getStringList("residence-worlds")),
                c.getString("residence-flag", "animalkilling"),
                c.getBoolean("residence-wild", true),
                c.getString("messages.residence-denied", "<red>只能在自己的领地（或被 /res padd 信任的领地）里抱、放生物</red>"),
                c.getString("messages.plot-full", "<red>放不下了！这块地皮的动物加村民最多 <yellow><cap></yellow> 只，已经满了</red>"));
    }

    boolean worldAllowed(String world) {
        return allowedWorlds.contains(world);
    }

    boolean plotWorld(String world) {
        return plotWorlds.contains(world);
    }

    boolean residenceWorld(String world) {
        return residenceWorlds.contains(world);
    }

    static Component msg(String s) {
        return MM.deserialize(s);
    }

    static Component full(String s, int cap) {
        return MM.deserialize(s, Placeholder.unparsed("cap", String.valueOf(cap)));
    }

    static Component msg(String s, Component mob) {
        return MM.deserialize(s, Placeholder.component("mob", mob));
    }
}
