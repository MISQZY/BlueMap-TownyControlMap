package org.misqzy.townycontrolmap;

import java.io.IOException;
import java.util.Objects;
import java.util.logging.Level;

import lombok.Getter;
import lombok.experimental.Accessors;
import org.bukkit.command.CommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;
import org.misqzy.townycontrolmap.PluginScheduler.ScheduledTask;
import org.misqzy.townycontrolmap.bluemap.BlueMapPublisher;
import org.misqzy.townycontrolmap.bluemap.BlueMapRenderer;
import org.misqzy.townycontrolmap.bluemap.BlueMapWebControls;
import org.misqzy.townycontrolmap.config.CommandMessage;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.integration.FlectonePulseMessages;
import org.misqzy.townycontrolmap.integration.TownyPlaceholderExpansion;
import org.misqzy.townycontrolmap.integration.WarIntegrations;
import org.misqzy.townycontrolmap.towny.TownPlaceholderData;
import org.misqzy.townycontrolmap.towny.TownyTerritorySource;

public final class TownyControlMapPlugin extends JavaPlugin {
    @Getter
    @Accessors(fluent = true)
    private @Nullable MapSettings settings;
    private PluginScheduler scheduler;
    private @Nullable BlueMapWebControls webControls;
    private @Nullable Runnable stopPlaceholders;
    @Getter
    @Accessors(fluent = true)
    private @Nullable MapRefresh refresh;
    private boolean reloading;
    private @Nullable ScheduledTask reloadTask;
    private @Nullable ScheduledTask controlsUpdateTask;

    @Override
    public void onLoad() {
        try {
            settings = MapSettings.load(getDataFolder().toPath());
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException exception) {
            getLogger().log(Level.SEVERE, "Could not load plugin configuration", exception);
            return;
        }

        webControls = new BlueMapWebControls(this, settings);
        webControls.start();
    }

    @Override
    public void onEnable() {
        if (settings == null) {
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        scheduler = PluginScheduler.create(this);

        var command = Objects.requireNonNull(getCommand("townycontrolmap"));
        var handler = new TownyControlCommand(this);
        command.setExecutor(handler);
        command.setTabCompleter(handler);
        startRuntime();
    }

    void reloadSettings(CommandSender sender) {
        if (reloading) {
            send(sender, CommandMessage.RELOAD_IN_PROGRESS);
            return;
        }
        reloading = true;
        var directory = getDataFolder().toPath();
        reloadTask = scheduler.runAsync(() -> {
            try {
                var updated = MapSettings.load(directory);
                scheduler.runGlobal(() -> completeReload(sender, updated, null));
            } catch (Throwable failure) {
                scheduler.runGlobal(() -> completeReload(sender, null, failure));
            }
        });
        send(sender, CommandMessage.RELOAD_STARTED);
    }

    private void completeReload(CommandSender sender, @Nullable MapSettings updated, @Nullable Throwable failure) {
        if (!reloading || !isEnabled()) {
            return;
        }
        reloading = false;
        reloadTask = null;
        CommandMessage result = CommandMessage.RELOAD_FAILED;
        if (failure != null) {
            getLogger().log(Level.WARNING, "Could not reload plugin configuration", failure);
        } else {
            MapSettings previous = settings;
            try {
                stopRuntime();
                settings = updated;
                startRuntime();
                result = CommandMessage.RELOAD_SUCCESS;
            } catch (RuntimeException exception) {
                getLogger().log(Level.WARNING, "Could not apply reloaded configuration", exception);
                stopRuntime();
                settings = previous;
                try {
                    startRuntime();
                } catch (RuntimeException rollbackException) {
                    getLogger().log(Level.SEVERE, "Could not restore previous configuration", rollbackException);
                }
            }
        }
        if (sender instanceof RemoteConsoleCommandSender) {
            getLogger().info(ChatText.plain(settings.commandMessages().get(result)));
        } else {
            send(sender, result);
        }
    }

    void send(CommandSender sender, CommandMessage key) {
        send(sender, settings.commandMessages().get(key));
    }

    void send(CommandSender sender, String message) {
        if (settings.integrations().flectonePulseMessageDispatch() && sender instanceof Player player
                && FlectonePulseMessages.trySend(player, ChatText.withPulsePalette(message), getLogger())) {
            return;
        }
        sender.sendMessage(ChatText.plain(message));
    }

    private void startRuntime() {
        TownPlaceholderData placeholders = null;
        if (settings.integrations().placeholderApiEnabled()
                && getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            var data = new TownPlaceholderData();
            stopPlaceholders = TownyPlaceholderExpansion.start(this, data);
            if (stopPlaceholders != null) {
                placeholders = data;
            }
        }

        var warIntegrations = WarIntegrations.create(getServer().getPluginManager(),
                settings.integrations().siegeWarEnabled(), settings.integrations().townyWarEnabled(), getLogger());
        MapSettings activeSettings = warIntegrations.isEnabled()
                ? settings
                : settings.withoutLayerKind(TerritoryLayer.Kind.AT_WAR);

        var controls = webControls;
        if (controls != null) {
            controls.setSettings(activeSettings);
            controlsUpdateTask = scheduler.runAsync(() -> {
                try {
                    controls.update(activeSettings);
                } catch (IOException exception) {
                    getLogger().log(Level.WARNING, "Could not update BlueMap web controls", exception);
                }
            });
        }

        boolean renderTerritories = !activeSettings.layers().isEmpty();
        if (renderTerritories || placeholders != null) {
            var source = new TownyTerritorySource(placeholders, settings.integrations()::formatTownName,
                    settings.ignoredWorlds(), settings.ignoredTowns(), warIntegrations, settings.residentListLimit() > 0,
                    settings.minTownBlocks(), settings.minResidents());
            var renderer = new BlueMapRenderer(activeSettings);
            var refreshSettings = new MapRefresh.RefreshSettings(renderTerritories, settings.refreshTicks(),
                    settings.fullRescanTicks(), settings.snapshotEntriesPerTick(), settings.snapshotBudgetMillis());
            refresh = new MapRefresh(this, scheduler, source, renderer,
                    new BlueMapPublisher(renderer.emptyLayerSets()), refreshSettings);
            refresh.start();
        }
    }

    @Override
    public void onDisable() {
        reloading = false;
        if (reloadTask != null) {
            reloadTask.cancel();
            reloadTask = null;
        }
        if (webControls != null) {
            webControls.stop();
            webControls = null;
        }
        stopRuntime();
    }

    private void stopRuntime() {
        if (controlsUpdateTask != null) {
            controlsUpdateTask.cancel();
            controlsUpdateTask = null;
        }
        if (refresh != null) {
            refresh.stop();
            refresh = null;
        }
        if (stopPlaceholders != null) {
            stopPlaceholders.run();
            stopPlaceholders = null;
        }
    }
}
