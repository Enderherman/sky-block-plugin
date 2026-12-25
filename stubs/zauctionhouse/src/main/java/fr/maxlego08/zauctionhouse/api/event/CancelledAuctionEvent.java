package fr.maxlego08.zauctionhouse.api.event;

import org.bukkit.event.Cancellable;

public class CancelledAuctionEvent extends AuctionEvent implements Cancellable {
    @Override
    public boolean isCancelled() {
        throw new UnsupportedOperationException();
    }

    @Override
    public void setCancelled(boolean cancelled) {
        throw new UnsupportedOperationException();
    }
}
