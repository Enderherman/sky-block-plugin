package fr.maxlego08.zauctionhouse.api.item.items;

import fr.maxlego08.zauctionhouse.api.item.Item;
import java.util.List;
import org.bukkit.inventory.ItemStack;

public interface AuctionItem extends Item {
    List<ItemStack> getItemStacks();
}
