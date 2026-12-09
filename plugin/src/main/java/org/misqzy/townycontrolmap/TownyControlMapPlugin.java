package org.misqzy.townycontrolmap;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import com.palmergames.bukkit.towny.TownyAPI;

import org.bukkit.command.CommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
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
    private static final String RELOAD_PERMISSION = "townycontrolmap.reload";
    private static final String RESCAN_PERMISSION = "townycontrolmap.rescan";
    private static final String STATUS_PERMISSION = "townycontrolmap.status";
    private static final String DEBUG_PERMISSION = "townycontrolmap.debug";
    private MapSettings settings;
    private PluginScheduler scheduler;
    private BlueMapWebControls webControls;
    private Runnable stopPlaceholders;
    private MapRefresh refresh;
    private boolean reloading;
    private ScheduledTask reloadTask;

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
        command.setExecutor((sender, ignored, alias, args) -> handleCommand(sender, args));
        command.setTabCompleter((sender, ignored, alias, args) -> {
            if (args.length == 1) {
                String prefix = args[0].toLowerCase(Locale.ROOT);
                return List.of("reload", "rescan", "status", "debug").stream().filter(action -> action.startsWith(prefix))
                        .filter(action -> sender.hasPermission(switch (action) {
                            case "reload" -> RELOAD_PERMISSION;
                            case "rescan" -> RESCAN_PERMISSION;
                            case "debug" -> DEBUG_PERMISSION;
                            default -> STATUS_PERMISSION;
                        })).toList();
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("debug") && sender.hasPermission(DEBUG_PERMISSION)) {
                String prefix = args[1].toLowerCase(Locale.ROOT);
                return TownyAPI.getInstance().getTowns().stream()
                        .map(com.palmergames.bukkit.towny.object.Town::getName)
                        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .sorted()
                        .toList();
            }
            return List.of();
        });
        startRuntime();
    }

    private boolean handleCommand(CommandSender sender, String[] args) {
        String action = args.length >= 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (action.equals("status") && args.length == 1) {
            if (sender.hasPermission(STATUS_PERMISSION)) {
                sendStatus(sender);
            } else {
                send(sender, CommandMessage.NO_PERMISSION);
            }
        } else if (action.equals("reload") && args.length == 1) {
            if (sender.hasPermission(RELOAD_PERMISSION)) {
                reloadSettings(sender);
            } else {
                send(sender, CommandMessage.NO_PERMISSION);
            }
        } else if (action.equals("rescan") && args.length == 1) {
            if (sender.hasPermission(RESCAN_PERMISSION)) {
                if (refresh != null) {
                    refresh.requestFullRescan();
                    send(sender, CommandMessage.RESCAN_STARTED);
                } else {
                    send(sender, CommandMessage.STATUS_WAITING);
                }
            } else {
                send(sender, CommandMessage.NO_PERMISSION);
            }
        } else if (action.equals("debug")) {
            if (!sender.hasPermission(DEBUG_PERMISSION)) {
                send(sender, CommandMessage.NO_PERMISSION);
            } else if (args.length < 2) {
                send(sender, CommandMessage.DEBUG_USAGE);
            } else {
                sendDebug(sender, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
        } else {
            send(sender, CommandMessage.USAGE);
        }
        return true;
    }

    private void reloadSettings(CommandSender sender) {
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

    private void completeReload(CommandSender sender, MapSettings updated, Throwable failure) {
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

    private void send(CommandSender sender, CommandMessage key) {
        send(sender, settings.commandMessages().get(key));
    }

    private void send(CommandSender sender, String message) {
        if (settings.integrations().flectonePulseMessageDispatch() && sender instanceof Player player
                && FlectonePulseMessages.trySend(player, ChatText.withPulsePalette(message), getLogger())) {
            return;
        }
        sender.sendMessage(ChatText.plain(message));
    }

    private void sendStatus(CommandSender sender) {
        var stats = refresh == null ? null : refresh.lastUpdate();
        String lastError = refresh == null ? null : refresh.lastError();
        if (stats == null) {
            send(sender, CommandMessage.STATUS_WAITING);
        } else {
            String message = settings.commandMessages().get(CommandMessage.STATUS)
                    .replace("{mode}", settings.commandMessages().get(stats.full() ? CommandMessage.STATUS_FULL : CommandMessage.STATUS_DELTA))
                    .replace("{age}", Long.toString(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - stats.completedAt())))
                    .replace("{scanned}", Integer.toString(stats.scannedTowns()))
                    .replace("{towns}", Integer.toString(stats.towns()))
                    .replace("{plots}", Long.toString(stats.plots()))
                    .replace("{ticks}", Integer.toString(stats.captureTicks()))
                    .replace("{capture}", milliseconds(stats.captureNanos()))
                    .replace("{prepare}", milliseconds(stats.prepareNanos()))
                    .replace("{render}", milliseconds(stats.renderNanos()))
                    .replace("{publish}", milliseconds(stats.publishNanos()));
            send(sender, message);
        }
        if (lastError != null) {
            send(sender, settings.commandMessages().get(CommandMessage.STATUS_ERROR).replace("{error}", lastError));
        }
    }

    private void sendDebug(CommandSender sender, String townName) {
        var api = TownyAPI.getInstance();
        var town = api.getTown(townName);
        if (town == null && townName.contains(" ")) {
            town = api.getTown(townName.replace(' ', '_'));
        }
        if (town == null) {
            send(sender, settings.commandMessages().get(CommandMessage.DEBUG_NOT_FOUND).replace("{town}", townName));
            return;
        }
        String world = town.getWorld() != null ? town.getWorld().getName() : "-";
        var nation = town.getNationOrNull();
        boolean ignored = settings.ignoredTowns().contains(town.getName().toLowerCase(Locale.ROOT))
                || (town.getWorld() != null && settings.ignoredWorlds().contains(world.toLowerCase(Locale.ROOT)));
        String message = settings.commandMessages().get(CommandMessage.DEBUG_INFO)
                .replace("{town}", town.getName())
                .replace("{world}", world)
                .replace("{nation}", nation != null ? nation.getName() : "-")
                .replace("{plots}", Integer.toString(town.getNumTownBlocks()))
                .replace("{residents}", Integer.toString(town.getNumResidents()))
                .replace("{ignored}", Boolean.toString(ignored))
                .replace("{ruined}", Boolean.toString(town.isRuined()))
                .replace("{neutral}", Boolean.toString(town.isNeutral()));
        send(sender, message);
    }

    private static String milliseconds(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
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
            scheduler.runAsync(() -> {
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
            refresh = new MapRefresh(this, scheduler, source, renderer,
                    new BlueMapPublisher(renderer.emptyLayerSets()), renderTerritories, settings.refreshTicks(),
                    settings.fullRescanTicks(), settings.snapshotEntriesPerTick(), settings.snapshotBudgetMillis());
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
