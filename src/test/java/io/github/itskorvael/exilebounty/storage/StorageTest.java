package io.github.itskorvael.exilebounty.storage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageTest {

    private Storage storage;
    private Path file;

    @BeforeEach
    void open(@TempDir Path dir) throws Exception {
        file = dir.resolve("test.db");
        storage = new Storage("jdbc:sqlite:" + file, Logger.getAnonymousLogger());
        storage.initialize();
    }

    @AfterEach
    void close() {
        storage.close();
    }

    @Test
    void insertReturnsGeneratedIds() {
        long first = storage.insert("INSERT INTO bounties(target, mode, status, created_at, expires_at) VALUES(?, ?, 'ACTIVE', 1, 2)", "t1", "KILL");
        long second = storage.insert("INSERT INTO bounties(target, mode, status, created_at, expires_at) VALUES(?, ?, 'ACTIVE', 1, 2)", "t2", "EITHER");
        assertTrue(first > 0);
        assertEquals(first + 1, second);
    }

    @Test
    void queuedWritesSurviveCloseAndReopen() throws Exception {
        storage.update("INSERT INTO credits(player, currency, amount) VALUES(?, ?, ?)", "p1", "gold", 12.5);
        storage.update("INSERT OR REPLACE INTO credits(player, currency, amount) VALUES(?, ?, ?)", "p1", "gold", 20.0);
        storage.close(); // drains the writer thread before closing

        try (Storage reopened = new Storage("jdbc:sqlite:" + file, Logger.getAnonymousLogger())) {
            reopened.initialize();
            List<Double> amounts = reopened.query("SELECT amount FROM credits WHERE player = 'p1'",
                    rs -> rs.getDouble(1));
            assertEquals(List.of(20.0), amounts);
        }
    }

    @Test
    void contributionUpsertAccumulatesPerFunder() {
        String upsert = """
                INSERT INTO contributions(bounty_id, funder, amount) VALUES(?, ?, ?)
                ON CONFLICT(bounty_id, funder) DO UPDATE SET amount = excluded.amount""";
        storage.update(upsert, 1, "a", 5.0);
        storage.update(upsert, 1, "a", 9.0);
        storage.update(upsert, 1, "b", 3.0);
        // Flush by issuing a synchronous insert behind them on the same connection lock.
        storage.insert("INSERT INTO kv(key, value) VALUES('flush', 'x')");
        waitForRows("SELECT funder, amount FROM contributions ORDER BY funder", 2);
        List<String> rows = storage.query("SELECT funder || '=' || amount FROM contributions ORDER BY funder",
                rs -> rs.getString(1));
        assertEquals(List.of("a=9.0", "b=3.0"), rows);
    }

    @Test
    void kvStoresAndReplaces() {
        storage.setValue("k", "one");
        storage.setValue("k", "two");
        waitForRows("SELECT value FROM kv WHERE key = 'k' AND value = 'two'", 1);
        assertEquals("two", storage.getValue("k").orElseThrow());
    }

    private void waitForRows(String sql, int expected) {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (storage.query(sql, rs -> 1).size() >= expected) {
                return;
            }
            Thread.onSpinWait();
        }
    }

    @Test
    void creditsFromBeforeCurrenciesAreMigratedAndOldBountiesGetACurrencyColumn() throws Exception {
        storage.close();
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file); var statement = connection.createStatement()) {
            statement.execute("DROP TABLE credits");
            statement.execute("CREATE TABLE credits (player TEXT PRIMARY KEY, amount REAL NOT NULL)");
            statement.execute("INSERT INTO credits(player, amount) VALUES('p1', 7.5)");
            statement.execute("ALTER TABLE bounties DROP COLUMN currency");
            statement.execute("INSERT INTO bounties(target, mode, status, created_at, expires_at) VALUES('t', 'KILL', 'ACTIVE', 1, 2)");
        }
        try (Storage reopened = new Storage("jdbc:sqlite:" + file, Logger.getAnonymousLogger())) {
            reopened.initialize();
            assertEquals(List.of("p1|7.5"), reopened.query("SELECT player || '|' || amount FROM credits WHERE currency = ''", rs -> rs.getString(1)));
            assertEquals(List.of(""), reopened.query("SELECT currency FROM bounties", rs -> rs.getString(1)));
        }
    }
}
