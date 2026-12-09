package org.misqzy.townycontrolmap.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.misqzy.townycontrolmap.core.TerritoryLayer;

record YamlSettingsFiles(YamlConfiguration general, YamlConfiguration layers, YamlConfiguration messages,
                         YamlConfiguration integrations) {
    private static final String GENERAL_FILE = "config.yaml";
    private static final String LAYERS_FILE = "layers.yaml";
    private static final String LOCALE_CODE = "[a-z]{2,3}(?:_[a-z0-9]{2,8})*";
    private static final Pattern LOCALE_FILE = Pattern.compile("messages_(" + LOCALE_CODE + ")\\.yaml");

    static YamlSettingsFiles load(Path directory) throws IOException, InvalidConfigurationException {
        Files.createDirectories(directory);
        var english = bundled("localization/messages_en.yaml");
        var general = loadFile(directory, GENERAL_FILE);
        var layers = loadFile(directory, LAYERS_FILE);
        installBasicLayerDefaults(directory.resolve(LAYERS_FILE), layers);
        var integrations = loadFile(directory, "integrations.yaml");
        var messages = loadMessages(directory, general, english);
        return new YamlSettingsFiles(general, layers, messages, integrations);
    }

    private static YamlConfiguration loadFile(Path directory, String name)
            throws IOException, InvalidConfigurationException {
        Path path = directory.resolve(name);
        var defaults = bundled(name);
        if (Files.notExists(path)) {
            writeFile(path, defaults.saveToString());
        }

        var loaded = new YamlConfiguration();
        loaded.load(path.toFile());
        loaded.setDefaults(defaults);
        return loaded;
    }

    private static void installBasicLayerDefaults(Path path, YamlConfiguration layers) throws IOException {
        boolean updated = false;
        for (TerritoryLayer layer : TerritoryLayer.BASIC) {
            String prefix = "basic." + layer.key();
            var defaults = layers.getDefaults().getConfigurationSection(prefix);
            for (var entry : defaults.getValues(true).entrySet()) {
                String key = prefix + "." + entry.getKey();
                if (!(entry.getValue() instanceof ConfigurationSection) && !layers.contains(key, true)) {
                    layers.set(key, entry.getValue());
                    updated = true;
                }
            }
        }
        if (updated) {
            writeFile(path, layers.saveToString(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static YamlConfiguration loadMessages(Path directory, ConfigurationSection general,
                                                  YamlConfiguration englishDefaults)
            throws IOException, InvalidConfigurationException {
        Object value = general.get("locale");
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException("locale must be a language code");
        }
        String locale = text.strip().replace('-', '_').toLowerCase(Locale.ROOT);
        if (!locale.matches(LOCALE_CODE)) {
            throw new IllegalArgumentException("Invalid language code: " + text);
        }

        Path localization = Files.createDirectories(directory.resolve("localization"));
        var russianDefaults = bundled("localization/messages_ru.yaml");
        Path english = localization.resolve("messages_en.yaml");
        Path russian = localization.resolve("messages_ru.yaml");
        if (Files.notExists(english)) {
            writeFile(english, englishDefaults.saveToString());
        }
        if (Files.notExists(russian)) {
            writeFile(russian, russianDefaults.saveToString());
        }

        var fallback = new YamlConfiguration();
        fallback.load(english.toFile());
        fallback.setDefaults(englishDefaults);
        if (locale.equals("en")) {
            return fallback;
        }
        if (locale.equals("ru")) {
            russianDefaults.setDefaults(fallback);
            fallback = russianDefaults;
        }
        var messages = new YamlConfiguration();
        messages.load(localization.resolve("messages_" + locale + ".yaml").toFile());
        messages.setDefaults(fallback);
        return messages;
    }

    static Map<String, Map<String, String>> translations(Path directory, Set<String> keys)
            throws IOException, InvalidConfigurationException {
        if (keys.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, String>> translations = new HashMap<>();
        keys.forEach(key -> translations.put(key, new HashMap<>()));
        for (String locale : List.of("en", "ru")) {
            addTranslations(translations, locale, bundled("localization/messages_" + locale + ".yaml"));
        }
        try (var files = Files.list(directory.resolve("localization"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                var match = LOCALE_FILE.matcher(file.getFileName().toString());
                if (match.matches()) {
                    addTranslations(translations, match.group(1), YamlConfiguration.loadConfiguration(file.toFile()));
                }
            }
        }
        translations.replaceAll((layer, labels) -> Collections.unmodifiableSortedMap(new TreeMap<>(labels)));
        return Map.copyOf(translations);
    }

    static Map<String, Map<String, String>> plotTypeTranslations(Path directory)
            throws IOException, InvalidConfigurationException {
        Map<String, Map<String, String>> byLocale = new HashMap<>();
        for (String locale : List.of("en", "ru")) {
            addSectionEntries(byLocale.computeIfAbsent(locale, ignored -> new HashMap<>()),
                    bundled("localization/messages_" + locale + ".yaml").getConfigurationSection("plot-types"));
        }
        try (var files = Files.list(directory.resolve("localization"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                var match = LOCALE_FILE.matcher(file.getFileName().toString());
                if (match.matches()) {
                    addSectionEntries(byLocale.computeIfAbsent(match.group(1), ignored -> new HashMap<>()),
                            YamlConfiguration.loadConfiguration(file.toFile()).getConfigurationSection("plot-types"));
                }
            }
        }
        byLocale.replaceAll((locale, entries) -> Map.copyOf(entries));
        return Map.copyOf(byLocale);
    }

    static Map<String, String> sectionEntries(ConfigurationSection section) {
        if (section == null) {
            return Map.of();
        }
        Map<String, String> entries = new HashMap<>();
        addSectionEntries(entries, section);
        return Map.copyOf(entries);
    }

    private static void addSectionEntries(Map<String, String> target, ConfigurationSection section) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            if (section.get(key) instanceof String value && !value.isBlank()) {
                target.put(key.toLowerCase(Locale.ROOT), value);
            }
        }
    }

    private static void addTranslations(Map<String, Map<String, String>> translations, String locale,
                                        ConfigurationSection messages) {
        translations.forEach((key, variants) -> {
            if (messages.get(key) instanceof String value && !value.isBlank()) {
                variants.put(locale, value);
            }
        });
    }

    private static YamlConfiguration bundled(String name) throws IOException, InvalidConfigurationException {
        try (var resource = YamlSettingsFiles.class.getResourceAsStream("/" + name)) {
            if (resource == null) {
                throw new IOException("Missing bundled resource " + name);
            }
            var config = new YamlConfiguration();
            config.loadFromString(new String(resource.readAllBytes(), StandardCharsets.UTF_8));
            return config;
        }
    }

    private static void writeFile(Path path, String content, CopyOption... options) throws IOException {
        Path temporary = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temporary, content, StandardCharsets.UTF_8);
            Files.move(temporary, path, options);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
