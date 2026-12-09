package org.misqzy.townycontrolmap.bluemap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import de.bluecolored.bluemap.api.markers.ExtrudeMarker;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.markers.POIMarker;
import org.junit.jupiter.api.Test;
import org.misqzy.townycontrolmap.config.IntegrationSettings;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.config.MapSettings.ColorSource;
import org.misqzy.townycontrolmap.config.MapSettings.HeightMode;
import org.misqzy.townycontrolmap.config.MapSettings.LayerColor;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.config.MapSettings.PointStyle;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Town;

class BlueMapRendererTest {
    @Test
    void buildsToggleableMarkersAndEscapesTownyValuesInHtml() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", true, 10, 10, HeightMode.SPAWN, 64, 0.1f, false,
                new LayerColor(0x287EAF, 0.75f), 4, new LayerColor(0x287EAF, 0.25f), "{town}",
                "<b>{town}</b> {resident-count}: {residents}", Map.of(), ColorSource.TOWN);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var town = new Town(townId, "A&B", List.of("<Alex>$1", "Sam"),
                Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of(), 0xA1B2C3, null, null);
        var snapshot = new TerritorySnapshot(16, Map.of(townId, town));

        var frame = renderer.render(snapshot);
        var set = frame.get(world).get(TerritoryLayer.TOWNS);
        assertTrue(set.isToggleable());
        assertTrue(set.isDefaultHidden());
        var marker = assertInstanceOf(ShapeMarker.class, set.getMarkers().get(townId + ".0"));
        assertFalse(marker.isListed());
        assertEquals(64.0f, marker.getShapeY());
        assertEquals(8.0d, marker.getPosition().getX());
        assertEquals(64.0d, marker.getPosition().getY());
        assertEquals(8.0d, marker.getPosition().getZ());
        assertEquals(4, marker.getShape().getPointCount());
        assertEquals(4, marker.getLineWidth());
        assertEquals(0.75f, marker.getLineColor().getAlpha());
        assertEquals(0.25f, marker.getFillColor().getAlpha());
        assertEquals(0xA1, marker.getLineColor().getRed());
        assertEquals(0xC3, marker.getFillColor().getBlue());
        assertEquals("A&amp;B", marker.getLabel());
        assertEquals("<b>A&amp;B</b> 2: &lt;Alex&gt;$1 (+1)", marker.getDetail());
        assertSame(frame, renderer.render(snapshot));
    }

    @Test
    void positionsSeparateContoursAtTheNearestSpawnInTheirWorld() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.SPAWN, 64, 0.1f, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}", "", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(),
                Map.of(SpawnType.TOWN, new PointStyle("assets/icons/town.png", 13, 23, "{town}", Map.of()),
                        SpawnType.OUTPOST, new PointStyle("assets/icons/outpost.png", 8, 12, "{town}", Map.of())), Map.of()));
        var town = new Town(townId, "Town", List.of(), Set.of(
                new Plot(world, new Cell(0, 0), "default", null),
                new Plot(world, new Cell(10, 0), "default", null)
        ), List.of(
                new Spawn(world, 2, -60, 2),
                new Spawn(world, 161, 90, 2, SpawnType.OUTPOST),
                new Spawn(UUID.randomUUID(), 8, 120, 8)
        ));

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        var heights = markers.values().stream().filter(ShapeMarker.class::isInstance).map(ShapeMarker.class::cast)
                .map(ShapeMarker::getShapeY).sorted().toList();
        assertEquals(List.of(-59.9f, 90.1f), heights);
        assertEquals(4, markers.size());
        var townSpawn = assertInstanceOf(POIMarker.class, markers.get(townId + ".town-spawn.0"));
        assertTrue(townSpawn.isListed());
        assertEquals("assets/icons/town.png", townSpawn.getIconAddress());
        assertEquals(-60d, townSpawn.getPosition().getY());
        assertEquals(23, townSpawn.getAnchor().getY());
        var outpost = assertInstanceOf(POIMarker.class, markers.get(townId + ".outpost-spawn.1"));
        assertEquals("assets/icons/outpost.png", outpost.getIconAddress());
        assertEquals(161d, outpost.getPosition().getX());
    }

    @Test
    void listsOnlyTheNationSpawnForDisconnectedNationTerritories() {
        UUID world = UUID.randomUUID();
        UUID otherWorld = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Nations", true, 20, 20, HeightMode.SPAWN, 64, 0, false,
                new LayerColor(0x0000FF, 1), 2, new LayerColor(0x0000FF, 0.25f), "{nation}", "", Map.of(), ColorSource.NATION);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.NATIONS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(),
                Map.of(SpawnType.NATION, new PointStyle("assets/icons/nation.png", 9, 28, "{nation}", Map.of())), Map.of()));
        var nation = new Nation(UUID.randomUUID(), "Nation", null, new Spawn(world, 7, 86, 11, SpawnType.NATION));
        var town = new Town(townId, "Town", List.of(), Set.of(
                new Plot(world, new Cell(0, 0), "default", null),
                new Plot(world, new Cell(10, 0), "default", null),
                new Plot(otherWorld, new Cell(0, 0), "default", null)
        ), List.of(new Spawn(world, 2, 70, 2)), null, nation, null);

        var frame = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)));
        var markers = frame.get(world).get(TerritoryLayer.NATIONS).getMarkers();
        var contours = markers.values().stream().filter(ShapeMarker.class::isInstance).map(ShapeMarker.class::cast).toList();
        assertEquals(2, contours.size());
        assertTrue(contours.stream().noneMatch(ShapeMarker::isListed));
        assertTrue(contours.stream().allMatch(contour -> contour.getShapeY() == 70));
        var spawn = assertInstanceOf(POIMarker.class, markers.get(nation.id() + ".nation-spawn.0"));
        assertTrue(spawn.isListed());
        assertEquals(86d, spawn.getPosition().getY());
        assertEquals("assets/icons/nation.png", spawn.getIconAddress());
        var otherMarkers = frame.get(otherWorld).get(TerritoryLayer.NATIONS).getMarkers().values();
        assertEquals(1, otherMarkers.size());
        assertInstanceOf(ShapeMarker.class, otherMarkers.iterator().next());
    }

    @Test
    void reusesMarkersOfUnchangedTownsWhenAnotherTownChanges() {
        UUID world = UUID.randomUUID();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0xFFFFFF, 1), 2, new LayerColor(0xFFFFFF, 0.21f), "{town}", "{town}", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var first = new Town(firstId, "First", List.of(), Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of());
        var second = new Town(secondId, "Second", List.of(), Set.of(new Plot(world, new Cell(2, 0), "default", null)), List.of());
        var initial = renderer.render(new TerritorySnapshot(16, Map.of(firstId, first, secondId, second)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();

        var renamed = new Town(secondId, "Renamed", List.of(), second.plots(), List.of());
        var changed = renderer.render(new TerritorySnapshot(16, Map.of(firstId, first, secondId, renamed)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        assertSame(initial.get(firstId + ".0"), changed.get(firstId + ".0"));
        assertEquals("Renamed", changed.get(secondId + ".0").getLabel());
    }

    @Test
    void expandsWarAndDiplomacyPlaceholdersInPopups() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0xFFFFFF, 1), 2, new LayerColor(0xFFFFFF, 0.2f), "{town}",
                "{enemies} ({enemy-count}) neutral={neutral} ruined={ruined}", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var nation = new Nation(UUID.randomUUID(), "Empire", "Rex", null, null, false, List.of("<Rivals>", "North"));
        var town = new Town(townId, "Town", "Alex", List.of(), Set.of(
                new Plot(world, new Cell(0, 0), "default", null)
        ), List.of(), null, nation, null, false, true);

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        var marker = assertInstanceOf(ShapeMarker.class, markers.get(townId + ".0"));
        assertEquals("&lt;Rivals&gt;, North (2) neutral=false ruined=true", marker.getDetail());
    }

    @Test
    void buildsExtrudeMarkersWhenHeightModeIsExtrude() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.EXTRUDE, 60, 12, true,
                new LayerColor(0xFFFFFF, 1), 2, new LayerColor(0xFFFFFF, 0.25f), "{town}", "{town}",
                Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var town = new Town(townId, "Town", List.of(), Set.of(
                new Plot(world, new Cell(0, 0), "default", null)
        ), List.of());

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        var marker = assertInstanceOf(ExtrudeMarker.class, markers.get(townId + ".0"));
        assertEquals(60.0f, marker.getShapeMinY());
        assertEquals(72.0f, marker.getShapeMaxY());
        assertTrue(marker.isDepthTestEnabled());
    }

    @Test
    void formatsPlotPriceInForSaleLayerPopup() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var forSale = new TerritoryLayer("market", TerritoryLayer.Kind.FOR_SALE);
        var style = new LayerStyle("For sale", false, 30, 30, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0xFFFFFF, 1), 2, new LayerColor(0xFFFFFF, 0.3f), "{town}",
                "{town}: {price}", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(forSale, Set.of()),
                Map.of(forSale, style), true, Map.of(), new IntegrationSettings(false, false, List.of()),
                Map.of(), Map.of(), Map.of(), Map.of()));
        var town = new Town(townId, "Town", List.of(), Set.of(
                new Plot(world, new Cell(0, 0), "default", null, 250.0)
        ), List.of());

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(forSale).getMarkers();
        var marker = assertInstanceOf(ShapeMarker.class, markers.values().iterator().next());
        assertEquals("Town: 250", marker.getDetail());
    }

    @Test
    void expandsMayorKingAndPlotCountInPopups() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0xFFFFFF, 1), 2, new LayerColor(0xFFFFFF, 0.2f), "{town}",
                "{mayor} / {king} / {plot-count}", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var nation = new Nation(UUID.randomUUID(), "Empire", "<King>", null, null);
        var town = new Town(townId, "Town", "<Mayor>", List.of(), Set.of(
                new Plot(world, new Cell(0, 0), "default", null),
                new Plot(world, new Cell(1, 0), "default", null)
        ), List.of(), null, nation, null);

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        var marker = assertInstanceOf(ShapeMarker.class, markers.get(townId + ".0"));
        assertEquals("&lt;Mayor&gt; / &lt;King&gt; / 2", marker.getDetail());
    }

    @Test
    void derivesDeterministicOwnerColorsWhenConfigured() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Residents", false, 20, 30, HeightMode.FIXED, 65, 0, false,
                new LayerColor(0x4C9A67, 1), 2, new LayerColor(0x4C9A67, 0.38f), "{owner}", "{owner}",
                Map.of(), ColorSource.OWNER);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.RESIDENTS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var alex = new TerritorySnapshot.Owner(UUID.randomUUID(), "Alex");
        var sam = new TerritorySnapshot.Owner(UUID.randomUUID(), "Sam");
        var town = new Town(townId, "Town", List.of("Alex", "Sam"), Set.of(
                new Plot(world, new Cell(0, 0), "default", alex),
                new Plot(world, new Cell(2, 0), "default", sam)
        ), List.of());

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.RESIDENTS).getMarkers();
        var alexMarker = assertInstanceOf(ShapeMarker.class, markers.get(townId + "." + alex.id() + ".0"));
        var samMarker = assertInstanceOf(ShapeMarker.class, markers.get(townId + "." + sam.id() + ".0"));
        assertFalse(alexMarker.getFillColor().equals(samMarker.getFillColor()));
    }

    @Test
    void includesTranslatedPopupTemplatesWithEscapedTownyValues() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        String english = "<b>{town}</b> Residents ({resident-count}): {residents}";
        String russian = "<b>{town}</b> Жители ({resident-count}): {residents}";
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}",
                english, Map.of("en", english, "ru", russian), ColorSource.NATION);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 1, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var town = new Town(townId, "A&B", List.of("<Alex>"),
                Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of());

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        var marker = assertInstanceOf(ShapeMarker.class, markers.get(townId + ".0"));
        String detail = marker.getDetail();
        assertEquals(0x28, marker.getLineColor().getRed());
        assertTrue(detail.contains("<div data-towny-default><b>A&amp;B</b> Residents (1): &lt;Alex&gt;</div>"));
        assertTrue(detail.contains("<template data-towny-locale=\"en\" data-towny-fallback></template>"));
        assertTrue(detail.contains("<template data-towny-locale=\"ru\"><b>A&amp;B</b> Жители (1): &lt;Alex&gt;</template>"));
        assertFalse(detail.contains("<Alex>"));
    }

    @Test
    void localizesPlotTypePlaceholdersPerLocale() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        String template = "<b>{type}</b><br>{town}";
        var style = new LayerStyle("Target plots", true, 30, 30, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0xCF8D32, 1), 2, new LayerColor(0xCF8D32, 0.44f), "{type} · {town}",
                template, Map.of("en", template, "ru", template), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 10, Set.of(), Set.of(),
                Map.of(TerritoryLayer.TARGET_PLOTS, Set.of("bank")), Map.of(TerritoryLayer.TARGET_PLOTS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of(),
                Map.of("bank", "Bank"), Map.of("en", Map.of("bank", "Bank"), "ru", Map.of("bank", "Банк"))));
        var town = new Town(townId, "Capital", List.of(),
                Set.of(new Plot(world, new Cell(0, 0), "bank", null)), List.of());

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TARGET_PLOTS).getMarkers();
        var marker = assertInstanceOf(ShapeMarker.class, markers.get(townId + ".bank.0"));
        assertEquals("Bank · Capital", marker.getLabel());
        assertTrue(marker.getDetail().contains("<div data-towny-default data-towny-label=\"Bank · Capital\"><b>Bank</b><br>Capital</div>"));
        assertTrue(marker.getDetail().contains("<template data-towny-locale=\"ru\" data-towny-label=\"Банк · Capital\"><b>Банк</b><br>Capital</template>"));
    }

    @Test
    void appendsOverflowCountWhenResidentsExceedLimit() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}",
                "{residents}", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 2, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var town = new Town(townId, "Metro", List.of("Alex", "Boris", "Clara", "Daria"),
                Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of());

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        var marker = assertInstanceOf(ShapeMarker.class, markers.get(townId + ".0"));
        assertEquals("Alex, Boris (+2)", marker.getDetail());
    }

    @Test
    void hidesEmptyPlaceholderLinesAndConditionalBlocksInPopups() {
        UUID world = UUID.randomUUID();
        UUID withoutNationId = UUID.randomUUID();
        UUID withNationId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}",
                "<b>{town}</b><br>Nation: {nation}{{#war-status}}<br>War: {war-status}{{/war-status}}<br>Mayor: {mayor}",
                Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 10, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var withoutNation = new Town(withoutNationId, "Solo", "Alex", 0, List.of(),
                Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of(), null, null, null,
                false, false, false, "");
        var nation = new Nation(UUID.randomUUID(), "Empire", "King", null, null);
        var withNation = new Town(withNationId, "Capital", "Bob", 0, List.of(),
                Set.of(new Plot(world, new Cell(2, 0), "default", null)), List.of(), null, nation, null,
                false, false, true, "Siege: 10:5");

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(withoutNationId, withoutNation, withNationId, withNation)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        assertEquals("<b>Solo</b><br>Mayor: Alex",
                assertInstanceOf(ShapeMarker.class, markers.get(withoutNationId + ".0")).getDetail());
        assertEquals("<b>Capital</b><br>Nation: Empire<br>War: Siege: 10:5<br>Mayor: Bob",
                assertInstanceOf(ShapeMarker.class, markers.get(withNationId + ".0")).getDetail());
    }

    @Test
    void rendersTownMetadataAndEconomyPlaceholdersInPopups() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}",
                "Bank: {bank}<br>Tax: {tax}<br>Founded: {founded}<br>Board: {board}<br>Assistants: {assistants}"
                        + "<br>Trusted: {trusted}{{#capital}}<br>Capital{{/capital}}{{#pvp}}<br>PvP{{/pvp}}",
                Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 10, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(), Map.of(), Map.of()));
        var details = new TerritorySnapshot.TownDetails("$100", "5%", "2026-01-01", "Welcome!",
                List.of("Anna"), List.of("Dan"), true, true, false, false, false, true, true);
        var town = new Town(townId, "Metro", "Alex", 1, List.of("Alex"),
                Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of(), null, null, null,
                false, false, false, "", details);

        var marker = assertInstanceOf(ShapeMarker.class,
                renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                        .get(world).get(TerritoryLayer.TOWNS).getMarkers().get(townId + ".0"));
        assertEquals("Bank: $100<br>Tax: 5%<br>Founded: 2026-01-01<br>Board: Welcome!<br>Assistants: Anna"
                + "<br>Trusted: Dan<br>Capital<br>PvP", marker.getDetail());
    }

    @Test
    void numbersOutpostSpawnPointsSequentially() {
        UUID world = UUID.randomUUID();
        UUID townId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}", "", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 10, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(),
                Map.of(SpawnType.OUTPOST, new PointStyle("assets/icons/outpost.png", 8, 12,
                        "Outpost #{index} · {town}", Map.of())), Map.of()));
        var town = new Town(townId, "Town", List.of(), Set.of(new Plot(world, new Cell(0, 0), "default", null)), List.of(
                new Spawn(world, 2, 70, 2, SpawnType.TOWN),
                new Spawn(world, 20, 70, 20, SpawnType.OUTPOST),
                new Spawn(world, 40, 70, 40, SpawnType.OUTPOST)
        ));

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(townId, town)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        assertEquals("Outpost #1 · Town",
                assertInstanceOf(POIMarker.class, markers.get(townId + ".outpost-spawn.1")).getLabel());
        assertEquals("Outpost #2 · Town",
                assertInstanceOf(POIMarker.class, markers.get(townId + ".outpost-spawn.2")).getLabel());
    }

    @Test
    void selectsSpecialTownSpawnIconsByPriorityAndRendersSiegeFlag() {
        UUID world = UUID.randomUUID();
        UUID capitalId = UUID.randomUUID();
        UUID warId = UUID.randomUUID();
        UUID ruinedId = UUID.randomUUID();
        var style = new LayerStyle("Towns", false, 10, 10, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x287EAF, 1), 2, new LayerColor(0x287EAF, 0.2f), "{town}", "", Map.of(), ColorSource.FIXED);
        var renderer = new BlueMapRenderer(new MapSettings(100, 1200, 512, 2, 10, Map.of(), Map.of(TerritoryLayer.TOWNS, style),
                true, Map.of(), new IntegrationSettings(false, false, List.of()), Map.of(), Map.of(),
                Map.of(
                        SpawnType.TOWN, new PointStyle("town.png", 8, 8, "Town · {town}", Map.of()),
                        SpawnType.CAPITAL, new PointStyle("capital.png", 8, 8, "Capital · {town}", Map.of()),
                        SpawnType.WAR, new PointStyle("war.png", 8, 8, "War · {town}", Map.of()),
                        SpawnType.RUINED, new PointStyle("ruined.png", 8, 8, "Ruined · {town}", Map.of()),
                        SpawnType.SIEGE_FLAG, new PointStyle("flag.png", 8, 8, "Siege · {town}", Map.of())
                ), Map.of()));
        var capitalDetails = new TerritorySnapshot.TownDetails("", "", "", "", List.of(), List.of(),
                true, false, false, false, false, false, false);
        var capital = new Town(capitalId, "Cap", "Mayor", 1, List.of(),
                Set.of(new Plot(world, new Cell(0, 0), "default", null)),
                List.of(new Spawn(world, 1, 64, 1, SpawnType.TOWN)), null, null, null,
                false, false, false, "", capitalDetails);
        var underSiege = new Town(warId, "Sieged", "Mayor", 1, List.of(),
                Set.of(new Plot(world, new Cell(2, 0), "default", null)),
                List.of(new Spawn(world, 33, 64, 1, SpawnType.TOWN),
                        new Spawn(world, 40, 65, 5, SpawnType.SIEGE_FLAG)),
                null, null, null, false, false, true, "Siege: A vs B", capitalDetails);
        var ruined = new Town(ruinedId, "Old", "Mayor", 1, List.of(),
                Set.of(new Plot(world, new Cell(4, 0), "default", null)),
                List.of(new Spawn(world, 65, 64, 1, SpawnType.TOWN)),
                null, null, null, false, true, true, "War", capitalDetails);

        var markers = renderer.render(new TerritorySnapshot(16, Map.of(capitalId, capital, warId, underSiege, ruinedId, ruined)))
                .get(world).get(TerritoryLayer.TOWNS).getMarkers();
        assertEquals("capital.png", assertInstanceOf(POIMarker.class, markers.get(capitalId + ".capital-spawn.0")).getIconAddress());
        assertEquals("war.png", assertInstanceOf(POIMarker.class, markers.get(warId + ".war-spawn.0")).getIconAddress());
        assertEquals("flag.png", assertInstanceOf(POIMarker.class, markers.get(warId + ".siege-flag.1")).getIconAddress());
        assertEquals("ruined.png", assertInstanceOf(POIMarker.class, markers.get(ruinedId + ".ruined-spawn.0")).getIconAddress());
    }
}
