package io.github.itskorvael.exilebounty.gate;

import io.github.itskorvael.exilebounty.storage.Storage;
import org.bukkit.Axis;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateServiceTest {

    private Path file;
    private Storage storage;
    private GateService gates;

    @BeforeEach
    void open(@TempDir Path dir) throws Exception {
        file = dir.resolve("gates.db");
        storage = new Storage("jdbc:sqlite:" + file, Logger.getAnonymousLogger());
        storage.initialize();
        gates = new GateService(storage);
        for (String name : new String[]{"a", "b", "c"}) {
            gates.save(gate(name, name.equals("b") ? GateType.EXIT : GateType.ENTRY));
        }
    }

    @AfterEach
    void close() {
        storage.close();
    }

    private static Gate gate(String name, GateType type) {
        return new Gate(name, type, "world", 0, 64, 0, 2, 66, 0, Axis.X, null, 0, 0, 0, 0, 0, null);
    }

    private String linkOf(String name) {
        return gates.get(name).orElseThrow().link();
    }

    @Test
    void linksAreTwoWay() {
        assertTrue(gates.link("a", "b"));
        assertEquals("b", linkOf("a"));
        assertEquals("a", linkOf("b"));
        assertEquals("b", gates.partnerOf(gates.get("a").orElseThrow()).orElseThrow().name());
    }

    @Test
    void linkLookupIgnoresCase() {
        assertTrue(gates.link("A", "B"));
        // Links store the gates' canonical names, whatever case the admin typed.
        assertEquals("b", linkOf("a"));
        assertEquals("a", linkOf("b"));
    }

    @Test
    void relinkingReleasesTheOldPartner() {
        gates.link("a", "b");
        assertTrue(gates.link("a", "c"));
        assertEquals("c", linkOf("a"));
        assertEquals("a", linkOf("c"));
        assertNull(linkOf("b"), "b must not keep pointing at a");
    }

    @Test
    void linkingToAnAlreadyLinkedGateStealsIt() {
        gates.link("a", "b");
        assertTrue(gates.link("c", "b"));
        assertEquals("b", linkOf("c"));
        assertEquals("c", linkOf("b"));
        assertNull(linkOf("a"), "a lost its partner");
    }

    @Test
    void cannotLinkAGateToItselfOrToAMissingGate() {
        assertFalse(gates.link("a", "a"));
        assertFalse(gates.link("a", "nope"));
        assertNull(linkOf("a"));
    }

    @Test
    void unlinkClearsBothEndsAndReportsThePartner() {
        gates.link("a", "b");
        assertEquals(Optional.of("b"), gates.unlink("a"));
        assertNull(linkOf("a"));
        assertNull(linkOf("b"));
        assertEquals(Optional.empty(), gates.unlink("a"));
    }

    @Test
    void removingAGateUnlinksItsPartner() {
        gates.link("a", "b");
        assertTrue(gates.remove("a"));
        assertFalse(gates.exists("a"));
        assertNull(linkOf("b"));
    }

    @Test
    void linksSurviveReload() {
        gates.link("a", "b");
        storage.close(); // drain queued writes

        try (Storage reopened = reopen()) {
            GateService fresh = new GateService(reopened);
            fresh.load();
            assertEquals("b", fresh.get("a").orElseThrow().link());
            assertEquals("a", fresh.get("b").orElseThrow().link());
            assertEquals(GateType.EXIT, fresh.get("b").orElseThrow().type());
        }
    }

    @Test
    void oldDatabasesWithoutALinkColumnAreMigrated() throws Exception {
        storage.close();
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file);
             var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE gates DROP COLUMN link");
        }
        try (Storage reopened = reopen()) {
            GateService fresh = new GateService(reopened);
            fresh.load();
            assertEquals(3, fresh.all().size());
            assertNull(fresh.get("a").orElseThrow().link());
            assertTrue(fresh.link("a", "b"));
        }
    }

    @Test
    void onePortalCanDoTwoJobsAndEachJobHasItsOwnPartner() {
        String nether = "world_nether";
        // "hub" is the entry people step into outside; "hub-xl" is the same sheet as the landing of the exit.
        gates.save(new Gate("hub", GateType.ENTRY, "world", 10, 64, 10, 12, 66, 10, Axis.X, null, 0, 0, 0, 0, 0, null));
        gates.save(new Gate("hub-xl", GateType.EXIT, "world", 10, 64, 10, 12, 66, 10, Axis.X, "world", 11, 64, 12, 0, 0, null));
        gates.save(new Gate("pit", GateType.ENTRY, nether, 0, 64, 0, 2, 66, 0, Axis.X, nether, 1, 64, 2, 0, 0, null));
        gates.save(new Gate("pit-exit", GateType.EXIT, nether, 0, 64, 0, 2, 66, 0, Axis.X, null, 0, 0, 0, 0, 0, null));
        assertTrue(gates.link("hub", "pit"));
        assertTrue(gates.link("pit-exit", "hub-xl"));
        assertEquals("pit", linkOf("hub"));
        assertEquals("hub-xl", linkOf("pit-exit"));
        assertEquals("hub", linkOf("pit"));
        assertEquals("pit-exit", linkOf("hub-xl"));
        assertEquals(java.util.List.of("hub-xl"), gates.sharingSheetWith(gates.get("hub").orElseThrow()).stream().map(Gate::name).toList());
        assertEquals(java.util.List.of("pit-exit"), gates.sharingSheetWith(gates.get("pit").orElseThrow()).stream().map(Gate::name).toList());
    }

    @Test
    void standingInASharedPortalPicksTheJobYouStepInto() {
        String nether = "world_nether";
        // The landing job was registered first, so a plain "first match" would wrongly pick it.
        gates.save(new Gate("hub-xl", GateType.EXIT, "world", 10, 64, 10, 12, 66, 10, Axis.X, null, 0, 0, 0, 0, 0, null));
        gates.save(new Gate("hub", GateType.ENTRY, "world", 10, 64, 10, 12, 66, 10, Axis.X, null, 0, 0, 0, 0, 0, null));
        assertEquals("hub", gates.at("world", 11.5, 64, 10.5, nether).name());
        // Only the landing job on a sheet: it is still found (so the player gets the "arrival only" message).
        gates.save(new Gate("lone-xl", GateType.EXIT, "world", 40, 64, 10, 42, 66, 10, Axis.X, null, 0, 0, 0, 0, 0, null));
        assertEquals("lone-xl", gates.at("world", 41.5, 64, 10.5, nether).name());
        assertNull(gates.at("world", 80, 64, 80, nether));
    }

    @Test
    void removingOneJobLeavesTheOtherOnTheSameSheetWorking() {
        String nether = "world_nether";
        gates.save(new Gate("hub", GateType.ENTRY, "world", 10, 64, 10, 12, 66, 10, Axis.X, null, 0, 0, 0, 0, 0, null));
        gates.save(new Gate("hub-xl", GateType.EXIT, "world", 10, 64, 10, 12, 66, 10, Axis.X, null, 0, 0, 0, 0, 0, null));
        gates.save(new Gate("pit", GateType.ENTRY, nether, 0, 64, 0, 2, 66, 0, Axis.X, null, 0, 0, 0, 0, 0, null));
        gates.link("hub", "pit");
        assertTrue(gates.remove("hub-xl"));
        assertEquals("pit", linkOf("hub"));
        assertEquals("hub", linkOf("pit"));
        assertEquals("hub", gates.at("world", 11.5, 64, 10.5, nether).name());
    }

    private Storage reopen() {
        try {
            Storage reopened = new Storage("jdbc:sqlite:" + file, Logger.getAnonymousLogger());
            reopened.initialize();
            return reopened;
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
