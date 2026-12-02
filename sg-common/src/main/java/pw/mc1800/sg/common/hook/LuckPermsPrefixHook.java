package pw.mc1800.sg.common.hook;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.PrefixNode;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

final class LuckPermsPrefixHook implements PrefixHook {

    private final Plugin plugin;
    private final LuckPerms luckPerms;

    private LuckPermsPrefixHook(Plugin plugin, LuckPerms luckPerms) {
        this.plugin = plugin;
        this.luckPerms = luckPerms;
    }

    static PrefixHook create(Plugin plugin) {
        return new LuckPermsPrefixHook(plugin, LuckPermsProvider.get());
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void setPrefix(UUID uuid, int weight, String prefix) {
        luckPerms.getUserManager().modifyUser(uuid, user -> {
            user.data().clear(NodeType.PREFIX.predicate(n -> n.getPriority() == weight));
            if (prefix != null && !prefix.isEmpty()) {
                user.data().add(PrefixNode.builder(prefix, weight).build());
            }
        }).exceptionally(t -> {
            plugin.getLogger().warning("设置 LuckPerms 前缀失败：" + t);
            return null;
        });
    }
}
