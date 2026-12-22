package de.latesmp.lateweapons.data;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.stream.Collectors;

/** Plain JDBC access. Every call must run on the single database thread. */
public final class Database implements AutoCloseable {
    public record TopEntry(String name, int level, long xp) {}
    public record Altar(String world, int x, int y, int z, UUID owner) {}

    private final Connection con;

    public Database(File file) throws SQLException {
        try { Class.forName("org.sqlite.JDBC"); }
        catch (ClassNotFoundException e) { throw new SQLException("SQLite-Treiber fehlt", e); }
        con = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement s = con.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("CREATE TABLE IF NOT EXISTS players(uuid TEXT PRIMARY KEY, name TEXT, level INTEGER, xp INTEGER,"
                    + " points INTEGER, mob_kills INTEGER, pvp_kills INTEGER, deaths INTEGER, ability_uses INTEGER,"
                    + " crafted INTEGER, challenge_day TEXT, challenges TEXT, pvp_rewards TEXT)");
            s.execute("CREATE TABLE IF NOT EXISTS weapons(uuid TEXT, weapon TEXT, instance TEXT, level INTEGER,"
                    + " xp INTEGER, awakened INTEGER, kills INTEGER, uses INTEGER, PRIMARY KEY(uuid, weapon))");
            s.execute("CREATE TABLE IF NOT EXISTS altars(world TEXT, x INTEGER, y INTEGER, z INTEGER, owner TEXT,"
                    + " PRIMARY KEY(world, x, y, z))");
        }
    }

    public Profile load(UUID uuid) throws SQLException {
        Profile p = new Profile(uuid);
        try (PreparedStatement s = con.prepareStatement("SELECT * FROM players WHERE uuid=?")) {
            s.setString(1, uuid.toString());
            try (ResultSet r = s.executeQuery()) {
                if (r.next()) {
                    p.name = r.getString("name");
                    p.level = r.getInt("level");
                    p.xp = r.getLong("xp");
                    p.points = r.getLong("points");
                    p.mobKills = r.getLong("mob_kills");
                    p.pvpKills = r.getLong("pvp_kills");
                    p.deaths = r.getLong("deaths");
                    p.abilityUses = r.getLong("ability_uses");
                    p.crafted = r.getLong("crafted");
                    p.challengeDay = r.getString("challenge_day");
                    decode(r.getString("challenges")).forEach((k, v) -> p.challenges.put(k, v.intValue()));
                    p.pvpRewards.putAll(decode(r.getString("pvp_rewards")));
                }
            }
        }
        try (PreparedStatement s = con.prepareStatement("SELECT * FROM weapons WHERE uuid=?")) {
            s.setString(1, uuid.toString());
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    Profile.OwnedWeapon w = new Profile.OwnedWeapon();
                    w.instance = UUID.fromString(r.getString("instance"));
                    w.level = r.getInt("level");
                    w.xp = r.getLong("xp");
                    w.awakened = r.getInt("awakened") == 1;
                    w.kills = r.getLong("kills");
                    w.uses = r.getLong("uses");
                    p.weapons.put(r.getString("weapon"), w);
                }
            }
        }
        return p;
    }

    public void save(Profile p) throws SQLException {
        con.setAutoCommit(false);
        try {
            try (PreparedStatement s = con.prepareStatement("REPLACE INTO players VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                Object[] v = {p.uuid.toString(), p.name, p.level, p.xp, p.points, p.mobKills, p.pvpKills, p.deaths,
                        p.abilityUses, p.crafted, p.challengeDay, encode(p.challenges), encode(p.pvpRewards)};
                for (int i = 0; i < v.length; i++) s.setObject(i + 1, v[i]);
                s.executeUpdate();
            }
            try (PreparedStatement s = con.prepareStatement("REPLACE INTO weapons VALUES(?,?,?,?,?,?,?,?)")) {
                for (var e : p.weapons.entrySet()) {
                    Profile.OwnedWeapon w = e.getValue();
                    Object[] v = {p.uuid.toString(), e.getKey(), w.instance.toString(), w.level, w.xp,
                            w.awakened ? 1 : 0, w.kills, w.uses};
                    for (int i = 0; i < v.length; i++) s.setObject(i + 1, v[i]);
                    s.executeUpdate();
                }
            }
            con.commit();
        } catch (SQLException e) {
            con.rollback();
            throw e;
        } finally {
            con.setAutoCommit(true);
        }
    }

    public List<TopEntry> top(int limit) throws SQLException {
        List<TopEntry> list = new ArrayList<>();
        try (PreparedStatement s = con.prepareStatement(
                "SELECT name, level, xp FROM players ORDER BY level DESC, xp DESC LIMIT ?")) {
            s.setInt(1, limit);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) list.add(new TopEntry(r.getString(1), r.getInt(2), r.getLong(3)));
            }
        }
        return list;
    }

    public List<Altar> altars() throws SQLException {
        List<Altar> list = new ArrayList<>();
        try (Statement s = con.createStatement(); ResultSet r = s.executeQuery("SELECT * FROM altars")) {
            while (r.next()) list.add(new Altar(r.getString(1), r.getInt(2), r.getInt(3), r.getInt(4),
                    UUID.fromString(r.getString(5))));
        }
        return list;
    }

    public void putAltar(Altar a) throws SQLException {
        try (PreparedStatement s = con.prepareStatement("REPLACE INTO altars VALUES(?,?,?,?,?)")) {
            s.setString(1, a.world()); s.setInt(2, a.x()); s.setInt(3, a.y()); s.setInt(4, a.z());
            s.setString(5, a.owner().toString());
            s.executeUpdate();
        }
    }

    public void removeAltar(Altar a) throws SQLException {
        try (PreparedStatement s = con.prepareStatement("DELETE FROM altars WHERE world=? AND x=? AND y=? AND z=?")) {
            s.setString(1, a.world()); s.setInt(2, a.x()); s.setInt(3, a.y()); s.setInt(4, a.z());
            s.executeUpdate();
        }
    }

    private static String encode(Map<String, ? extends Number> map) {
        return map.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(";"));
    }

    private static Map<String, Long> decode(String text) {
        Map<String, Long> map = new HashMap<>();
        if (text == null || text.isEmpty()) return map;
        for (String part : text.split(";")) {
            int i = part.indexOf('=');
            if (i > 0) map.put(part.substring(0, i), Long.parseLong(part.substring(i + 1)));
        }
        return map;
    }

    @Override public void close() throws SQLException { con.close(); }
}
