package org.misqzy.townycontrolmap.config;

import java.net.URI;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalDouble;

import lombok.experimental.UtilityClass;
import org.bukkit.configuration.ConfigurationSection;
import org.misqzy.townycontrolmap.config.MapSettings.ColorSource;
import org.misqzy.townycontrolmap.config.MapSettings.HeightMode;
import org.misqzy.townycontrolmap.config.MapSettings.LayerColor;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.config.MapSettings.PointStyle;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

@UtilityClass
final class LayerStyleReader {
    Map<SpawnType, PointStyle> pointStyles(ConfigurationSection config, ConfigurationSection messages,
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

    String pointLabelKey(SpawnType type) {
        return "points." + type.key() + ".label";
    }

    LayerStyle readStyle(ConfigurationSection config, ConfigurationSection messages, String path,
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

    OptionalDouble embeddedOpacity(Object value) {
        if (!(value instanceof String text) || !text.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(text.length() == 9 ? Integer.parseInt(text.substring(7), 16) / 255.0 : 1.0);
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
}
