package org.misqzy.townycontrolmap.towny;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.TownDetails;
import org.misqzy.townycontrolmap.integration.WarIntegrations;
import org.misqzy.townycontrolmap.towny.TownyCaptureSession.Captured;
import org.misqzy.townycontrolmap.towny.TownyCaptureSession.TownData;

class TownyTerritorySourceTest {
    @Test
    void preparesFullAndIncrementalUpdatesWithFilteringAndPlaceholders() {
        var placeholders = new TownPlaceholderData();
        var source = new TownyTerritorySource(placeholders, name -> "[" + name + "]",
                Set.of(), Set.of(), WarIntegrations.disabled(), true, 2, 0);

        UUID world = UUID.randomUUID();
        UUID nationId = UUID.randomUUID();
        UUID townA = UUID.randomUUID();
        UUID townB = UUID.randomUUID();
        UUID resA1 = UUID.randomUUID();
        UUID resA2 = UUID.randomUUID();
        UUID resB1 = UUID.randomUUID();

        var nation = new Nation(nationId, "Empire", "Rex", 0x112233, null, false, List.of("Zed", "Alpha"));
        var dataA = new TownData(townA, "Alpha", "MayorA", "Empire", false, false, true, "Siege", 2, 2,
                List.of("Zoe", "Alex"), List.of(resA1, resA2),
                List.of(new Plot(world, new Cell(0, 0), "default", null),
                        new Plot(world, new Cell(1, 0), "default", null)),
                List.of(), 0x445566, nation, 0x112233, TownDetails.EMPTY);
        var dataB = new TownData(townB, "Tiny", "MayorB", "", false, false, false, "", 1, 1,
                List.of("Bob"), List.of(resB1),
                List.of(new Plot(world, new Cell(5, 5), "default", null)),
                List.of(), null, null, null, TownDetails.EMPTY);

        var initial = source.prepare(new Captured(16, true, true, Set.of(), List.of(dataA, dataB)));
        assertEquals(2, initial.townCount());
        assertEquals(3, initial.claimedPlots());
        assertNotNull(initial.snapshot());
        assertEquals(1, initial.snapshot().towns().size());
        var preparedA = initial.snapshot().towns().get(townA);
        assertNotNull(preparedA);
        assertEquals("[Alpha]", preparedA.name());
        assertEquals(List.of("Alex", "Zoe"), preparedA.residents());
        assertEquals(List.of("Alpha", "Zed"), preparedA.nation().enemies());
        assertTrue(source.activeWarTownIds().contains(townA));
        assertEquals("Alpha", placeholders.get(resA1).town());
        assertEquals("Tiny", placeholders.get(resB1).town());

        // Incremental update: townA grows to 3 plots, townB is deleted.
        var updatedA = new TownData(townA, "Alpha", "MayorA", "Empire", false, false, false, "", 2, 3,
                List.of("Alex"), List.of(resA1),
                List.of(new Plot(world, new Cell(0, 0), "default", null),
                        new Plot(world, new Cell(1, 0), "default", null),
                        new Plot(world, new Cell(2, 0), "default", null)),
                List.of(), 0x445566, nation, 0x112233, TownDetails.EMPTY);

        var incremental = source.prepare(new Captured(16, true, false, Set.of(townA, townB), List.of(updatedA)));
        assertEquals(1, incremental.townCount());
        assertEquals(3, incremental.claimedPlots());
        assertNotNull(incremental.snapshot());
        assertEquals(1, incremental.snapshot().towns().size());
        assertTrue(source.activeWarTownIds().isEmpty());
        assertEquals("", placeholders.get(resA2).town());
        assertEquals("", placeholders.get(resB1).town());
        assertEquals("Alpha", placeholders.get(resA1).town());
    }

    @Test
    void skipsSnapshotBuildWhenTerritoriesAreDisabled() {
        var placeholders = new TownPlaceholderData();
        var source = new TownyTerritorySource(placeholders, name -> name);
        UUID townId = UUID.randomUUID();
        UUID residentId = UUID.randomUUID();

        var data = new TownData(townId, "Solo", "Mayor", "", false, false, false, "", 1, 5,
                List.of(), List.of(residentId), List.of(), List.of(), null, null, null, TownDetails.EMPTY);

        var prepared = source.prepare(new Captured(16, false, true, Set.of(), List.of(data)));
        assertNull(prepared.snapshot());
        assertEquals(1, prepared.townCount());
        assertEquals(5, prepared.claimedPlots());
        assertEquals("Solo", placeholders.get(residentId).town());
    }
}
