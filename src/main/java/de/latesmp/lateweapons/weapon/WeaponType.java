package de.latesmp.lateweapons.weapon;

import java.util.Locale;

public enum WeaponType {
    INFERNO_BLADE, FROSTBITE, THUNDERSTRIKE, VOID_REAPER, SHADOWFANG,
    SOUL_EATER, DRAGON_SLAYER, CRYSTAL_EDGE, WINDPIERCER, KINGS_AUTHORITY;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static WeaponType of(String text) {
        if (text == null) return null;
        for (WeaponType t : values()) if (t.name().equalsIgnoreCase(text)) return t;
        return null;
    }
}
