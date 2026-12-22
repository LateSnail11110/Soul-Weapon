package de.latesmp.lateweapons.soul;

/** Pure level math, free of server classes. */
public final class Progression {
    private Progression() {}

    /** XP needed to get from {@code level} to the next level. */
    public static long required(int level, double base, double exponent) {
        return Math.max(1, Math.round(base * Math.pow(level, exponent)));
    }

    public record Result(int level, long xp, int gained) {}

    public static Result add(int level, long xp, long amount, int max, double base, double exponent) {
        int gained = 0;
        if (level >= max) return new Result(level, 0, 0);
        xp += Math.max(0, amount);
        while (level < max && xp >= required(level, base, exponent)) {
            xp -= required(level, base, exponent);
            level++;
            gained++;
        }
        return new Result(level, level >= max ? 0 : xp, gained);
    }
}
