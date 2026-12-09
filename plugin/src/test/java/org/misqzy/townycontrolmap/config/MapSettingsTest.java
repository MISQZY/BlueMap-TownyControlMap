package org.misqzy.townycontrolmap.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.misqzy.townycontrolmap.config.MapSettings.LayerColor;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

class MapSettingsTest {
    @TempDir
    Path directory;

    @Test
    void loadsDefaultsAndReadsGeneralSettings() throws Exception {
        Files.writeString(directory.resolve("config.yaml"), "locale: ru\nrefresh-ticks: 80\n");

        MapSettings settings = MapSettings.load(directory);
        assertEquals(80, settings.refreshTicks());
        assertEquals(512, settings.snapshotEntriesPerTick());
        assertEquals(2, settings.snapshotBudgetMillis());
        assertEquals(40, settings.residentListLimit());
        assertEquals(Set.of("shop", "arena", "embassy", "farm", "bank"),
                settings.plotTypes().get(TerritoryLayer.TARGET_PLOTS));
        assertEquals("Города", settings.layers().get(TerritoryLayer.TOWNS).name());
        assertEquals("Банк", settings.plotTypeLabels().get("bank"));
        assertEquals("Bank", settings.plotTypeTranslations().get("en").get("bank"));
        assertEquals("Банк", settings.plotTypeTranslations().get("ru").get("bank"));
        assertTrue(settings.layers().get(TerritoryLayer.TOWNS).popupTranslations().get("ru").contains("Жители"));
        assertTrue(settings.townsToolbarButton());
    }

    @Test
    void readsIgnoredWorldsAndTownsCaseInsensitively() throws Exception {
        Files.writeString(directory.resolve("config.yaml"), """
                ignored-worlds:
                  - world_nether
                ignored-towns:
                  - Admin_Town
                """);

        MapSettings settings = MapSettings.load(directory);
        assertEquals(Set.of("world_nether"), settings.ignoredWorlds());
        assertEquals(Set.of("admin_town"), settings.ignoredTowns());
    }

    @Test
    void readsIntegrationSettingsAndAppliesReplacementsInOrder() throws Exception {
        Files.writeString(directory.resolve("integrations.yaml"), """
                placeholderapi:
                  enabled: false
                towny:
                  town-names:
                    replacements:
                      - from: "_"
                        to: " "
                      - from: "[old] "
                        to: ""
                """);

        MapSettings settings = MapSettings.load(directory);

        assertFalse(settings.integrations().placeholderApiEnabled());
        assertTrue(settings.integrations().flectonePulseMessageDispatch());
        assertTrue(settings.integrations().siegeWarEnabled());
        assertTrue(settings.integrations().townyWarEnabled());
        assertEquals("Test Town", settings.integrations().formatTownName("[old]_Test_Town"));
        assertTrue(settings.townsToolbarButton());
        assertTrue(Files.exists(directory.resolve("localization/messages_ru.yaml")));
    }

    @Test
    void allowsDisablingPulseAndReadsPointLabels() throws Exception {
        Files.writeString(directory.resolve("integrations.yaml"), """
                flectonepulse:
                  enabled: false
                  message-dispatch: true
                siegewar:
                  enabled: false
                towny-war:
                  enabled: false
                """);
        Path localization = Files.createDirectory(directory.resolve("localization"));
        Files.writeString(localization.resolve("messages_en.yaml"), """
                points:
                  town-spawn:
                    label: 'Town spawn · {town}'
                  nation-spawn:
                    label: 'Capital · {nation}'
                commands:
                  reload-success: 'New settings loaded.'
                """);

        var settings = MapSettings.load(directory);
        assertFalse(settings.integrations().flectonePulseMessageDispatch());
        assertFalse(settings.integrations().siegeWarEnabled());
        assertFalse(settings.integrations().townyWarEnabled());
        assertEquals("Town spawn · {town}", settings.spawnPoints().get(SpawnType.TOWN).translations().get("en"));
        assertEquals("Capital · {nation}", settings.spawnPoints().get(SpawnType.NATION).translations().get("en"));
        assertEquals("New settings loaded.", settings.commandMessages().get(CommandMessage.RELOAD_SUCCESS));
    }

    @Test
    void resolvesCustomLayerKeysAndKeepsExistingLiteralNames() throws Exception {
        Files.writeString(directory.resolve("config.yaml"), "locale: ru\n");
        Path layers = directory.resolve("layers.yaml");
        Files.writeString(layers, """
                basic:
                  towns:
                    description:
                      name: map-labels.settlements
                custom:
                  residents:
                    source: owned-plots
                    description:
                      name: Custom resident plots
                  target-plots:
                    source: plot-types
                    types: [embassy, shop, arena]
                    description:
                      name: layers.target-plots.name
                """);
        Path localization = Files.createDirectory(directory.resolve("localization"));
        Files.writeString(localization.resolve("messages_ru.yaml"), "map-labels:\n  settlements: Поселения\n");
        Files.writeString(localization.resolve("messages_en.yaml"), "map-labels:\n  settlements: Settlements\n");

        MapSettings russian = MapSettings.load(directory);
        assertEquals("Поселения", russian.layers().get(TerritoryLayer.TOWNS).name());
        assertEquals(Map.of("ru", "Поселения", "en", "Settlements"), russian.layerTranslations().get(TerritoryLayer.TOWNS));
        assertEquals(Map.of(), russian.layerTranslations().get(TerritoryLayer.RESIDENTS));
        assertEquals("Целевые участки", russian.layerTranslations().get(TerritoryLayer.TARGET_PLOTS).get("ru"));
        assertEquals("Custom resident plots", russian.layers().get(TerritoryLayer.RESIDENTS).name());
        assertEquals("Целевые участки", russian.layers().get(TerritoryLayer.TARGET_PLOTS).name());
        var stored = YamlConfiguration.loadConfiguration(layers.toFile());
        assertEquals("map-labels.settlements", stored.getString("basic.towns.description.name"));
        assertEquals("layers.target-plots.name", stored.getString("custom.target-plots.description.name"));

        Files.writeString(directory.resolve("config.yaml"), "locale: en\n");
        assertEquals("Settlements", MapSettings.load(directory).layers().get(TerritoryLayer.TOWNS).name());
    }

    @Test
    void appliesExplicitOpacityAndEmbeddedHexAlpha() throws Exception {
        Path layers = directory.resolve("layers.yaml");
        Files.writeString(layers, """
                basic:
                  towns:
                    style:
                      line:
                        color: '#11223380'
                        width: 4
                        opacity: 0.25
                      fill:
                        color: '#44556666'
                        opacity: 0.4
                custom:
                  markets:
                    types: [market]
                    style:
                      fill:
                        color: '#44556666'
                """);

        var loaded = MapSettings.load(directory);
        var townsStyle = loaded.layers().get(TerritoryLayer.TOWNS);
        assertEquals(new LayerColor(0x112233, 0.25f), townsStyle.lineColor());
        assertEquals(4, townsStyle.lineWidth());
        assertEquals(new LayerColor(0x445566, 0.4f), townsStyle.fillColor());

        var marketsStyle = loaded.layers().get(new TerritoryLayer("markets", TerritoryLayer.Kind.PLOT_TYPES));
        assertEquals(new LayerColor(0x445566, 0.44f), marketsStyle.fillColor());
        assertEquals(0x66 / 255.0, MapSettings.embeddedOpacity("#44556666").orElseThrow(), 1e-6);
    }

    @Test
    void rejectsAnOpacityOutsideItsRange() throws Exception {
        Files.writeString(directory.resolve("layers.yaml"), """
                basic:
                  towns:
                    style:
                      fill:
                        opacity: 1.01
                """);

        assertThrows(IllegalArgumentException.class, () -> MapSettings.load(directory));
    }

    @Test
    void readsRelativePointIconsAndRejectsExternalUrls() throws Exception {
        Path layers = directory.resolve("layers.yaml");
        Files.writeString(layers, """
                basic:
                  towns:
                    points:
                      town-spawn:
                        icon: assets/icons/town.png
                        anchor-x: 12
                        width: 34
                        height: 34
                      outpost-spawn:
                        icon: ''
                custom:
                  places:
                    types: [bank]
                """);

        var settings = MapSettings.load(directory);
        assertEquals(Set.of("towns", "nations", "places"),
                settings.layers().keySet().stream().map(TerritoryLayer::key).collect(Collectors.toSet()));
        assertEquals("assets/icons/town.png", settings.spawnPoints().get(SpawnType.TOWN).icon());
        assertEquals(12, settings.spawnPoints().get(SpawnType.TOWN).anchorX());
        assertEquals(34, settings.spawnPoints().get(SpawnType.TOWN).width());
        assertEquals(34, settings.spawnPoints().get(SpawnType.TOWN).height());
        assertEquals(0, settings.spawnPoints().get(SpawnType.NATION).width());
        assertFalse(settings.spawnPoints().containsKey(SpawnType.OUTPOST));

        var stored = YamlConfiguration.loadConfiguration(layers.toFile());
        stored.set("basic.towns.points.town-spawn.icon", "//example.com/icon.png");
        stored.save(layers.toFile());
        assertThrows(IllegalArgumentException.class, () -> MapSettings.load(directory));
    }

    @Test
    void keepsBasicLayersAndAcceptsCustomTypesAndRoundedValues() throws Exception {
        Files.writeString(directory.resolve("layers.yaml"), """
                basic:
                  towns:
                    enabled: false
                custom:
                  production:
                    types: [Bank, farm]
                    description:
                      name: Production
                    map:
                      render-order: 45
                      height:
                        mode: extrude
                        level: -59.935
                        offset: 10.0
                    style:
                      color-source: nation
                      line:
                        opacity: 0.754
                      fill:
                        opacity: 0.125
                  market:
                    source: for-sale
                    description:
                      name: For Sale
                  war:
                    source: at-war
                    description:
                      name: At War
                  ruins:
                    source: ruined
                    description:
                      name: Ruins
                  peaceful:
                    source: neutral
                    description:
                      name: Neutral
                """);

        var settings = MapSettings.load(directory);
        var production = new TerritoryLayer("production", TerritoryLayer.Kind.PLOT_TYPES);
        var market = new TerritoryLayer("market", TerritoryLayer.Kind.FOR_SALE);
        var war = new TerritoryLayer("war", TerritoryLayer.Kind.AT_WAR);
        var ruins = new TerritoryLayer("ruins", TerritoryLayer.Kind.RUINED);
        var peaceful = new TerritoryLayer("peaceful", TerritoryLayer.Kind.NEUTRAL);
        assertEquals(Set.of(TerritoryLayer.TOWNS, TerritoryLayer.NATIONS, production, market, war, ruins, peaceful),
                settings.layers().keySet());
        var towns = settings.layers().get(TerritoryLayer.TOWNS);
        assertEquals(MapSettings.ColorSource.TOWN, towns.colorSource());
        assertEquals(10, towns.renderOrder());
        assertEquals(new LayerColor(0xFFFFFF, 1.0f), towns.lineColor());
        assertEquals(new LayerColor(0xFFFFFF, 0.21f), towns.fillColor());
        var nations = settings.layers().get(TerritoryLayer.NATIONS);
        assertEquals(MapSettings.ColorSource.NATION, nations.colorSource());
        assertEquals(20, nations.renderOrder());
        assertEquals(new LayerColor(0x0000FF, 1.0f), nations.lineColor());
        assertEquals(new LayerColor(0x0000FF, 0.25f), nations.fillColor());
        assertEquals(Set.of("bank", "farm"), settings.plotTypes().get(production));
        var style = settings.layers().get(production);
        assertEquals(0.75f, style.lineColor().opacity());
        assertEquals(0.13f, style.fillColor().opacity());
        assertEquals(-59.94f, style.yLevel());
        assertEquals(MapSettings.HeightMode.EXTRUDE, style.heightMode());
        assertEquals(10.0f, style.heightOffset());
        assertEquals(45, style.renderOrder());
        assertEquals("Production", style.name());
        assertEquals(MapSettings.ColorSource.NATION, style.colorSource());
    }

    @Test
    void excludesLayersByKindWithoutMutatingOriginal() throws Exception {
        MapSettings settings = MapSettings.load(directory);
        TerritoryLayer atWar = new TerritoryLayer("at-war", TerritoryLayer.Kind.AT_WAR);
        assertTrue(settings.layers().containsKey(atWar));
        assertTrue(settings.plotTypes().containsKey(atWar));
        assertTrue(settings.layerTranslations().containsKey(atWar));

        MapSettings filtered = settings.withoutLayerKind(TerritoryLayer.Kind.AT_WAR);
        assertFalse(filtered.layers().containsKey(atWar));
        assertFalse(filtered.plotTypes().containsKey(atWar));
        assertFalse(filtered.layerTranslations().containsKey(atWar));
        assertTrue(filtered.layers().containsKey(TerritoryLayer.TOWNS));
        assertTrue(settings.layers().containsKey(atWar));
    }

    @Test
    void readsMinTownBlocksAndMinResidents() throws Exception {
        Files.writeString(directory.resolve("config.yaml"), """
                min-town-blocks: 5
                min-residents: 3
                """);

        MapSettings settings = MapSettings.load(directory);
        assertEquals(5, settings.minTownBlocks());
        assertEquals(3, settings.minResidents());
    }
}
