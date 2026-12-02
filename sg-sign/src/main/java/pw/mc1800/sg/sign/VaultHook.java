package pw.mc1800.sg.sign;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/** 只有装了 Vault 才会加载这个类，避免没装 Vault 时其它类报 NoClassDefFoundError。 */
final class VaultHook {

    private VaultHook() {
    }

    static boolean present() {
        return Bukkit.getPluginManager().isPluginEnabled("Vault") && provider() != null;
    }

    private static Economy provider() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        return rsp == null ? null : rsp.getProvider();
    }

    static boolean deposit(Player p, int amount) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return false;
        }
        Economy eco = provider();
        return eco != null && eco.depositPlayer(p, amount).transactionSuccess();
    }
}
