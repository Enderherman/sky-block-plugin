package fr.maxlego08.zauctionhouse.api.services;

import fr.maxlego08.zauctionhouse.api.economy.AuctionEconomy;
import fr.maxlego08.zauctionhouse.api.services.result.SellResult;
import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public interface AuctionSellService {
    CompletableFuture<SellResult> sellAuctionItems(Player player, BigDecimal price, long expiredAt,
            Map<Integer, ItemStack> slotItems, AuctionEconomy economy);
}
