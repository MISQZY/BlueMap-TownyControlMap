package org.misqzy.townycontrolmap.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.misqzy.townycontrolmap.core.Footprint.Point;
import org.misqzy.townycontrolmap.core.TerritoryProjection.Area;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Owner;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Town;

class TerritoryProjectionTest {
    @Test
    void preservesHolesAndOutpostsAtNegativeCoordinates() {
        Set<Cell> cells = new HashSet<>();
        for (int x = -2; x <= 0; x++) {
            for (int z = -2; z <= 0; z++) {
                if (x != -1 || z != -1) {
                    cells.add(new Cell(x, z));
                }
            }
        }
        cells.add(new Cell(1, 1));

        List<Footprint> footprints = PlotGeometry.merge(cells, 10);
        assertEquals(2, footprints.size());
        var ring = footprints.stream().filter(shape -> !shape.holes().isEmpty()).findFirst().orElseThrow();
        assertEquals(Set.of(new Point(-20, -20), new Point(-20, 10), new Point(10, -20), new Point(10, 10)),
                Set.copyOf(ring.outline()));
        assertEquals(Set.of(new Point(-10, -10), new Point(-10, 0), new Point(0, -10), new Point(0, 0)),
                Set.copyOf(ring.holes().getFirst()));
    }

    @Test
    void fastPathHandlesSingleCellAndSingleRowStrip() {
        List<Footprint> single = PlotGeometry.merge(Set.of(new Cell(-1, 2)), 16);
        assertEquals(1, single.size());
        assertTrue(single.getFirst().holes().isEmpty());
        assertEquals(Set.of(new Point(-16, 32), new Point(-16, 48), new Point(0, 32), new Point(0, 48)),
                Set.copyOf(single.getFirst().outline()));

        List<Footprint> strip = PlotGeometry.merge(Set.of(new Cell(0, 0), new Cell(1, 0), new Cell(2, 0)), 16);
        assertEquals(1, strip.size());
        assertTrue(strip.getFirst().holes().isEmpty());
        assertEquals(Set.of(new Point(0, 0), new Point(0, 16), new Point(48, 0), new Point(48, 16)),
                Set.copyOf(strip.getFirst().outline()));
    }

    @Test
    void filtersAtWarLayerToTownsWithActiveNationEnemies() {
        UUID world = UUID.randomUUID();
        UUID warringId = UUID.randomUUID();
        UUID peacefulId = UUID.randomUUID();
        var atWarLayer = new TerritoryLayer("war", TerritoryLayer.Kind.AT_WAR);
        var warringNation = new Nation(UUID.randomUUID(), "Empire", "Rex", null, null, false, List.of("Rivals"));
        var peacefulNation = new Nation(UUID.randomUUID(), "Republic", "Consul", null, null, true, List.of());
        var warringTown = Town.builder()
                .id(warringId).name("Fort").mayor("Alex").nation(warringNation)
                .plots(Set.of(new Plot(world, new Cell(0, 0), "default", null)))
                .build();
        var peacefulTown = Town.builder()
                .id(peacefulId).name("Haven").mayor("Sam").nation(peacefulNation).neutral(true)
                .plots(Set.of(new Plot(world, new Cell(2, 0), "default", null)))
                .build();
        var projection = new TerritoryProjection(Set.of(atWarLayer), Map.of(atWarLayer, Set.of()));

        var areas = projection.project(new TerritorySnapshot(16, Map.of(warringId, warringTown, peacefulId, peacefulTown))).get(world);
        assertEquals(1, areas.size());
        assertEquals("Fort", areas.getFirst().town());
        assertEquals(List.of("Rivals"), areas.getFirst().enemies());
    }

    @Test
    void groupsForSalePlotsByTypeAndPriceAndSkipsUnlistedPlots() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var forSale = new TerritoryLayer("market", TerritoryLayer.Kind.FOR_SALE);
        var town = Town.builder()
                .id(townId).name("Town")
                .plots(Set.of(
                        new Plot(world, new Cell(0, 0), "default", null, 150.0),
                        new Plot(world, new Cell(1, 0), "default", null, 150.0),
                        new Plot(world, new Cell(2, 0), "default", null, 300.0),
                        new Plot(world, new Cell(3, 0), "default", null, -1.0)))
                .build();
        var projection = new TerritoryProjection(Set.of(forSale), Map.of(forSale, Set.of()));
        var areas = projection.project(new TerritorySnapshot(16, Map.of(townId, town))).get(world);

        assertEquals(2, areas.size());
        assertEquals(Set.of(150.0, 300.0), Set.of(areas.get(0).price(), areas.get(1).price()));
    }

    @Test
    void groupsByWorldOwnerAndConfiguredTypeAndDropsDeletedTowns() {
        UUID world = UUID.randomUUID();
        UUID otherWorld = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        Owner owner = new Owner(UUID.randomUUID(), "Alex");
        Town town = Town.builder()
                .id(townId).name("Town").residents(List.of("Alex", "Sam"))
                .plots(Set.of(
                        new Plot(world, new Cell(0, 0), "market", owner),
                        new Plot(world, new Cell(1, 0), "default", owner),
                        new Plot(otherWorld, new Cell(0, 0), "default", null)))
                .build();
        var projection = new TerritoryProjection(Set.of(TerritoryLayer.TOWNS, TerritoryLayer.NATIONS,
                TerritoryLayer.RESIDENTS, TerritoryLayer.TARGET_PLOTS), Map.of(TerritoryLayer.TARGET_PLOTS, Set.of("market")));
        var snapshot = new TerritorySnapshot(16, Map.of(townId, town));
        var worlds = projection.project(snapshot);

        assertEquals(3, worlds.get(world).size());
        assertEquals(1, worlds.get(otherWorld).size());
        assertEquals(List.of("Alex", "Sam"), area(worlds.get(world), TerritoryLayer.TOWNS).residents());
        var resident = area(worlds.get(world), TerritoryLayer.RESIDENTS);
        assertEquals("Alex", resident.owner());
        assertEquals(1, resident.footprints().size());
        assertEquals(4, resident.footprints().getFirst().outline().size());
        assertEquals("market", area(worlds.get(world), TerritoryLayer.TARGET_PLOTS).type());
        assertSame(resident, area(projection.project(snapshot).get(world), TerritoryLayer.RESIDENTS));
        assertTrue(projection.project(new TerritorySnapshot(16, Map.of())).isEmpty());
    }

    private static Area area(List<Area> areas, TerritoryLayer layer) {
        return areas.stream().filter(area -> area.layer().equals(layer)).findFirst().orElseThrow();
    }

    @Test
    void mergesNeighbouringTownsOfANationAndSeparatesCustomPlotTypes() {
        UUID world = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID spawnWorld = UUID.randomUUID();
        var nationSpawn = new TerritorySnapshot.Spawn(spawnWorld, 8, 64, 8, TerritorySnapshot.SpawnType.NATION);
        var nation = new Nation(UUID.randomUUID(), "Nation", 0x112233, nationSpawn);
        var townA = Town.builder()
                .id(a).name("A").mapColor(0x445566).nation(nation).nationMapColor(nation.mapColor())
                .plots(Set.of(new Plot(world, new Cell(0, 0), "bank", null)))
                .build();
        var townB = Town.builder()
                .id(b).name("B").nation(nation).nationMapColor(nation.mapColor())
                .plots(Set.of(new Plot(world, new Cell(1, 0), "farm", null)))
                .build();
        var production = new TerritoryLayer("production", TerritoryLayer.Kind.PLOT_TYPES);
        var projection = new TerritoryProjection(Set.of(TerritoryLayer.TOWNS, TerritoryLayer.NATIONS, production),
                Map.of(production, Set.of("bank", "farm")));

        var snapshot = new TerritorySnapshot(16, Map.of(a, townA, b, townB));
        var worlds = projection.project(snapshot);
        var areas = worlds.get(world);
        var combined = area(areas, TerritoryLayer.NATIONS);
        assertEquals(1, combined.footprints().size());
        assertEquals(4, combined.footprints().getFirst().outline().size());
        assertEquals(0x112233, combined.nationColor());
        assertEquals("Nation", combined.nation());
        var spawnArea = area(worlds.get(spawnWorld), TerritoryLayer.NATIONS);
        assertEquals(nationSpawn, spawnArea.nationSpawn());
        assertTrue(spawnArea.footprints().isEmpty());
        assertEquals(2, areas.stream().filter(area -> area.layer().equals(production)).count());
        assertSame(combined, area(projection.project(snapshot).get(world), TerritoryLayer.NATIONS));
    }
}
