package pw.mc1800.sg.abyss;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/** 单独一个类，没装 Vault 时不会被加载。 */
final class VaultHook {

    private VaultHook() {
    }

    static boolean deposit(Player p, double amount) {
        RegisteredServiceProvider<Economy> r = Bukkit.getServicesManager().getRegistration(Economy.class);
        return r != null && r.getProvider().depositPlayer(p, amount).transactionSuccess();
    }
}
