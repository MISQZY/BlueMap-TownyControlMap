package org.misqzy.townycontrolmap.config;

import java.io.IOException;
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

import lombok.experimental.UtilityClass;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.misqzy.townycontrolmap.config.MapSettings.ColorSource;
import org.misqzy.townycontrolmap.config.MapSettings.HeightMode;
import org.misqzy.townycontrolmap.config.MapSettings.LayerColor;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.config.MapSettings.PointStyle;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

@UtilityClass
final class MapSettingsLoader {
    MapSettings load(Path directory) throws IOException, InvalidConfigurationException {
        var files = YamlSettingsFiles.load(directory);
        var config = files.layers();
        int interval = YamlConfigReader.integer(files.general(), "refresh-ticks", 1);
        int fullRescan = YamlConfigReader.integer(files.general(), "full-rescan-ticks", 1);
        int entriesPerTick = YamlConfigReader.integer(files.general(), "snapshot-entries-per-tick", 1);
        int budgetMillis = YamlConfigReader.integer(files.general(), "snapshot-budget-millis", 1);
        Set<String> ignoredWorlds = readTypes(files.general(), "ignored-worlds");
        Set<String> ignoredTowns = readTypes(files.general(), "ignored-towns");
        int minTownBlocks = YamlConfigReader.integer(files.general(), "min-town-blocks", -1);
        int minResidents = YamlConfigReader.integer(files.general(), "min-residents", -1);
        int residentLimit = YamlConfigReader.integer(config, "resident-list-limit", 0);

        Map<TerritoryLayer, Set<String>> plotTypes = new HashMap<>();
        var enabledLayers = new LinkedHashMap<TerritoryLayer, String>();
        TerritoryLayer.BASIC.forEach(layer -> enabledLayers.put(layer, "basic." + layer.key()));
        loadCustomLayers(config, enabledLayers, plotTypes);

        var translationKeys = collectTranslationKeys(config, files.messages(), enabledLayers);
        var translations = YamlSettingsFiles.translations(directory, translationKeys);

        var styles = new LinkedHashMap<TerritoryLayer, LayerStyle>();
        var layerTranslations = new HashMap<TerritoryLayer, Map<String, String>>();
        enabledLayers.forEach((layer, path) -> {
            String messagesPath = "layers." + messageKey(files.messages(), layer);
            var popups = config.contains(path + ".description.popup", true)
                    ? Map.<String, String>of() : translations.getOrDefault(messagesPath + ".popup", Map.of());
            var labelTranslations = config.contains(path + ".description.marker-label", true)
                    ? Map.<String, String>of() : translations.getOrDefault(messagesPath + ".marker-label", Map.of());
            styles.put(layer, readStyle(config, files.messages(), path, messagesPath, popups, labelTranslations));
            layerTranslations.put(layer, translations.getOrDefault(
                    YamlConfigReader.string(config, path + ".description.name"), Map.of()));
        });

        boolean townsToolbarButton = YamlConfigReader.bool(config, "basic.towns.map.toolbar-button");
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

    private void loadCustomLayers(YamlConfiguration config, Map<TerritoryLayer, String> enabledLayers,
                                  Map<TerritoryLayer, Set<String>> plotTypes) {
        if (!config.contains("custom", true)) {
            return;
        }
        var custom = config.getConfigurationSection("custom");
        if (custom == null) {
            throw YamlConfigReader.invalid("custom", "a section of layer definitions");
        }
        for (String id : custom.getKeys(false)) {
            String path = "custom." + id;
            if (!id.matches("[a-z0-9][a-z0-9_-]*")
                    || TerritoryLayer.BASIC.stream().anyMatch(layer -> layer.key().equals(id))
                    || !config.isConfigurationSection(path)) {
                throw YamlConfigReader.invalid(path, "a custom layer with a unique lowercase identifier");
            }
            String source = config.contains(path + ".source")
                    ? YamlConfigReader.string(config, path + ".source") : "plot-types";
            var kind = switch (source) {
                case "plot-types" -> TerritoryLayer.Kind.PLOT_TYPES;
                case "owned-plots" -> TerritoryLayer.Kind.OWNED_PLOTS;
                case "for-sale" -> TerritoryLayer.Kind.FOR_SALE;
                case "at-war" -> TerritoryLayer.Kind.AT_WAR;
                case "ruined" -> TerritoryLayer.Kind.RUINED;
                case "neutral" -> TerritoryLayer.Kind.NEUTRAL;
                default -> throw YamlConfigReader.invalid(path + ".source",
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

    private Set<String> collectTranslationKeys(ConfigurationSection config, ConfigurationSection messages,
                                               Map<TerritoryLayer, String> enabledLayers) {
        var translationKeys = new HashSet<String>();
        enabledLayers.forEach((layer, path) -> {
            translationKeys.add(YamlConfigReader.string(config, path + ".description.name"));
            String msgKey = messageKey(messages, layer);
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
        return translationKeys;
    }

    private Map<SpawnType, PointStyle> pointStyles(ConfigurationSection config, ConfigurationSection messages,
                                                   Map<String, Map<String, String>> translations) {
        var points = new EnumMap<SpawnType, PointStyle>(SpawnType.class);
        for (SpawnType type : SpawnType.values()) {
            String layer = type == SpawnType.NATION ? TerritoryLayer.NATIONS.key() : TerritoryLayer.TOWNS.key();
            String path = "basic." + layer + ".points." + type.key();
            if (!config.contains(path + ".icon")) {
                continue;
            }
            String icon = YamlConfigReader.string(config, path + ".icon").strip();
            if (icon.isEmpty()) {
                continue;
            }
            if (!relativeIconPath(icon)) {
                throw YamlConfigReader.invalid(path + ".icon", "a path relative to the BlueMap web root");
            }
            String key = pointLabelKey(type);
            int width = config.contains(path + ".width", true) ? YamlConfigReader.integer(config, path + ".width", 1) : 0;
            int height = config.contains(path + ".height", true) ? YamlConfigReader.integer(config, path + ".height", 1) : 0;
            points.put(type, new PointStyle(icon,
                    YamlConfigReader.integer(config, path + ".anchor-x", 0),
                    YamlConfigReader.integer(config, path + ".anchor-y", 0),
                    width, height,
                    YamlConfigReader.string(messages, key),
                    translations.getOrDefault(key, Map.of())));
        }
        return Map.copyOf(points);
    }

    private String pointLabelKey(SpawnType type) {
        return "points." + type.key() + ".label";
    }

    private boolean relativeIconPath(String value) {
        try {
            URI uri = URI.create(value);
            String path = uri.getPath();
            return !uri.isAbsolute() && uri.getRawAuthority() == null && path != null && !path.isBlank()
                    && !path.startsWith("/") && !path.contains("\\") && !Arrays.asList(path.split("/")).contains("..");
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private String messageKey(ConfigurationSection messages, TerritoryLayer layer) {
        String specific = "layers." + layer.key();
        if (messages.contains(specific + ".popup", true) || messages.contains(specific + ".marker-label", true)) {
            return layer.key();
        }
        return presetKey(layer);
    }

    private String presetKey(TerritoryLayer layer) {
        return switch (layer.kind()) {
            case TOWNS, NATIONS -> layer.key();
            case OWNED_PLOTS -> TerritoryLayer.RESIDENTS.key();
            case PLOT_TYPES, FOR_SALE, AT_WAR, RUINED, NEUTRAL -> TerritoryLayer.TARGET_PLOTS.key();
        };
    }

    private Set<String> readTypes(ConfigurationSection config, String path) {
        var value = config.get(path);
        if (value != null && !(value instanceof List<?>)) {
            throw YamlConfigReader.invalid(path, "a list of plot type names");
        }
        var entries = value instanceof List<?> list ? list : List.of();
        var types = new HashSet<String>();
        for (Object entry : entries) {
            if (!(entry instanceof String type) || type.isBlank()) {
                throw YamlConfigReader.invalid(path, "a list of plot type names");
            }
            types.add(type.strip().toLowerCase(Locale.ROOT));
        }
        return Set.copyOf(types);
    }

    private LayerStyle readStyle(ConfigurationSection config, ConfigurationSection messages, String path,
                                 String messagesPath, Map<String, String> popupTranslations,
                                 Map<String, String> labelTranslations) {
        String map = path + ".map";
        String height = map + ".height";
        String style = path + ".style";
        String description = path + ".description";
        return new LayerStyle(
                translatedName(config, messages, description + ".name"),
                YamlConfigReader.bool(config, map + ".hidden-by-default"),
                YamlConfigReader.integer(config, map + ".sorting", Integer.MIN_VALUE),
                YamlConfigReader.integer(config, map + ".render-order", Integer.MIN_VALUE),
                heightMode(config, height + ".mode"),
                YamlConfigReader.finiteFloat(config, height + ".level"),
                YamlConfigReader.finiteFloat(config, height + ".offset"),
                YamlConfigReader.bool(config, map + ".depth-test"),
                color(config, style + ".line"),
                YamlConfigReader.integer(config, style + ".line.width", 0),
                color(config, style + ".fill"),
                text(config, messages, description, messagesPath, "marker-label"),
                text(config, messages, description, messagesPath, "popup"),
                popupTranslations,
                labelTranslations,
                colorSource(config, style + ".color-source")
        );
    }

    private String translatedName(ConfigurationSection config, ConfigurationSection messages, String path) {
        String key = YamlConfigReader.string(config, path);
        Object translation = messages.get(key);
        if (translation == null) {
            // Older configurations can have a literal layer name.
            return key;
        }
        return YamlConfigReader.string(messages, key);
    }

    private String text(ConfigurationSection layers, ConfigurationSection messages, String path,
                        String messagesPath, String field) {
        String key = path + "." + field;
        return layers.contains(key, true)
                ? YamlConfigReader.string(layers, key)
                : YamlConfigReader.string(messages, messagesPath + "." + field);
    }

    private ColorSource colorSource(ConfigurationSection config, String path) {
        return switch (YamlConfigReader.string(config, path)) {
            case "fixed" -> ColorSource.FIXED;
            case "town" -> ColorSource.TOWN;
            case "nation" -> ColorSource.NATION;
            case "owner" -> ColorSource.OWNER;
            default -> throw YamlConfigReader.invalid(path, "fixed, town, nation or owner");
        };
    }

    private HeightMode heightMode(ConfigurationSection config, String path) {
        return switch (YamlConfigReader.string(config, path)) {
            case "spawn" -> HeightMode.SPAWN;
            case "fixed" -> HeightMode.FIXED;
            case "extrude" -> HeightMode.EXTRUDE;
            default -> throw YamlConfigReader.invalid(path, "spawn, fixed or extrude");
        };
    }

    private LayerColor color(ConfigurationSection config, String path) {
        String colorPath = path + ".color";
        String value = YamlConfigReader.string(config, colorPath);
        double embedded = embeddedOpacity(value)
                .orElseThrow(() -> YamlConfigReader.invalid(colorPath, "a color in #RRGGBB or #RRGGBBAA format"));
        String opacityPath = path + ".opacity";
        int rgb = Integer.parseInt(value.substring(1, 7), 16);
        Object opacityValue = config.get(opacityPath);
        if (opacityValue == null) {
            return new LayerColor(rgb, YamlConfigReader.round(embedded));
        }
        if (!(opacityValue instanceof Number number)
                || !(number.doubleValue() >= 0.0 && number.doubleValue() <= 1.0)) {
            throw YamlConfigReader.invalid(opacityPath, "a number from 0 to 1");
        }
        return new LayerColor(rgb, YamlConfigReader.round(number.doubleValue()));
    }

    OptionalDouble embeddedOpacity(Object value) {
        if (!(value instanceof String text) || !text.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(text.length() == 9 ? Integer.parseInt(text.substring(7), 16) / 255.0 : 1.0);
    }
}
