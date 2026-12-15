package net.helixmc.core.storage;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SQLite storage for clans, members and land.
 *
 * <p>One connection, used only from one background thread, so the main server thread never waits on disk.
 * Writes are queued and applied in order. Reads (used at startup) block until the queue ahead of them is done.
 *
 * <p>Land is stored per 2x2-block cell: (world, cx, cz) where cx = floor(blockX / 2).
 */
public final class Storage implements AutoCloseable {

    public record ClanRow(String id, long health, int marketStock) {}

    public record MemberRow(UUID uuid, String name, String clanId, long joinedMs, long lastSeenMs) {}

    /** A land cell. {@code clanId} null means "no owner" (the cell is removed). */
    public record LandCell(String world, int cx, int cz, String clanId) {}

    private static final int SCHEMA_VERSION = 1;

    private final Logger log;
    private final Connection conn;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "HelixCore-db");
        t.setDaemon(true);
        return t;
    });

    private Storage(Connection conn, Logger log) {
        this.conn = conn;
        this.log = log;
    }

    /** Opens (and creates or upgrades) the database file. Throws if it cannot be opened. */
    public static Storage open(Path file, Logger log) throws SQLException {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite driver not found on the server classpath", e);
        }
        Connection c = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try {
            try (Statement st = c.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("PRAGMA foreign_keys=ON");
            }
            Storage s = new Storage(c, log);
            s.migrate();
            return s;
        } catch (SQLException | RuntimeException e) {
            // Do not leave the file locked if we refuse to use it.
            try {
                c.close();
            } catch (SQLException ignored) {
                // the original error is the one that matters
            }
            throw e;
        }
    }

    private void migrate() throws SQLException {
        int version;
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("PRAGMA user_version")) {
            version = rs.next() ? rs.getInt(1) : 0;
        }
        if (version > SCHEMA_VERSION) {
            throw new SQLException("Database is from a newer HelixCore (schema " + version
                    + ", this build knows " + SCHEMA_VERSION + "). Refusing to open it.");
        }
        if (version < 1) {
            try (Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE clans (
                            id           TEXT PRIMARY KEY,
                            health       INTEGER NOT NULL DEFAULT 0,
                            market_stock INTEGER NOT NULL DEFAULT 0
                        )""");
                st.execute("""
                        CREATE TABLE members (
                            uuid         TEXT PRIMARY KEY,
                            name         TEXT NOT NULL,
                            clan_id      TEXT NOT NULL REFERENCES clans(id),
                            joined_ms    INTEGER NOT NULL,
                            last_seen_ms INTEGER NOT NULL
                        )""");
                st.execute("CREATE INDEX members_clan ON members(clan_id)");
                st.execute("""
                        CREATE TABLE land (
                            world   TEXT NOT NULL,
                            cx      INTEGER NOT NULL,
                            cz      INTEGER NOT NULL,
                            clan_id TEXT NOT NULL REFERENCES clans(id),
                            PRIMARY KEY (world, cx, cz)
                        ) WITHOUT ROWID""");
                st.execute("""
                        CREATE TABLE meta (
                            key   TEXT PRIMARY KEY,
                            value TEXT NOT NULL
                        )""");
                st.execute("PRAGMA user_version=" + SCHEMA_VERSION);
            }
        }
    }

    // ---------- reads (block until done; use at startup, not every tick) ----------

    public List<ClanRow> loadClans() {
        return call(() -> {
            List<ClanRow> out = new ArrayList<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT id, health, market_stock FROM clans ORDER BY id")) {
                while (rs.next()) out.add(new ClanRow(rs.getString(1), rs.getLong(2), rs.getInt(3)));
            }
            return out;
        });
    }

    public List<MemberRow> loadMembers() {
        return call(() -> {
            List<MemberRow> out = new ArrayList<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT uuid, name, clan_id, joined_ms, last_seen_ms FROM members")) {
                while (rs.next()) {
                    out.add(new MemberRow(UUID.fromString(rs.getString(1)), rs.getString(2),
                            rs.getString(3), rs.getLong(4), rs.getLong(5)));
                }
            }
            return out;
        });
    }

    /** Streams every land cell to {@code consumer} (called on the database thread). */
    public void forEachLand(Consumer<LandCell> consumer) {
        call(() -> {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT world, cx, cz, clan_id FROM land")) {
                while (rs.next()) consumer.accept(new LandCell(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getString(4)));
            }
            return null;
        });
    }

    public String getMeta(String key) {
        return call(() -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT value FROM meta WHERE key=?")) {
                ps.setString(1, key);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        });
    }

    // ---------- writes (queued, applied in order, never block the caller) ----------

    /** Makes sure each clan has a row. Existing rows (health, stock) are left alone. */
    public void ensureClans(Collection<String> ids) {
        List<String> copy = List.copyOf(ids);
        write("ensureClans", () -> {
            try (PreparedStatement ps = conn.prepareStatement("INSERT OR IGNORE INTO clans(id) VALUES (?)")) {
                for (String id : copy) {
                    ps.setString(1, id);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    public void setHealth(String clanId, long health) {
        write("setHealth", () -> update("UPDATE clans SET health=? WHERE id=?", ps -> {
            ps.setLong(1, health);
            ps.setString(2, clanId);
        }));
    }

    public void setMarketStock(String clanId, int stock) {
        write("setMarketStock", () -> update("UPDATE clans SET market_stock=? WHERE id=?", ps -> {
            ps.setInt(1, stock);
            ps.setString(2, clanId);
        }));
    }

    /** Adds a member to a clan. If they already exist, only name and last-seen are refreshed (clan never changes here). */
    public void addMember(UUID uuid, String name, String clanId, long nowMs) {
        write("addMember", () -> update("""
                INSERT INTO members(uuid, name, clan_id, joined_ms, last_seen_ms) VALUES (?,?,?,?,?)
                ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, last_seen_ms=excluded.last_seen_ms""", ps -> {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, clanId);
            ps.setLong(4, nowMs);
            ps.setLong(5, nowMs);
        }));
    }

    public void touchMember(UUID uuid, String name, long nowMs) {
        write("touchMember", () -> update("UPDATE members SET name=?, last_seen_ms=? WHERE uuid=?", ps -> {
            ps.setString(1, name);
            ps.setLong(2, nowMs);
            ps.setString(3, uuid.toString());
        }));
    }

    /** Applies many land changes in one transaction. A cell with clanId null is deleted. */
    public void setLand(Collection<LandCell> cells) {
        List<LandCell> copy = List.copyOf(cells);
        write("setLand", () -> {
            boolean auto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement put = conn.prepareStatement(
                         "INSERT INTO land(world, cx, cz, clan_id) VALUES (?,?,?,?) "
                                 + "ON CONFLICT(world, cx, cz) DO UPDATE SET clan_id=excluded.clan_id");
                 PreparedStatement del = conn.prepareStatement("DELETE FROM land WHERE world=? AND cx=? AND cz=?")) {
                for (LandCell c : copy) {
                    if (c.clanId() == null) {
                        del.setString(1, c.world());
                        del.setInt(2, c.cx());
                        del.setInt(3, c.cz());
                        del.addBatch();
                    } else {
                        put.setString(1, c.world());
                        put.setInt(2, c.cx());
                        put.setInt(3, c.cz());
                        put.setString(4, c.clanId());
                        put.addBatch();
                    }
                }
                put.executeBatch();
                del.executeBatch();
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(auto);
            }
        });
    }

    public void setMeta(String key, String value) {
        write("setMeta", () -> update("INSERT INTO meta(key, value) VALUES (?,?) "
                + "ON CONFLICT(key) DO UPDATE SET value=excluded.value", ps -> {
            ps.setString(1, key);
            ps.setString(2, value);
        }));
    }

    /** Blocks until every write queued so far has been applied. */
    public void flush() {
        call(() -> null);
    }

    @Override
    public void close() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(15, TimeUnit.SECONDS)) {
                log.warning("Database writes did not finish within 15 seconds; some may be lost");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            conn.close();
        } catch (SQLException e) {
            log.log(Level.WARNING, "Closing the database failed", e);
        }
    }

    // ---------- plumbing ----------

    private interface SqlTask {
        void run() throws SQLException;
    }

    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private void update(String sql, Binder binder) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            ps.executeUpdate();
        }
    }

    private void write(String what, SqlTask task) {
        worker.execute(() -> {
            try {
                task.run();
            } catch (SQLException e) {
                log.log(Level.SEVERE, "Database write failed (" + what + ")", e);
            }
        });
    }

    private <T> T call(Callable<T> task) {
        try {
            return worker.submit(task).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the database", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Database read failed: " + e.getCause().getMessage(), e.getCause());
        }
    }
}
