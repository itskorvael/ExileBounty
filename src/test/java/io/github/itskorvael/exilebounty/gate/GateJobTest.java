package io.github.itskorvael.exilebounty.gate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateJobTest {

    @Test
    void readsAllFourJobsInAnyStyle() {
        assertEquals(GateJob.ENTRY, GateJob.parse("entry").orElseThrow());
        assertEquals(GateJob.EXIT, GateJob.parse(" EXIT ").orElseThrow());
        assertEquals(GateJob.ENTRY_LANDING, GateJob.parse("entry-landing").orElseThrow());
        assertEquals(GateJob.EXIT_LANDING, GateJob.parse("Exit_Landing").orElseThrow());
        assertTrue(GateJob.parse("landing").isEmpty());
        assertTrue(GateJob.parse(null).isEmpty());
    }

    @Test
    void labelsCanBeTypedBackIn() {
        for (GateJob job : GateJob.values()) {
            assertEquals(job, GateJob.parse(job.label()).orElseThrow());
        }
    }

    @Test
    void entriesAndExitLandingsStandOutsideTheExileWorldTheOthersInside() {
        assertFalse(GateJob.ENTRY.inExileWorld());
        assertFalse(GateJob.EXIT_LANDING.inExileWorld());
        assertTrue(GateJob.EXIT.inExileWorld());
        assertTrue(GateJob.ENTRY_LANDING.inExileWorld());
    }

    @Test
    void aJobIsATypeAndARole() {
        for (GateType type : GateType.values()) {
            for (GateRole role : GateRole.values()) {
                GateJob job = GateJob.of(type, role);
                assertEquals(type, job.type());
                assertEquals(role, job.role());
            }
        }
    }

    @Test
    void jobMatchesWhereAGateStands() {
        String nether = "world_nether";
        assertEquals(GateJob.ENTRY, gate("a", GateType.ENTRY, "world").job(nether));
        assertEquals(GateJob.ENTRY_LANDING, gate("a", GateType.ENTRY, nether).job(nether));
        assertEquals(GateJob.EXIT, gate("a", GateType.EXIT, nether).job(nether));
        assertEquals(GateJob.EXIT_LANDING, gate("a", GateType.EXIT, "world").job(nether));
    }

    @Test
    void theJobsPlacedWhereTheirWorldRulesSayAreTheOnesThatCanBePaired() {
        String nether = "world_nether";
        // A portal outside the exile world that is both an entry and the landing of an exit...
        Gate hubEntry = gate("hub", GateType.ENTRY, "world");
        Gate hubExitLanding = gate("hub-exit-landing", GateType.EXIT, "world");
        // ...and one inside that is both an exit and the landing of an entry.
        Gate voidExit = gate("void", GateType.EXIT, nether);
        Gate voidEntryLanding = gate("void-entry-landing", GateType.ENTRY, nether);
        assertTrue(Gate.canPair(hubEntry, voidEntryLanding, nether));
        assertTrue(Gate.canPair(voidExit, hubExitLanding, nether));
        assertFalse(Gate.canPair(hubEntry, voidExit, nether), "an entry and an exit are different trips");
        assertFalse(Gate.canPair(hubEntry, hubExitLanding, nether), "both outside the exile world");
    }

    @Test
    void sameSheetMeansSameWorldAndBox() {
        Gate a = gate("a", GateType.ENTRY, "world");
        assertTrue(a.sameSheet(gate("b", GateType.EXIT, "world")));
        assertFalse(a.sameSheet(gate("b", GateType.EXIT, "other")));
        assertFalse(a.sameSheet(new Gate("b", GateType.EXIT, "world", 5, 64, 0, 7, 66, 0, org.bukkit.Axis.X, null, 0, 0, 0, 0, 0, null)));
    }

    private static Gate gate(String name, GateType type, String world) {
        return new Gate(name, type, world, 0, 64, 0, 2, 66, 0, org.bukkit.Axis.X, null, 0, 0, 0, 0, 0, null);
    }
}
