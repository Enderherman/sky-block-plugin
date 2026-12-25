package fr.maxlego08.zauctionhouse.api.economy;

import fr.maxlego08.zauctionhouse.api.item.ItemType;
import java.util.Optional;

public interface EconomyManager {
    AuctionEconomy getDefaultEconomy(ItemType type);

    Optional<AuctionEconomy> getEconomy(String name);
}
