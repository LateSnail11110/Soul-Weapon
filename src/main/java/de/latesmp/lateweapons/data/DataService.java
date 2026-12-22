package de.latesmp.lateweapons.data;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.logging.Level;

/** Profile cache; all SQL runs FIFO on one background thread. */
public final class DataService {
    public interface SqlTask<T> { T run(Database db) throws SQLException; }

    private final Plugin plugin;
    private final Database db;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "LateWeapons-DB"));
    private final Map<UUID, Profile> cache = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = new HashSet<>();
    private boolean flushScheduled;

    public DataService(Plugin plugin) throws SQLException {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        this.db = new Database(new File(plugin.getDataFolder(), "lateweapons.db"));
    }

    public <T> CompletableFuture<T> submit(SqlTask<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try { return task.run(db); }
            catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Datenbankfehler", e);
                throw new CompletionException(e);
            }
        }, executor);
    }

    public <T> void async(SqlTask<T> task, Consumer<T> onMain) {
        submit(task).thenAccept(value -> runMain(() -> onMain.accept(value)));
    }

    private void runMain(Runnable r) {
        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, r);
    }

    public Profile get(UUID uuid) { return cache.get(uuid); }

    public CompletableFuture<Profile> load(UUID uuid) {
        return submit(d -> {
            Profile p = cache.get(uuid);
            if (p == null) {
                p = d.load(uuid);
                cache.put(uuid, p);
            }
            return p;
        });
    }

    /** Applies a change to an online or offline player without blocking the server thread. */
    public void modify(UUID uuid, Consumer<Profile> change, Runnable done) {
        Profile cached = cache.get(uuid);
        if (cached != null) {
            change.accept(cached);
            saveNow(cached);
            done.run();
            return;
        }
        submit(d -> {
            if (cache.containsKey(uuid)) {
                runMain(() -> modify(uuid, change, done));
                return null;
            }
            Profile p = d.load(uuid);
            change.accept(p);
            d.save(p);
            runMain(done);
            return null;
        });
    }

    /** Debounced save: at most one flush task exists, and only while something changed. */
    public void dirty(Profile p) {
        dirty.add(p.uuid);
        if (!flushScheduled && plugin.isEnabled()) {
            flushScheduled = true;
            Bukkit.getScheduler().runTaskLater(plugin, this::flush, 100L);
        }
    }

    public void flush() {
        flushScheduled = false;
        for (UUID id : new ArrayList<>(dirty)) {
            Profile p = cache.get(id);
            if (p != null) saveNow(p);
        }
        dirty.clear();
    }

    public void saveNow(Profile p) {
        Profile snapshot = p.copy();
        dirty.remove(p.uuid);
        submit(d -> { d.save(snapshot); return null; });
    }

    public void quit(Player player) {
        Profile p = cache.get(player.getUniqueId());
        if (p != null) {
            saveNow(p);
            cache.remove(p.uuid);
        }
    }

    public void shutdown() {
        cache.values().forEach(this::saveNow);
        executor.shutdown();
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) plugin.getLogger().severe("DB-Thread hängt beim Beenden");
            db.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Datenbank konnte nicht geschlossen werden", e);
        }
    }
}
