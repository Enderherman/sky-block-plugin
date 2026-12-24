package com.bekvon.bukkit.residence;

import java.util.UUID;
import com.bekvon.bukkit.residence.protection.PlayerManager;
import com.bekvon.bukkit.residence.protection.ResidenceManager;
import com.bekvon.bukkit.residence.selection.SelectionManager;
import org.bukkit.plugin.java.JavaPlugin;

public class Residence extends JavaPlugin {
    public static Residence getInstance() {
        throw new UnsupportedOperationException();
    }

    public PlayerManager getPlayerManager() {
        throw new UnsupportedOperationException();
    }

    public ResidenceManager getResidenceManager() {
        throw new UnsupportedOperationException();
    }

    public SelectionManager getSelectionManager() {
        throw new UnsupportedOperationException();
    }

    public String getServerLandName() {
        throw new UnsupportedOperationException();
    }

    public UUID getServerUUID() {
        throw new UnsupportedOperationException();
    }
}
