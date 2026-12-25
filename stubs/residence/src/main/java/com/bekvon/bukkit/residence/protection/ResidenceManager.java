package com.bekvon.bukkit.residence.protection;

import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public class ResidenceManager {
    public String checkAreaCollision(CuboidArea area, ClaimedResidence self) {
        throw new UnsupportedOperationException();
    }

    public ClaimedResidence getByLoc(Location loc) {
        throw new UnsupportedOperationException();
    }

    public ClaimedResidence getByName(String name) {
        throw new UnsupportedOperationException();
    }

    public Map<String, ClaimedResidence> getResidences() {
        throw new UnsupportedOperationException();
    }

    public void giveResidence(Player sender, String target, String residence, boolean resadmin) {
        throw new UnsupportedOperationException();
    }

    public void removeResidence(Player player, ClaimedResidence residence, boolean resadmin) {
        throw new UnsupportedOperationException();
    }

    public boolean addResidence(String name, String owner, Location loc1, Location loc2) {
        throw new UnsupportedOperationException();
    }
}
