package com.bekvon.bukkit.residence.protection;

import com.bekvon.bukkit.residence.containers.Flags;
import java.util.Map;
import java.util.UUID;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class ResidencePermissions extends FlagPermissions {
    public Map<String, Boolean> getFlags() {
        throw new UnsupportedOperationException();
    }

    public boolean has(Flags flag, FlagCombo combo) {
        throw new UnsupportedOperationException();
    }

    public boolean playerHas(Player player, Flags flag, FlagCombo combo) {
        throw new UnsupportedOperationException();
    }

    public boolean playerHas(Player player, Flags flag, boolean def) {
        throw new UnsupportedOperationException();
    }

    public boolean removeAllPlayerFlags(CommandSender sender, UUID player, boolean resadmin) {
        throw new UnsupportedOperationException();
    }

    public boolean setFlag(CommandSender sender, String flag, FlagState state, boolean resadmin, boolean show) {
        throw new UnsupportedOperationException();
    }

    public boolean setFlagGroupOnPlayer(CommandSender sender, UUID player, String group, String state, boolean resadmin) {
        throw new UnsupportedOperationException();
    }

    public boolean setOwner(UUID owner, boolean resetFlags) {
        throw new UnsupportedOperationException();
    }

    public String getOwner() {
        throw new UnsupportedOperationException();
    }
}
