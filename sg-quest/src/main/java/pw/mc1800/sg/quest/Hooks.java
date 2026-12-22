package pw.mc1800.sg.quest;

import me.clip.placeholderapi.PlaceholderAPI;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/** 只有对应插件存在时才会被调用，避免 NoClassDefFoundError。 */
final class VaultHook {
    private VaultHook() {
    }

    private static Economy eco() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return null;
        }
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        return rsp == null ? null : rsp.getProvider();
    }

    static boolean deposit(OfflinePlayer p, long amount) {
        Economy e = eco();
        return e != null && e.depositPlayer(p, amount).transactionSuccess();
    }
}

final class PapiHook {
    private PapiHook() {
    }

    static String set(Player p, String s) {
        return PlaceholderAPI.setPlaceholders(p, s);
    }
}
