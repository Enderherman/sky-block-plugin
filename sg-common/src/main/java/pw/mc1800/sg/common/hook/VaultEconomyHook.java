package pw.mc1800.sg.common.hook;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

/** 只有确认 Vault 类存在后才会加载这个类。 */
final class VaultEconomyHook implements EconomyHook {

    private final Plugin plugin;
    private Economy economy;

    private VaultEconomyHook(Plugin plugin) {
        this.plugin = plugin;
    }

    static EconomyHook create(Plugin plugin) {
        VaultEconomyHook hook = new VaultEconomyHook(plugin);
        hook.lookup();
        return hook;
    }

    /** 经济插件可能比本插件晚注册服务，所以每次用时都确认一下。 */
    private Economy eco() {
        if (economy == null) {
            lookup();
        }
        return economy;
    }

    private void lookup() {
        RegisteredServiceProvider<Economy> rsp = plugin.getServer().getServicesManager().getRegistration(Economy.class);
        economy = rsp == null ? null : rsp.getProvider();
    }

    @Override
    public boolean available() {
        return eco() != null;
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        Economy e = eco();
        return e != null && e.has(player, amount);
    }

    @Override
    public boolean withdraw(OfflinePlayer player, double amount) {
        Economy e = eco();
        if (e == null || amount < 0) {
            return false;
        }
        EconomyResponse r = e.withdrawPlayer(player, amount);
        return r != null && r.transactionSuccess();
    }

    @Override
    public boolean deposit(OfflinePlayer player, double amount) {
        Economy e = eco();
        if (e == null || amount < 0) {
            return false;
        }
        EconomyResponse r = e.depositPlayer(player, amount);
        return r != null && r.transactionSuccess();
    }

    @Override
    public double balance(OfflinePlayer player) {
        Economy e = eco();
        return e == null ? 0 : e.getBalance(player);
    }

    @Override
    public String format(double amount) {
        Economy e = eco();
        return e == null ? String.format("%.2f", amount) : e.format(amount);
    }
}
