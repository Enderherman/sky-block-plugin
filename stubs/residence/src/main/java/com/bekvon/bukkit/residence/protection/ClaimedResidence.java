package com.bekvon.bukkit.residence.protection;

import com.bekvon.bukkit.residence.containers.ResidencePlayer;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class ClaimedResidence {
    public Vector PitchYaw;
    public Vector tpLoc;

    public boolean containsLoc(Location loc) {
        throw new UnsupportedOperationException();
    }

    public String getEnterMessage() {
        throw new UnsupportedOperationException();
    }

    public String getLeaveMessage() {
        throw new UnsupportedOperationException();
    }

    public CuboidArea getMainArea() {
        throw new UnsupportedOperationException();
    }

    public String getOwner() {
        throw new UnsupportedOperationException();
    }

    public ClaimedResidence getParent() {
        throw new UnsupportedOperationException();
    }

    public ResidencePermissions getPermissions() {
        throw new UnsupportedOperationException();
    }

    public ArrayList<Player> getPlayersInResidence() {
        throw new UnsupportedOperationException();
    }

    public String getResidenceName() {
        throw new UnsupportedOperationException();
    }

    public ClaimedResidence getTopParent() {
        throw new UnsupportedOperationException();
    }

    public Set<ResidencePlayer> getTrustedPlayers() {
        throw new UnsupportedOperationException();
    }

    public UUID getUniqueId() {
        throw new UnsupportedOperationException();
    }

    public String getWorldName() {
        throw new UnsupportedOperationException();
    }

    public boolean isOwner(UUID id) {
        throw new UnsupportedOperationException();
    }

    public boolean isServerLand() {
        throw new UnsupportedOperationException();
    }

    public boolean isTrusted(UUID id) {
        throw new UnsupportedOperationException();
    }

    public boolean isTrusted(Player player) {
        throw new UnsupportedOperationException();
    }

    public boolean kickFromResidence(Player player) {
        throw new UnsupportedOperationException();
    }

    public void setEnterLeaveMessage(CommandSender sender, String message, boolean enter, boolean resadmin) {
        throw new UnsupportedOperationException();
    }

    public CuboidArea[] getAreaArray() {
        throw new UnsupportedOperationException();
    }
}
