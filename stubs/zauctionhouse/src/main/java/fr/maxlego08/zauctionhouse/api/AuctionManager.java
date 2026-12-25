package fr.maxlego08.zauctionhouse.api;

import fr.maxlego08.zauctionhouse.api.services.AuctionSellService;

public interface AuctionManager {
    AuctionSellService getSellService();
}
