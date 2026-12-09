package org.misqzy.townycontrolmap.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

import lombok.Builder;
import org.bukkit.configuration.InvalidConfigurationException;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

@Builder(toBuilder = true)
public record MapSettings(int refreshTicks, int fullRescanTicks, int snapshotEntriesPerTick, int snapshotBudgetMillis, int residentListLimit,
                          int minTownBlocks, int minResidents,
                          Set<String> ignoredWorlds, Set<String> ignoredTowns,
                          Map<TerritoryLayer, Set<String>> plotTypes,
                          Map<TerritoryLayer, LayerStyle> layers, boolean townsToolbarButton,
                          Map<TerritoryLayer, Map<String, String>> layerTranslations, IntegrationSettings integrations,
                          Map<String, Map<String, String>> groupTranslations,
                          Map<String, Map<String, String>> toolbarTranslations, Map<SpawnType, PointStyle> spawnPoints,
                          Map<CommandMessage, String> commandMessages,
                          Map<String, String> plotTypeLabels,
                          Map<String, Map<String, String>> plotTypeTranslations) {
    public MapSettings(int refreshTicks, int fullRescanTicks, int snapshotEntriesPerTick, int snapshotBudgetMillis, int residentListLimit,
                       Set<String> ignoredWorlds, Set<String> ignoredTowns,
                       Map<TerritoryLayer, Set<String>> plotTypes,
                       Map<TerritoryLayer, LayerStyle> layers, boolean townsToolbarButton,
                       Map<TerritoryLayer, Map<String, String>> layerTranslations, IntegrationSettings integrations,
                       Map<String, Map<String, String>> groupTranslations,
                       Map<String, Map<String, String>> toolbarTranslations, Map<SpawnType, PointStyle> spawnPoints,
                       Map<CommandMessage, String> commandMessages,
                       Map<String, String> plotTypeLabels,
                       Map<String, Map<String, String>> plotTypeTranslations) {
        this(refreshTicks, fullRescanTicks, snapshotEntriesPerTick, snapshotBudgetMillis, residentListLimit,
                0, 0, ignoredWorlds, ignoredTowns, plotTypes, layers, townsToolbarButton, layerTranslations,
                integrations, groupTranslations, toolbarTranslations, spawnPoints, commandMessages,
                plotTypeLabels, plotTypeTranslations);
    }

    public MapSettings(int refreshTicks, int fullRescanTicks, int snapshotEntriesPerTick, int snapshotBudgetMillis, int residentListLimit,
                       Set<String> ignoredWorlds, Set<String> ignoredTowns,
                       Map<TerritoryLayer, Set<String>> plotTypes,
                       Map<TerritoryLayer, LayerStyle> layers, boolean townsToolbarButton,
                       Map<TerritoryLayer, Map<String, String>> layerTranslations, IntegrationSettings integrations,
                       Map<String, Map<String, String>> groupTranslations,
                       Map<String, Map<String, String>> toolbarTranslations, Map<SpawnType, PointStyle> spawnPoints,
                       Map<CommandMessage, String> commandMessages) {
        this(refreshTicks, fullRescanTicks, snapshotEntriesPerTick, snapshotBudgetMillis, residentListLimit,
                ignoredWorlds, ignoredTowns, plotTypes, layers, townsToolbarButton, layerTranslations, integrations,
                groupTranslations, toolbarTranslations, spawnPoints, commandMessages, Map.of(), Map.of());
    }

    public MapSettings(int refreshTicks, int fullRescanTicks, int snapshotEntriesPerTick, int snapshotBudgetMillis, int residentListLimit,
                       Map<TerritoryLayer, Set<String>> plotTypes,
                       Map<TerritoryLayer, LayerStyle> layers, boolean townsToolbarButton,
                       Map<TerritoryLayer, Map<String, String>> layerTranslations, IntegrationSettings integrations,
                       Map<String, Map<String, String>> groupTranslations,
                       Map<String, Map<String, String>> toolbarTranslations, Map<SpawnType, PointStyle> spawnPoints,
                       Map<CommandMessage, String> commandMessages) {
        this(refreshTicks, fullRescanTicks, snapshotEntriesPerTick, snapshotBudgetMillis, residentListLimit,
                Set.of(), Set.of(), plotTypes, layers, townsToolbarButton, layerTranslations, integrations,
                groupTranslations, toolbarTranslations, spawnPoints, commandMessages);
    }

    public static MapSettings load(Path directory) throws IOException, InvalidConfigurationException {
        return MapSettingsLoader.load(directory);
    }

    static OptionalDouble embeddedOpacity(Object value) {
        return LayerStyleReader.embeddedOpacity(value);
    }

    public MapSettings withoutLayerKind(TerritoryLayer.Kind kind) {
        if (layers.keySet().stream().noneMatch(layer -> layer.kind() == kind)) {
            return this;
        }
        return new MapSettings(refreshTicks, fullRescanTicks, snapshotEntriesPerTick, snapshotBudgetMillis,
                residentListLimit, minTownBlocks, minResidents, ignoredWorlds, ignoredTowns,
                filterByKind(plotTypes, kind, new HashMap<>()),
                filterByKind(layers, kind, new LinkedHashMap<>()),
                townsToolbarButton,
                filterByKind(layerTranslations, kind, new HashMap<>()),
                integrations, groupTranslations, toolbarTranslations,
                spawnPoints, commandMessages, plotTypeLabels, plotTypeTranslations);
    }

    private static <V> Map<TerritoryLayer, V> filterByKind(Map<TerritoryLayer, V> source,
                                                           TerritoryLayer.Kind excluded,
                                                           Map<TerritoryLayer, V> target) {
        source.forEach((layer, value) -> {
            if (layer.kind() != excluded) {
                target.put(layer, value);
            }
        });
        return Map.copyOf(target);
    }

    public enum HeightMode { SPAWN, FIXED, EXTRUDE }

    public enum ColorSource { FIXED, TOWN, NATION, OWNER }

    public record LayerColor(int rgb, float opacity) {}

    public record PointStyle(String icon, int anchorX, int anchorY, int width, int height,
                             String label, Map<String, String> translations) {
        public PointStyle(String icon, int anchorX, int anchorY, String label, Map<String, String> translations) {
            this(icon, anchorX, anchorY, 0, 0, label, translations);
        }
    }

    public record LayerStyle(String name, boolean hidden, int sorting, int renderOrder, HeightMode heightMode, float yLevel,
                             float heightOffset, boolean depthTest,
                             LayerColor lineColor, int lineWidth, LayerColor fillColor, String label, String popup,
                             Map<String, String> popupTranslations, Map<String, String> labelTranslations,
                             ColorSource colorSource) {
        public LayerStyle(String name, boolean hidden, int sorting, int renderOrder, HeightMode heightMode, float yLevel,
                          float heightOffset, boolean depthTest, LayerColor lineColor, int lineWidth,
                          LayerColor fillColor, String label, String popup, Map<String, String> popupTranslations,
                          ColorSource colorSource) {
            this(name, hidden, sorting, renderOrder, heightMode, yLevel, heightOffset, depthTest, lineColor,
                    lineWidth, fillColor, label, popup, popupTranslations, Map.of(), colorSource);
        }
    }
}
