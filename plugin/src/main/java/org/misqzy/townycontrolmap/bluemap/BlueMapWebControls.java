package org.misqzy.townycontrolmap.bluemap;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.logging.Level;

import de.bluecolored.bluemap.api.BlueMapAPI;
import org.bukkit.plugin.java.JavaPlugin;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.core.TerritoryLayer;

public final class BlueMapWebControls {
    private static final String DIRECTORY = "towny-control-map";
    private static final String SETTINGS_FILE = "controls-settings.txt";
    private static final String[] ASSETS = {
            "towns-button.css",
            "layer-controls.js",
            "town-spawn.png",
            "outpost-spawn.png",
            "nation-spawn.png"
    };
    private final JavaPlugin plugin;
    private MapSettings settings;
    private final Consumer<BlueMapAPI> enableListener = this::registerAssets;

    public BlueMapWebControls(JavaPlugin plugin, MapSettings settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    public void start() {
        BlueMapAPI.onEnable(enableListener);
    }

    public void stop() {
        BlueMapAPI.unregisterListener(enableListener);
    }

    public synchronized void setSettings(MapSettings settings) {
        this.settings = settings;
    }

    public synchronized void update(MapSettings settings) throws IOException {
        this.settings = settings;
        var api = BlueMapAPI.getInstance();
        if (api.isPresent()) {
            Path directory = api.get().getWebApp().getWebRoot().resolve(DIRECTORY);
            installAssets(directory, settings);
        }
    }

    private synchronized void registerAssets(BlueMapAPI api) {
        var webApp = api.getWebApp();
        Path directory = webApp.getWebRoot().resolve(DIRECTORY);
        try {
            installAssets(directory, settings);
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not install BlueMap web controls", exception);
            return;
        }

        String version = "?v=" + plugin.getDescription().getVersion() + "-" + assetStamp(directory);
        webApp.registerStyle(DIRECTORY + "/towns-button.css" + version);
        webApp.registerScript(DIRECTORY + "/layer-controls.js" + version);
    }

    private static String assetStamp(Path directory) {
        try {
            long jsSize = Files.size(directory.resolve("layer-controls.js"));
            long cssSize = Files.size(directory.resolve("towns-button.css"));
            long jsTime = Files.getLastModifiedTime(directory.resolve("layer-controls.js")).toMillis();
            return Long.toHexString(jsSize * 31 + cssSize * 17 + jsTime);
        } catch (IOException exception) {
            return "0";
        }
    }

    private void installAssets(Path directory, MapSettings settings) throws IOException {
        Files.createDirectories(directory);
        for (String asset : ASSETS) {
            copyAsset(directory, asset);
        }
        writeSettings(directory, settings);
    }

    private static void writeSettings(Path directory, MapSettings settings) throws IOException {
        Files.createDirectories(directory);
        var script = new StringBuilder();
        if (settings.townsToolbarButton()) {
            script.append("&toolbar=true");
            settings.toolbarTranslations().forEach((action, translations) ->
                    new TreeMap<>(translations).forEach((locale, label) ->
                            script.append("&toolbar.").append(action).append('.').append(locale)
                                    .append('=').append(encodeLabel(label))));
        }
        for (var entry : settings.layers().entrySet()) {
            TerritoryLayer layer = entry.getKey();
            var style = entry.getValue();
            String id = BlueMapPublisher.setId(layer);
            script.append("&layer.").append(id).append('=').append(encodeLabel(style.name()));
            script.append("&group-of.").append(id).append('=').append(layer.basic() ? "basic" : "custom");
            script.append("&render-order.").append(id).append('=').append(style.renderOrder());
            var translations = new TreeMap<>(settings.layerTranslations().getOrDefault(layer, Map.of()));
            translations.forEach((locale, label) ->
                    script.append("&label.").append(id).append('.').append(locale).append('=').append(encodeLabel(label)));
        }
        settings.groupTranslations().forEach((group, translations) -> new TreeMap<>(translations).forEach((locale, label) ->
                script.append("&group.").append(group).append('.').append(locale).append('=').append(encodeLabel(label))));
        settings.spawnPoints().forEach((type, style) -> {
            if (style.width() > 0) {
                script.append("&point-width.").append(type.key()).append('=').append(style.width());
            }
            if (style.height() > 0) {
                script.append("&point-height.").append(type.key()).append('=').append(style.height());
            }
        });
        Path target = directory.resolve(SETTINGS_FILE);
        Path pending = Files.createTempFile(directory, "controls-", ".tmp");
        try {
            Files.writeString(pending, script, StandardCharsets.UTF_8);
            try {
                Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static String encodeLabel(String label) {
        return URLEncoder.encode(label, StandardCharsets.UTF_8);
    }

    private void copyAsset(Path directory, String name) throws IOException {
        Path override = plugin.getDataFolder().toPath().resolve("web").resolve(name);
        if (Files.isRegularFile(override)) {
            Files.copy(override, directory.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        try (var source = plugin.getResource("web/" + name)) {
            if (source == null) {
                throw new IOException("Missing bundled resource web/" + name);
            }
            Files.copy(source, directory.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
