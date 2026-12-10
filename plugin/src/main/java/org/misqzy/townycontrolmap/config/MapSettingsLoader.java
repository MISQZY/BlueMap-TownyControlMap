package org.misqzy.townycontrolmap.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import lombok.experimental.UtilityClass;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

@UtilityClass
final class MapSettingsLoader {
    private static final Set<String> PRESET_EXCLUDED_KEYS = Set.of("source", "types", "description.name");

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
            styles.put(layer, LayerStyleReader.readStyle(
                    config, files.messages(), path, messagesPath, popups, labelTranslations));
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
                LayerStyleReader.pointStyles(config, files.messages(), translations),
                CommandMessage.load(files.messages()),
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
            var defaults = config.getDefaults();
            var preset = defaults == null ? null : defaults.getConfigurationSection("custom." + presetKey(layer));
            if (preset != null) {
                preset.getValues(true).forEach((key, value) -> {
                    if (!(value instanceof ConfigurationSection)
                            && !PRESET_EXCLUDED_KEYS.contains(key)
                            && !config.contains(path + "." + key)) {
                        config.addDefault(path + "." + key, value);
                    }
                });
            }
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
            translationKeys.add(LayerStyleReader.pointLabelKey(type));
        }
        return translationKeys;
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
}
