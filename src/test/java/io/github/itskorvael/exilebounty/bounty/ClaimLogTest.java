package io.github.itskorvael.exilebounty.bounty;

import io.github.itskorvael.exilebounty.storage.Storage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClaimLogTest {

    private Storage storage;
    private ClaimLog log;
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @BeforeEach
    void open(@TempDir Path dir) throws Exception {
        storage = new Storage("jdbc:sqlite:" + dir.resolve("test.db"), Logger.getAnonymousLogger());
        storage.initialize();
        log = new ClaimLog(storage);
    }

    @AfterEach
    void close() {
        storage.close();
    }

    @Test
    void paidClaimsAreCountedByPairAndByHunterAndWindow() {
        long start = System.currentTimeMillis() - 1000;
        log.record(a, b, 1, "PAID", "10 gold");
        log.record(a, b, 2, "PAID", "10 gold");
        log.record(b, a, 3, "PAID", "5 gold");
        log.record(a, b, 4, "DENIED", "PAIR_COOLDOWN");
        assertEquals(2, log.paid(a, b, start));
        assertEquals(1, log.paid(b, a, start));
        assertEquals(2, log.paidBy(a, start));
        assertEquals(0, log.paid(a, b, System.currentTimeMillis() + 10_000), "outside the window");
    }

    @Test
    void theLogListsNewestFirstAndCanBeLimitedToAPlayer() throws Exception {
        UUID c = UUID.randomUUID();
        log.record(a, b, 1, "PAID", "x");
        log.record(b, c, 2, "DENIED", "SAME_IP");
        log.record(c, a, 3, "DENIED", "RATE_LIMIT");
        Thread.sleep(300); // the writes are queued behind the storage thread
        var all = log.recent(null, 10, 0);
        assertEquals(3, all.size());
        assertEquals(3, all.get(0).bountyId(), "newest first");
        assertEquals(2, log.recent(a, 10, 0).size(), "a was hunter once and target once");
        assertEquals(3, log.count(null));
        assertEquals(1, log.recent(null, 1, 1).size());
    }

    @Test
    void addressesAreHashedStablePerAddressAndRemembered() throws Exception {
        InetAddress home = InetAddress.getByName("203.0.113.7");
        InetAddress away = InetAddress.getByName("198.51.100.9");
        log.seen(a, home);
        log.seen(b, home);
        UUID c = UUID.randomUUID();
        log.seen(c, away);
        assertEquals(log.addressOf(a), log.addressOf(b), "same connection, same hash");
        assertNotEquals(log.addressOf(a), log.addressOf(c));
        assertTrue(!log.addressOf(a).contains("203"), "the address itself is not stored");
        assertNull(log.addressOf(UUID.randomUUID()));
    }
}
