package io.github.itskorvael.exilebounty.storage;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thin SQLite wrapper. Services keep their state in memory and read it all
 * once at startup; every later change is written behind on a single worker
 * thread so the server thread never waits on disk.
 */
public final class Storage implements AutoCloseable {

    @FunctionalInterface
    public interface Mapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private final Connection connection;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ExileBounty-storage");
        thread.setDaemon(true);
        return thread;
    });
    private final Logger logger;

    public Storage(String jdbcUrl, Logger logger) throws SQLException {
        this.logger = logger;
        this.connection = DriverManager.getConnection(jdbcUrl);
    }

    public void initialize() throws SQLException {
        synchronized (connection) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                statement.execute("PRAGMA synchronous=NORMAL");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS bounties (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            target TEXT NOT NULL,
                            mode TEXT NOT NULL,
                            status TEXT NOT NULL,
                            created_at INTEGER NOT NULL,
                            expires_at INTEGER NOT NULL,
                            claimed_by TEXT,
                            claimed_at INTEGER)""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS contributions (
                            bounty_id INTEGER NOT NULL,
                            funder TEXT NOT NULL,
                            amount REAL NOT NULL,
                            PRIMARY KEY (bounty_id, funder))""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS exiles (
                            player TEXT PRIMARY KEY,
                            since INTEGER NOT NULL,
                            exiled_by TEXT,
                            reason TEXT NOT NULL,
                            release_at INTEGER NOT NULL)""");
                addColumnIfMissing(statement, "exiles", "sentence_left_ms", "INTEGER");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS immunity (
                            player TEXT PRIMARY KEY,
                            until INTEGER NOT NULL)""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS pair_claims (
                            killer TEXT NOT NULL,
                            target TEXT NOT NULL,
                            ts INTEGER NOT NULL,
                            PRIMARY KEY (killer, target))""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS claim_log (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            ts INTEGER NOT NULL,
                            hunter TEXT NOT NULL,
                            target TEXT NOT NULL,
                            bounty_id INTEGER NOT NULL,
                            outcome TEXT NOT NULL,
                            detail TEXT NOT NULL DEFAULT '')""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS player_ips (
                            player TEXT PRIMARY KEY,
                            ip_hash TEXT NOT NULL,
                            seen_at INTEGER NOT NULL)""");
                addColumnIfMissing(statement, "contributions", "anonymous", "INTEGER NOT NULL DEFAULT 0");
                migrateCredits(statement);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS credits (
                            player TEXT NOT NULL,
                            currency TEXT NOT NULL,
                            amount REAL NOT NULL,
                            PRIMARY KEY (player, currency))""");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS gates (
                            name TEXT PRIMARY KEY,
                            type TEXT NOT NULL,
                            world TEXT NOT NULL,
                            min_x INTEGER NOT NULL, min_y INTEGER NOT NULL, min_z INTEGER NOT NULL,
                            max_x INTEGER NOT NULL, max_y INTEGER NOT NULL, max_z INTEGER NOT NULL,
                            axis TEXT NOT NULL,
                            dest_world TEXT,
                            dest_x REAL, dest_y REAL, dest_z REAL,
                            dest_yaw REAL, dest_pitch REAL,
                            link TEXT)""");
                migrateGatesLink(statement);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS kv (
                            key TEXT PRIMARY KEY,
                            value TEXT NOT NULL)""");
                addColumnIfMissing(statement, "bounties", "currency", "TEXT NOT NULL DEFAULT ''");
                addColumnIfMissing(statement, "bounties", "sentence_ms", "INTEGER NOT NULL DEFAULT 0");
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS audit (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            ts INTEGER NOT NULL,
                            action TEXT NOT NULL,
                            actor TEXT,
                            details TEXT)""");
            }
        }
    }

    private static void addColumnIfMissing(Statement statement, String table, String column, String definition)
            throws SQLException {
        try (ResultSet columns = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (columns.next()) {
                if (column.equals(columns.getString("name"))) {
                    return;
                }
            }
        }
        statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }

    /** Credits used to be one amount per player; they are now one per player and currency. */
    private static void migrateCredits(Statement statement) throws SQLException {
        boolean exists = false;
        boolean hasCurrency = false;
        try (ResultSet columns = statement.executeQuery("PRAGMA table_info(credits)")) {
            while (columns.next()) {
                exists = true;
                if ("currency".equals(columns.getString("name"))) {
                    hasCurrency = true;
                }
            }
        }
        if (exists && !hasCurrency) {
            statement.execute("ALTER TABLE credits RENAME TO credits_old");
            statement.execute("""
                    CREATE TABLE credits (
                        player TEXT NOT NULL,
                        currency TEXT NOT NULL,
                        amount REAL NOT NULL,
                        PRIMARY KEY (player, currency))""");
            statement.execute("INSERT INTO credits(player, currency, amount) SELECT player, '', amount FROM credits_old");
            statement.execute("DROP TABLE credits_old");
        }
    }

    /** Databases created before gates could be linked don't have the {@code link} column. */
    private static void migrateGatesLink(Statement statement) throws SQLException {
        boolean hasLink = false;
        try (ResultSet columns = statement.executeQuery("PRAGMA table_info(gates)")) {
            while (columns.next()) {
                if ("link".equals(columns.getString("name"))) {
                    hasLink = true;
                }
            }
        }
        if (!hasLink) {
            statement.execute("ALTER TABLE gates ADD COLUMN link TEXT");
        }
    }

    /** Runs a query on the calling thread and maps every row. */
    public <T> List<T> query(String sql, Mapper<T> mapper, Object... args) {
        synchronized (connection) {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, args);
                try (ResultSet rs = statement.executeQuery()) {
                    List<T> rows = new ArrayList<>();
                    while (rs.next()) {
                        rows.add(mapper.map(rs));
                    }
                    return rows;
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Query failed: " + sql, e);
                return List.of();
            }
        }
    }

    public Optional<String> getValue(String key) {
        return query("SELECT value FROM kv WHERE key = ?", rs -> rs.getString(1), key).stream().findFirst();
    }

    public void setValue(String key, String value) {
        update("INSERT INTO kv(key, value) VALUES(?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                key, value);
    }

    /** Queues a write on the storage thread. */
    public void update(String sql, Object... args) {
        try {
            writer.execute(() -> {
                synchronized (connection) {
                    try (PreparedStatement statement = connection.prepareStatement(sql)) {
                        bind(statement, args);
                        statement.executeUpdate();
                    } catch (SQLException e) {
                        logger.log(Level.SEVERE, "Write failed: " + sql, e);
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            logger.warning("Dropped a write after shutdown: " + sql);
        }
    }

    /** Inserts a row immediately and returns its generated id (used for bounty ids). */
    public long insert(String sql, Object... args) {
        synchronized (connection) {
            try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bind(statement, args);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    return keys.next() ? keys.getLong(1) : -1L;
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Insert failed: " + sql, e);
                return -1L;
            }
        }
    }

    public void audit(String action, String actor, String details) {
        update("INSERT INTO audit(ts, action, actor, details) VALUES(?, ?, ?, ?)",
                System.currentTimeMillis(), action, actor, details);
    }

    private static void bind(PreparedStatement statement, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            statement.setObject(i + 1, args[i]);
        }
    }

    /** Writes a consistent copy of the whole database to {@code target}, after every write queued before this call. */
    public java.util.concurrent.CompletableFuture<Boolean> backupTo(java.nio.file.Path target) {
        java.util.concurrent.CompletableFuture<Boolean> done = new java.util.concurrent.CompletableFuture<>();
        try {
            writer.execute(() -> {
                synchronized (connection) {
                    try (Statement statement = connection.createStatement()) {
                        statement.execute("VACUUM INTO '" + target.toAbsolutePath().toString().replace("'", "''") + "'");
                        done.complete(true);
                    } catch (SQLException e) {
                        logger.log(Level.WARNING, "Backup failed: " + e.getMessage());
                        done.completeExceptionally(e);
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            done.completeExceptionally(e);
        }
        return done;
    }

    @Override
    public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                logger.warning("Storage writes did not finish within 10s.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (connection) {
            try {
                connection.close();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Closing the database failed", e);
            }
        }
    }
}
