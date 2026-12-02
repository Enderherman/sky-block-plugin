package pw.mc1800.sg.common.hook;

import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

/**
 * 经济适配器：只用 Vault 的 Economy 接口（VaultUnlocked 兼容这个接口），背后是 OpenEco 还是别的都不关心。
 * 以后换经济插件只改这里。必须在主线程调用。
 */
public interface EconomyHook {

    boolean available();

    boolean has(OfflinePlayer player, double amount);

    /** @return 扣款成功返回 true */
    boolean withdraw(OfflinePlayer player, double amount);

    /** @return 入账成功返回 true */
    boolean deposit(OfflinePlayer player, double amount);

    double balance(OfflinePlayer player);

    String format(double amount);

    /** 找不到 Vault 或经济插件时返回一个「不可用」的实现，不抛异常。 */
    static EconomyHook find(Plugin plugin) {
        try {
            Class.forName("net.milkbowl.vault.economy.Economy");
            EconomyHook hook = VaultEconomyHook.create(plugin);
            if (hook != null) {
                return hook;
            }
        } catch (ClassNotFoundException | NoClassDefFoundError ignored) {
            // 没装 Vault
        }
        plugin.getLogger().warning("没有找到 Vault 经济服务（需要 VaultUnlocked/Vault + 经济插件），涉及金币的功能不可用");
        return new EconomyHook() {
            public boolean available() { return false; }
            public boolean has(OfflinePlayer p, double a) { return false; }
            public boolean withdraw(OfflinePlayer p, double a) { return false; }
            public boolean deposit(OfflinePlayer p, double a) { return false; }
            public double balance(OfflinePlayer p) { return 0; }
            public String format(double a) { return String.format("%.2f", a); }
        };
    }
}
