package com.bekvon.bukkit.residence.protection;

public class FlagPermissions {
    public enum FlagCombo {
        TrueOrNone
    }

    public enum FlagState {
        TRUE, FALSE, NEITHER
    }

    public boolean setFlag(String flag, FlagState state) {
        throw new UnsupportedOperationException();
    }

    public String getWorldName() {
        throw new UnsupportedOperationException();
    }

    public String listFlags() {
        throw new UnsupportedOperationException();
    }
}
