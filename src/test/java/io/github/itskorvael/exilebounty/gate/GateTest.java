package io.github.itskorvael.exilebounty.gate;

import org.bukkit.Axis;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateTest {

    /** A generated gate on the X axis: sheet x 10..12, y 64..66, z 20. */
    private final Gate gateX = new Gate("a", GateType.ENTRY, "world", 10, 64, 20, 12, 66, 20, Axis.X,
            null, 0, 0, 0, 0, 0, null);
    private final Gate gateZ = new Gate("b", GateType.EXIT, "world", 20, 64, 10, 20, 66, 12, Axis.Z,
            null, 0, 0, 0, 0, 0, null);

    @Test
    void containsTheSheetAndAMarginAroundIt() {
        assertTrue(gateX.contains(11.5, 64.0, 20.5));
        assertTrue(gateX.contains(10.0, 66.9, 20.1));
        assertFalse(gateX.contains(8.0, 64.0, 20.5));
        assertFalse(gateX.contains(11.5, 64.0, 23.0));
        assertFalse(gateX.contains(11.5, 70.0, 20.5));
    }

    @Test
    void protectsFrameFloorAndLanternsButNotTheSurroundings() {
        // frame column, floor edge, lantern on top corner
        assertTrue(gateX.protects(9, 65, 20));
        assertTrue(gateX.protects(13, 63, 20));
        assertTrue(gateX.protects(9, 68, 20));
        // floor depth (z +-2) is covered, three blocks out is not
        assertTrue(gateX.protects(11, 63, 22));
        assertFalse(gateX.protects(11, 63, 24));
        // far away
        assertFalse(gateX.protects(30, 65, 20));
        assertFalse(gateX.protects(11, 72, 20));
    }

    @Test
    void zAxisGateSwapsTheLongSide() {
        assertTrue(gateZ.protects(20, 65, 13));
        assertTrue(gateZ.protects(22, 63, 11));
        assertFalse(gateZ.protects(24, 63, 11));
    }

    @Test
    void centreIsTheMiddleOfTheSheet() {
        assertTrue(Math.abs(gateX.centerX() - 11.5) < 1e-9);
        assertTrue(Math.abs(gateX.centerY() - 65.5) < 1e-9);
        assertTrue(Math.abs(gateX.centerZ() - 20.5) < 1e-9);
    }

    private static Gate at(GateType type, String world) {
        return new Gate("g", type, world, 0, 64, 0, 2, 66, 0, Axis.X, null, 0, 0, 0, 0, 0, null);
    }

    @Test
    void whereAGateStandsDecidesWhetherYouStepInOrArrive() {
        String nether = "world_nether";
        assertEquals(GateRole.SOURCE, at(GateType.ENTRY, "world").role(nether));
        assertEquals(GateRole.LANDING, at(GateType.ENTRY, nether).role(nether));
        assertEquals(GateRole.SOURCE, at(GateType.EXIT, nether).role(nether));
        assertEquals(GateRole.LANDING, at(GateType.EXIT, "world").role(nether));
    }

    @Test
    void aPairIsOneEndInsideAndOneOutsideTheExileWorldOfTheSameType() {
        String nether = "world_nether";
        assertTrue(Gate.canPair(at(GateType.ENTRY, "world"), at(GateType.ENTRY, nether), nether));
        assertTrue(Gate.canPair(at(GateType.EXIT, nether), at(GateType.EXIT, "world"), nether));
        assertFalse(Gate.canPair(at(GateType.ENTRY, "world"), at(GateType.ENTRY, "world"), nether), "two overworld ends");
        assertFalse(Gate.canPair(at(GateType.EXIT, nether), at(GateType.EXIT, nether), nether), "two nether ends");
        assertFalse(Gate.canPair(at(GateType.ENTRY, "world"), at(GateType.EXIT, nether), nether), "mixed types");
    }
}
