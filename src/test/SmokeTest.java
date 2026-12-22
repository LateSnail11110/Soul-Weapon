import de.latesmp.lateweapons.data.Database;
import de.latesmp.lateweapons.data.Profile;
import de.latesmp.lateweapons.soul.Progression;
import java.io.File;
import java.util.UUID;

/** Standalone check for database and level math: java -ea -cp LateWeapons.jar:sqlite-jdbc.jar SmokeTest.java */
public class SmokeTest {
    public static void main(String[] args) throws Exception {
        File file = File.createTempFile("lwtest", ".db");
        UUID id = UUID.randomUUID();
        try (Database db = new Database(file)) {
            Profile p = db.load(id);
            check(p.level == 1 && p.weapons.isEmpty(), "new profile");
            p.name = "Test"; p.level = 7; p.xp = 42; p.points = 99; p.deaths = 3;
            p.challenges.put("hunter", 12);
            p.pvpRewards.put(UUID.randomUUID().toString(), 123L);
            Profile.OwnedWeapon w = new Profile.OwnedWeapon();
            w.level = 10; w.awakened = true; w.kills = 5;
            p.weapons.put("frostbite", w);
            db.save(p);
            db.save(p);
            Profile.OwnedWeapon copy = p.copy().weapons.get("frostbite");
            check(copy != w && copy.instance.equals(w.instance), "snapshot");
            db.putAltar(new Database.Altar("world", 1, 2, 3, id));
        }
        try (Database db = new Database(file)) {
            Profile p = db.load(id);
            Profile.OwnedWeapon w = p.weapons.get("frostbite");
            check(p.level == 7 && p.xp == 42 && p.points == 99 && p.deaths == 3, "stats persisted");
            check(p.challenges.get("hunter") == 12 && p.pvpRewards.size() == 1, "maps persisted");
            check(w.level == 10 && w.awakened && w.kills == 5 && p.weapons.size() == 1, "weapon persisted");
            check(db.top(10).get(0).name().equals("Test"), "leaderboard");
            check(db.altars().size() == 1, "altar saved");
            db.removeAltar(db.altars().get(0));
            check(db.altars().isEmpty(), "altar removed");
        }
        var r = Progression.add(1, 0, 100, 100, 100, 1.35);
        check(r.level() == 2 && r.xp() == 0 && r.gained() == 1, "one level");
        r = Progression.add(1, 0, Long.MAX_VALUE / 2, 100, 100, 1.35);
        check(r.level() == 100 && r.xp() == 0, "level cap");
        file.delete();
        System.out.println("ALLE TESTS OK");
    }
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok  " + what);
    }
}
