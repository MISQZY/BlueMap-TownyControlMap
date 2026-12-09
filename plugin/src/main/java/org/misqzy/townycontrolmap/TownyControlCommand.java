package org.misqzy.townycontrolmap;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Town;
import lombok.RequiredArgsConstructor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.misqzy.townycontrolmap.config.CommandMessage;

@RequiredArgsConstructor
final class TownyControlCommand implements CommandExecutor, TabCompleter {
    private static final String RELOAD_PERMISSION = "townycontrolmap.reload";
    private static final String RESCAN_PERMISSION = "townycontrolmap.rescan";
    private static final String STATUS_PERMISSION = "townycontrolmap.status";
    private static final String DEBUG_PERMISSION = "townycontrolmap.debug";

    private final TownyControlMapPlugin plugin;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String alias, String[] args) {
        String action = args.length >= 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "status" -> {
                if (args.length != 1) {
                    plugin.send(sender, CommandMessage.USAGE);
                } else if (sender.hasPermission(STATUS_PERMISSION)) {
                    sendStatus(sender);
                } else {
                    plugin.send(sender, CommandMessage.NO_PERMISSION);
                }
            }
            case "reload" -> {
                if (args.length != 1) {
                    plugin.send(sender, CommandMessage.USAGE);
                } else if (sender.hasPermission(RELOAD_PERMISSION)) {
                    plugin.reloadSettings(sender);
                } else {
                    plugin.send(sender, CommandMessage.NO_PERMISSION);
                }
            }
            case "rescan" -> {
                if (args.length != 1) {
                    plugin.send(sender, CommandMessage.USAGE);
                } else if (!sender.hasPermission(RESCAN_PERMISSION)) {
                    plugin.send(sender, CommandMessage.NO_PERMISSION);
                } else if (plugin.refresh() != null) {
                    plugin.refresh().requestFullRescan();
                    plugin.send(sender, CommandMessage.RESCAN_STARTED);
                } else {
                    plugin.send(sender, CommandMessage.STATUS_WAITING);
                }
            }
            case "debug" -> {
                if (!sender.hasPermission(DEBUG_PERMISSION)) {
                    plugin.send(sender, CommandMessage.NO_PERMISSION);
                } else if (args.length < 2) {
                    plugin.send(sender, CommandMessage.DEBUG_USAGE);
                } else {
                    sendDebug(sender, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                }
            }
            default -> plugin.send(sender, CommandMessage.USAGE);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return List.of("reload", "rescan", "status", "debug").stream()
                    .filter(action -> action.startsWith(prefix))
                    .filter(action -> sender.hasPermission(switch (action) {
                        case "reload" -> RELOAD_PERMISSION;
                        case "rescan" -> RESCAN_PERMISSION;
                        case "debug" -> DEBUG_PERMISSION;
                        default -> STATUS_PERMISSION;
                    }))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("debug") && sender.hasPermission(DEBUG_PERMISSION)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return TownyAPI.getInstance().getTowns().stream()
                    .map(Town::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .sorted()
                    .toList();
        }
        return List.of();
    }

    private void sendStatus(CommandSender sender) {
        var refresh = plugin.refresh();
        var settings = plugin.settings();
        var stats = refresh == null ? null : refresh.lastUpdate();
        String lastError = refresh == null ? null : refresh.lastError();
        if (stats == null) {
            plugin.send(sender, CommandMessage.STATUS_WAITING);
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
            plugin.send(sender, message);
        }
        if (lastError != null) {
            plugin.send(sender, settings.commandMessages().get(CommandMessage.STATUS_ERROR).replace("{error}", lastError));
        }
    }

    private void sendDebug(CommandSender sender, String townName) {
        var api = TownyAPI.getInstance();
        var town = api.getTown(townName);
        if (town == null && townName.contains(" ")) {
            town = api.getTown(townName.replace(' ', '_'));
        }
        var settings = plugin.settings();
        if (town == null) {
            plugin.send(sender, settings.commandMessages().get(CommandMessage.DEBUG_NOT_FOUND).replace("{town}", townName));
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
        plugin.send(sender, message);
    }

    private static String milliseconds(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
    }
}
