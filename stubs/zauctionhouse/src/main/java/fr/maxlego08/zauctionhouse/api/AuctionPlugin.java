package fr.maxlego08.zauctionhouse.api;

import fr.maxlego08.zauctionhouse.api.configuration.Configuration;
import fr.maxlego08.zauctionhouse.api.economy.EconomyManager;
import org.bukkit.plugin.Plugin;

public interface AuctionPlugin extends Plugin {
    AuctionManager getAuctionManager();

    Configuration getConfiguration();

    EconomyManager getEconomyManager();
}
