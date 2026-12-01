package com.b919.guardsgun;

import java.util.Locale;

public enum SquadRole {
    VANGUARD("vanguard"),
    LINE("line"),
    OVERWATCH("overwatch");

    private final String name;

    SquadRole(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public static SquadRole fromString(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (SquadRole role : values()) {
            if (role.name.equals(normalized)) {
                return role;
            }
        }
        return null;
    }
}
