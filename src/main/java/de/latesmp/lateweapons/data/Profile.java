package de.latesmp.lateweapons.data;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** In-memory player state. Only mutated on the server thread (or on the DB thread while not cached). */
public final class Profile {
    public final UUID uuid;
    public String name = "?";
    public int level = 1;
    public long xp, points, mobKills, pvpKills, deaths, abilityUses, crafted;
    public String challengeDay = "";
    public final Map<String, Integer> challenges = new HashMap<>();
    /** victim UUID -> epoch millis of the last rewarded PvP kill (anti farming). */
    public final Map<String, Long> pvpRewards = new HashMap<>();
    /** weapon id -> owned weapon (at most one per type). */
    public final Map<String, OwnedWeapon> weapons = new LinkedHashMap<>();

    public Profile(UUID uuid) { this.uuid = uuid; }

    public static final class OwnedWeapon {
        public UUID instance = UUID.randomUUID();
        public int level = 1;
        public long xp, kills, uses;
        public boolean awakened;

        public OwnedWeapon copy() {
            OwnedWeapon w = new OwnedWeapon();
            w.instance = instance; w.level = level; w.xp = xp;
            w.kills = kills; w.uses = uses; w.awakened = awakened;
            return w;
        }
    }

    public Profile copy() {
        Profile p = new Profile(uuid);
        p.name = name; p.level = level; p.xp = xp; p.points = points;
        p.mobKills = mobKills; p.pvpKills = pvpKills; p.deaths = deaths;
        p.abilityUses = abilityUses; p.crafted = crafted; p.challengeDay = challengeDay;
        p.challenges.putAll(challenges);
        p.pvpRewards.putAll(pvpRewards);
        weapons.forEach((k, v) -> p.weapons.put(k, v.copy()));
        return p;
    }
}
