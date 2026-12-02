package pw.mc1800.sg.common.hook;

import org.bukkit.plugin.Plugin;

import java.util.UUID;

/** 称号/前缀适配器（目前只有 LuckPerms 实现）。 */
public interface PrefixHook {

    boolean available();

    /** 把玩家在某个权重上的前缀换成 prefix（同权重旧前缀会先删掉）。prefix 为 null 时只删除。异步执行。 */
    void setPrefix(UUID uuid, int weight, String prefix);

    static PrefixHook find(Plugin plugin) {
        if (plugin.getServer().getPluginManager().getPlugin("LuckPerms") != null) {
            try {
                return LuckPermsPrefixHook.create(plugin);
            } catch (NoClassDefFoundError | IllegalStateException e) {
                plugin.getLogger().warning("LuckPerms API 不可用：" + e);
            }
        }
        plugin.getLogger().warning("没有找到 LuckPerms，军衔前缀不会写入权限系统");
        return new PrefixHook() {
            public boolean available() { return false; }
            public void setPrefix(UUID uuid, int weight, String prefix) { }
        };
    }
}
