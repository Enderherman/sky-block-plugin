package pw.mc1800.sg.pve;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/** 单独放，Vault 没装时不加载。 */
final class VaultHook {
    private final Economy eco;

    private VaultHook(Economy eco) {
        this.eco = eco;
    }

    static VaultHook create() {
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        return rsp == null ? null : new VaultHook(rsp.getProvider());
    }

    boolean deposit(Player p, double amount) {
        return eco.depositPlayer(p, amount).transactionSuccess();
    }
}
