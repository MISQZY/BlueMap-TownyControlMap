package org.misqzy.townycontrolmap.config;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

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

    public MapSettings withoutLayerKind(TerritoryLayer.Kind kind) {
        if (layers.keySet().stream().noneMatch(layer -> layer.kind() == kind)) {
            return this;
        }
        var filteredLayers = new LinkedHashMap<TerritoryLayer, LayerStyle>();
        layers.forEach((layer, style) -> {
            if (layer.kind() != kind) {
                filteredLayers.put(layer, style);
            }
        });
        var filteredPlotTypes = new HashMap<TerritoryLayer, Set<String>>();
        plotTypes.forEach((layer, types) -> {
            if (layer.kind() != kind) {
                filteredPlotTypes.put(layer, types);
            }
        });
        var filteredTranslations = new HashMap<TerritoryLayer, Map<String, String>>();
        layerTranslations.forEach((layer, translations) -> {
            if (layer.kind() != kind) {
                filteredTranslations.put(layer, translations);
            }
        });
        return new MapSettings(refreshTicks, fullRescanTicks, snapshotEntriesPerTick, snapshotBudgetMillis,
                residentListLimit, minTownBlocks, minResidents, ignoredWorlds, ignoredTowns,
                Map.copyOf(filteredPlotTypes), Map.copyOf(filteredLayers), townsToolbarButton,
                Map.copyOf(filteredTranslations), integrations, groupTranslations, toolbarTranslations,
                spawnPoints, commandMessages, plotTypeLabels, plotTypeTranslations);
    }

    public static MapSettings load(Path directory) throws IOException, InvalidConfigurationException {
        var files = YamlSettingsFiles.load(directory);
        var config = files.layers();
        int interval = integer(files.general(), "refresh-ticks", 1);
        int fullRescan = integer(files.general(), "full-rescan-ticks", 1);
        int entriesPerTick = integer(files.general(), "snapshot-entries-per-tick", 1);
        int budgetMillis = integer(files.general(), "snapshot-budget-millis", 1);
        Set<String> ignoredWorlds = readTypes(files.general(), "ignored-worlds");
        Set<String> ignoredTowns = readTypes(files.general(), "ignored-towns");
        int minTownBlocks = integer(files.general(), "min-town-blocks", -1);
        int minResidents = integer(files.general(), "min-residents", -1);
        int residentLimit = integer(config, "resident-list-limit", 0);
        Map<TerritoryLayer, Set<String>> plotTypes = new HashMap<>();
        var styles = new LinkedHashMap<TerritoryLayer, LayerStyle>();
        var enabledLayers = new LinkedHashMap<TerritoryLayer, String>();
        var translationKeys = new HashSet<String>();
        TerritoryLayer.BASIC.forEach(layer -> enabledLayers.put(layer, "basic." + layer.key()));
        if (config.contains("custom", true)) {
            var custom = config.getConfigurationSection("custom");
            if (custom == null) {
                throw invalid("custom", "a section of layer definitions");
            }
            for (String id : custom.getKeys(false)) {
                String path = "custom." + id;
                if (!id.matches("[a-z0-9][a-z0-9_-]*") || TerritoryLayer.BASIC.stream().anyMatch(layer -> layer.key().equals(id))
                        || !config.isConfigurationSection(path)) {
                    throw invalid(path, "a custom layer with a unique lowercase identifier");
                }
                String source = config.contains(path + ".source") ? string(config, path + ".source") : "plot-types";
                var kind = switch (source) {
                    case "plot-types" -> TerritoryLayer.Kind.PLOT_TYPES;
                    case "owned-plots" -> TerritoryLayer.Kind.OWNED_PLOTS;
                    case "for-sale" -> TerritoryLayer.Kind.FOR_SALE;
                    case "at-war" -> TerritoryLayer.Kind.AT_WAR;
                    case "ruined" -> TerritoryLayer.Kind.RUINED;
                    case "neutral" -> TerritoryLayer.Kind.NEUTRAL;
                    default -> throw invalid(path + ".source",
                            "plot-types, owned-plots, for-sale, at-war, ruined or neutral");
                };
                var layer = new TerritoryLayer(id, kind);
                var preset = config.getDefaults().getConfigurationSection("custom." + presetKey(layer));
                preset.getValues(true).forEach((key, value) -> {
                    if (!(value instanceof ConfigurationSection)
                            && !Set.of("source", "types", "description.name").contains(key)
                            && !config.contains(path + "." + key)) {
                        config.addDefault(path + "." + key, value);
                    }
                });
                if (!config.contains(path + ".description.name")) {
                    config.addDefault(path + ".description.name", id);
                }
                enabledLayers.put(layer, path);
                plotTypes.put(layer, readTypes(config, path + ".types"));
            }
        }
        enabledLayers.forEach((layer, path) -> {
            translationKeys.add(string(config, path + ".description.name"));
            String msgKey = messageKey(files.messages(), layer);
            if (!config.contains(path + ".description.popup", true)) {
                translationKeys.add("layers." + msgKey + ".popup");
            }
            if (!config.contains(path + ".description.marker-label", true)) {
                translationKeys.add("layers." + msgKey + ".marker-label");
            }
        });
        translationKeys.addAll(Set.of("groups.basic", "groups.custom", "toolbar.hide", "toolbar.show"));
        for (SpawnType type : SpawnType.values()) {
            translationKeys.add(pointLabelKey(type));
        }
        var translations = YamlSettingsFiles.translations(directory, translationKeys);
        var layerTranslations = new HashMap<TerritoryLayer, Map<String, String>>();
        enabledLayers.forEach((layer, path) -> {
            String messagesPath = "layers." + messageKey(files.messages(), layer);
            var popups = config.contains(path + ".description.popup", true)
                    ? Map.<String, String>of() : translations.getOrDefault(messagesPath + ".popup", Map.of());
            var labelTranslations = config.contains(path + ".description.marker-label", true)
                    ? Map.<String, String>of() : translations.getOrDefault(messagesPath + ".marker-label", Map.of());
            styles.put(layer, readStyle(config, files.messages(), path, messagesPath, popups, labelTranslations));
            layerTranslations.put(layer, translations.getOrDefault(string(config, path + ".description.name"), Map.of()));
        });
        boolean townsToolbarButton = bool(config, "basic.towns.map.toolbar-button");
        return new MapSettings(interval, fullRescan, entriesPerTick, budgetMillis, residentLimit,
                minTownBlocks, minResidents, ignoredWorlds, ignoredTowns,
                Map.copyOf(plotTypes), Map.copyOf(styles), townsToolbarButton,
                Map.copyOf(layerTranslations), IntegrationSettings.load(files.integrations()),
                Map.of("basic", translations.getOrDefault("groups.basic", Map.of()),
                        "custom", translations.getOrDefault("groups.custom", Map.of())),
                Map.of("hide", translations.getOrDefault("toolbar.hide", Map.of()),
                        "show", translations.getOrDefault("toolbar.show", Map.of())),
                pointStyles(config, files.messages(), translations), CommandMessage.load(files.messages()),
                YamlSettingsFiles.sectionEntries(files.messages().getConfigurationSection("plot-types")),
                YamlSettingsFiles.plotTypeTranslations(directory));
    }

    private static Map<SpawnType, PointStyle> pointStyles(ConfigurationSection config, ConfigurationSection messages,
                                                       Map<String, Map<String, String>> translations) {
        var points = new EnumMap<SpawnType, PointStyle>(SpawnType.class);
        for (SpawnType type : SpawnType.values()) {
            String layer = type == SpawnType.NATION ? TerritoryLayer.NATIONS.key() : TerritoryLayer.TOWNS.key();
            String path = "basic." + layer + ".points." + type.key();
            if (!config.contains(path + ".icon")) {
                continue;
            }
            String icon = string(config, path + ".icon").strip();
            if (icon.isEmpty()) {
                continue;
            }
            if (!relativeIconPath(icon)) {
                throw invalid(path + ".icon", "a path relative to the BlueMap web root");
            }
            String key = pointLabelKey(type);
            int width = config.contains(path + ".width", true) ? integer(config, path + ".width", 1) : 0;
            int height = config.contains(path + ".height", true) ? integer(config, path + ".height", 1) : 0;
            points.put(type, new PointStyle(icon, integer(config, path + ".anchor-x", 0), integer(config, path + ".anchor-y", 0),
                    width, height, string(messages, key), translations.getOrDefault(key, Map.of())));
        }
        return Map.copyOf(points);
    }

    private static String pointLabelKey(SpawnType type) {
        return "points." + type.key() + ".label";
    }

    private static boolean relativeIconPath(String value) {
        try {
            URI uri = URI.create(value);
            String path = uri.getPath();
            return !uri.isAbsolute() && uri.getRawAuthority() == null && path != null && !path.isBlank()
                    && !path.startsWith("/") && !path.contains("\\") && !Arrays.asList(path.split("/")).contains("..");
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static String messageKey(ConfigurationSection messages, TerritoryLayer layer) {
        String specific = "layers." + layer.key();
        if (messages.contains(specific + ".popup", true) || messages.contains(specific + ".marker-label", true)) {
            return layer.key();
        }
        return presetKey(layer);
    }

    private static String presetKey(TerritoryLayer layer) {
        return switch (layer.kind()) {
            case TOWNS, NATIONS -> layer.key();
            case OWNED_PLOTS -> TerritoryLayer.RESIDENTS.key();
            case PLOT_TYPES, FOR_SALE, AT_WAR, RUINED, NEUTRAL -> TerritoryLayer.TARGET_PLOTS.key();
        };
    }

    private static Set<String> readTypes(ConfigurationSection config, String path) {
        var value = config.get(path);
        if (value != null && !(value instanceof List<?>)) {
            throw invalid(path, "a list of plot type names");
        }
        var entries = value instanceof List<?> list ? list : List.of();
        var types = new HashSet<String>();
        for (Object entry : entries) {
            if (!(entry instanceof String type) || type.isBlank()) {
                throw invalid(path, "a list of plot type names");
            }
            types.add(type.strip().toLowerCase(Locale.ROOT));
        }
        return Set.copyOf(types);
    }

    private static LayerStyle readStyle(ConfigurationSection config, ConfigurationSection messages, String path, String messagesPath,
                                        Map<String, String> popupTranslations, Map<String, String> labelTranslations) {
        String map = path + ".map";
        String height = map + ".height";
        String style = path + ".style";
        String description = path + ".description";
        return new LayerStyle(
                translatedName(config, messages, description + ".name"),
                bool(config, map + ".hidden-by-default"),
                integer(config, map + ".sorting", Integer.MIN_VALUE),
                integer(config, map + ".render-order", Integer.MIN_VALUE),
                heightMode(config, height + ".mode"),
                finiteFloat(config, height + ".level"),
                finiteFloat(config, height + ".offset"),
                bool(config, map + ".depth-test"),
                color(config, style + ".line"),
                integer(config, style + ".line.width", 0),
                color(config, style + ".fill"),
                text(config, messages, description, messagesPath, "marker-label"),
                text(config, messages, description, messagesPath, "popup"),
                popupTranslations,
                labelTranslations,
                colorSource(config, style + ".color-source")
        );
    }

    private static String translatedName(ConfigurationSection config, ConfigurationSection messages, String path) {
        String key = string(config, path);
        Object translation = messages.get(key);
        if (translation == null) {
            // Older configurations can have a literal layer name.
            return key;
        }
        return string(messages, key);
    }

    private static String text(ConfigurationSection layers, ConfigurationSection messages, String path,
                               String messagesPath, String field) {
        String key = path + "." + field;
        return layers.contains(key, true) ? string(layers, key) : string(messages, messagesPath + "." + field);
    }

    private static ColorSource colorSource(ConfigurationSection config, String path) {
        return switch (string(config, path)) {
            case "fixed" -> ColorSource.FIXED;
            case "town" -> ColorSource.TOWN;
            case "nation" -> ColorSource.NATION;
            case "owner" -> ColorSource.OWNER;
            default -> throw invalid(path, "fixed, town, nation or owner");
        };
    }

    private static HeightMode heightMode(ConfigurationSection config, String path) {
        return switch (string(config, path)) {
            case "spawn" -> HeightMode.SPAWN;
            case "fixed" -> HeightMode.FIXED;
            case "extrude" -> HeightMode.EXTRUDE;
            default -> throw invalid(path, "spawn, fixed or extrude");
        };
    }

    private static float finiteFloat(ConfigurationSection config, String path) {
        if (config.get(path) instanceof Number number && Float.isFinite(number.floatValue())) {
            return round(number.doubleValue());
        }
        throw invalid(path, "a finite number");
    }

    private static int integer(ConfigurationSection config, String path, int minimum) {
        if (config.get(path) instanceof Integer value && value >= minimum) {
            return value;
        }
        throw invalid(path, "an integer >= " + minimum);
    }

    private static boolean bool(ConfigurationSection config, String path) {
        if (config.get(path) instanceof Boolean value) {
            return value;
        }
        throw invalid(path, "a boolean");
    }

    private static String string(ConfigurationSection config, String path) {
        if (config.get(path) instanceof String value) {
            return value;
        }
        throw invalid(path, "a string");
    }

    private static LayerColor color(ConfigurationSection config, String path) {
        String colorPath = path + ".color";
        String value = string(config, colorPath);
        double embedded = embeddedOpacity(value)
                .orElseThrow(() -> invalid(colorPath, "a color in #RRGGBB or #RRGGBBAA format"));
        String opacityPath = path + ".opacity";
        int rgb = Integer.parseInt(value.substring(1, 7), 16);
        Object opacityValue = config.get(opacityPath);
        if (opacityValue == null) {
            return new LayerColor(rgb, round(embedded));
        }
        if (!(opacityValue instanceof Number number)
                || !(number.doubleValue() >= 0.0 && number.doubleValue() <= 1.0)) {
            throw invalid(opacityPath, "a number from 0 to 1");
        }
        return new LayerColor(rgb, round(number.doubleValue()));
    }

    private static float round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).floatValue();
    }

    static OptionalDouble embeddedOpacity(Object value) {
        if (!(value instanceof String text) || !text.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(text.length() == 9 ? Integer.parseInt(text.substring(7), 16) / 255.0 : 1.0);
    }

    private static IllegalArgumentException invalid(String path, String expected) {
        return new IllegalArgumentException(path + " must be " + expected);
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
