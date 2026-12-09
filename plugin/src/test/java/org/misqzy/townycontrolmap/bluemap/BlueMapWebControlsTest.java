package org.misqzy.townycontrolmap.bluemap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.config.MapSettings.ColorSource;
import org.misqzy.townycontrolmap.config.MapSettings.HeightMode;
import org.misqzy.townycontrolmap.config.MapSettings.LayerColor;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.config.MapSettings.PointStyle;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

class BlueMapWebControlsTest {
    @Test
    void writesControlsSettingsWithTranslationsAndIconSizes(@TempDir Path tempDir) throws IOException {
        var customLayer = new TerritoryLayer("market", TerritoryLayer.Kind.FOR_SALE);
        var townStyle = new LayerStyle("Towns", false, 10, 15, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0xFFFFFF, 1), 2, new LayerColor(0xFFFFFF, 0.2f), "{town}", "",
                Map.of(), ColorSource.FIXED);
        var marketStyle = new LayerStyle("For Sale", true, 30, 40, HeightMode.FIXED, 64, 0, false,
                new LayerColor(0x00FF00, 1), 2, new LayerColor(0x00FF00, 0.2f), "{town}", "",
                Map.of(), ColorSource.FIXED);

        var layers = new LinkedHashMap<TerritoryLayer, LayerStyle>();
        layers.put(TerritoryLayer.TOWNS, townStyle);
        layers.put(customLayer, marketStyle);

        var settings = MapSettings.builder()
                .townsToolbarButton(true)
                .toolbarTranslations(Map.of("title", Map.of("en", "Towns Map", "ru", "Карта городов")))
                .layers(layers)
                .layerTranslations(Map.of(TerritoryLayer.TOWNS, Map.of("ru", "Города")))
                .groupTranslations(Map.of("basic", Map.of("ru", "Основные")))
                .spawnPoints(Map.of(
                        SpawnType.TOWN, new PointStyle("town.png", 12, 24, 24, 24, "{town}", Map.of()),
                        SpawnType.OUTPOST, new PointStyle("outpost.png", 8, 8, 0, 0, "{town}", Map.of())))
                .build();

        BlueMapWebControls.writeSettings(tempDir, settings);

        String content = Files.readString(tempDir.resolve("controls-settings.txt"));
        assertTrue(content.contains("&toolbar=true"));
        assertTrue(content.contains("&toolbar.title.en=Towns+Map"));
        assertTrue(content.contains("&toolbar.title.ru=%D0%9A%D0%B0%D1%80%D1%82%D0%B0+%D0%B3%D0%BE%D1%80%D0%BE%D0%B4%D0%BE%D0%B2"));
        assertTrue(content.contains("&layer.towny-control-map.towns=Towns"));
        assertTrue(content.contains("&group-of.towny-control-map.towns=basic"));
        assertTrue(content.contains("&render-order.towny-control-map.towns=15"));
        assertTrue(content.contains("&label.towny-control-map.towns.ru=%D0%93%D0%BE%D1%80%D0%BE%D0%B4%D0%B0"));
        assertTrue(content.contains("&group-of.towny-control-map.market=custom"));
        assertTrue(content.contains("&group.basic.ru=%D0%9E%D1%81%D0%BD%D0%BE%D0%B2%D0%BD%D1%8B%D0%B5"));
        assertTrue(content.contains("&point-width.town-spawn=24&point-height.town-spawn=24"));
        assertFalse(content.contains("outpost-spawn"));
    }
}
