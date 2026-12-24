package com.bekvon.bukkit.residence.event;

import com.bekvon.bukkit.residence.protection.ClaimedResidence;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class ResidenceDeleteEvent extends Event {
    public ClaimedResidence getResidence() {
        throw new UnsupportedOperationException();
    }

    public HandlerList getHandlers() {
        throw new UnsupportedOperationException();
    }

    public static HandlerList getHandlerList() {
        throw new UnsupportedOperationException();
    }
}
