package org.misqzy.townycontrolmap;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jspecify.annotations.Nullable;
import org.misqzy.townycontrolmap.config.CommandMessage;
import org.misqzy.townycontrolmap.config.MapSettings;

final class TownyControlCommand implements CommandExecutor, TabCompleter {
    private static final String RELOAD_PERMISSION = "townycontrolmap.reload";
    private static final String RESCAN_PERMISSION = "townycontrolmap.rescan";
    private static final String STATUS_PERMISSION = "townycontrolmap.status";
    private static final String DEBUG_PERMISSION = "townycontrolmap.debug";

    private final ControlContext context;

    TownyControlCommand(TownyControlMapPlugin plugin) {
        this(new PluginControlContext(plugin));
    }

    TownyControlCommand(ControlContext context) {
        this.context = context;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String alias, String[] args) {
        String action = args.length >= 1 ? args[0].toLowerCase(Locale.ROOT) : "";
        switch (action) {
            case "status" -> {
                if (args.length != 1) {
                    context.send(sender, CommandMessage.USAGE);
                } else if (sender.hasPermission(STATUS_PERMISSION)) {
                    sendStatus(sender);
                } else {
                    context.send(sender, CommandMessage.NO_PERMISSION);
                }
            }
            case "reload" -> {
                if (args.length != 1) {
                    context.send(sender, CommandMessage.USAGE);
                } else if (sender.hasPermission(RELOAD_PERMISSION)) {
                    context.reloadSettings(sender);
                } else {
                    context.send(sender, CommandMessage.NO_PERMISSION);
                }
            }
            case "rescan" -> {
                if (args.length != 1) {
                    context.send(sender, CommandMessage.USAGE);
                } else if (!sender.hasPermission(RESCAN_PERMISSION)) {
                    context.send(sender, CommandMessage.NO_PERMISSION);
                } else if (context.requestFullRescan()) {
                    context.send(sender, CommandMessage.RESCAN_STARTED);
                } else {
                    context.send(sender, CommandMessage.STATUS_WAITING);
                }
            }
            case "debug" -> {
                if (!sender.hasPermission(DEBUG_PERMISSION)) {
                    context.send(sender, CommandMessage.NO_PERMISSION);
                } else if (args.length < 2) {
                    context.send(sender, CommandMessage.DEBUG_USAGE);
                } else {
                    sendDebug(sender, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                }
            }
            default -> context.send(sender, CommandMessage.USAGE);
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
            return context.townNames().stream()
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .sorted()
                    .toList();
        }
        return List.of();
    }

    private void sendStatus(CommandSender sender) {
        var settings = context.settings();
        var stats = context.lastUpdate();
        String lastError = context.lastError();
        if (stats == null) {
            context.send(sender, CommandMessage.STATUS_WAITING);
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
            context.send(sender, message);
        }
        if (lastError != null) {
            context.send(sender, settings.commandMessages().get(CommandMessage.STATUS_ERROR).replace("{error}", lastError));
        }
    }

    private void sendDebug(CommandSender sender, String townName) {
        var settings = context.settings();
        var info = context.findTown(townName);
        if (info == null) {
            context.send(sender, settings.commandMessages().get(CommandMessage.DEBUG_NOT_FOUND).replace("{town}", townName));
            return;
        }
        boolean ignored = settings.ignoredTowns().contains(info.name().toLowerCase(Locale.ROOT))
                || (!info.world().equals("-") && settings.ignoredWorlds().contains(info.world().toLowerCase(Locale.ROOT)));
        String message = settings.commandMessages().get(CommandMessage.DEBUG_INFO)
                .replace("{town}", info.name())
                .replace("{world}", info.world())
                .replace("{nation}", info.nation())
                .replace("{plots}", Integer.toString(info.plots()))
                .replace("{residents}", Integer.toString(info.residents()))
                .replace("{ignored}", Boolean.toString(ignored))
                .replace("{ruined}", Boolean.toString(info.ruined()))
                .replace("{neutral}", Boolean.toString(info.neutral()));
        context.send(sender, message);
    }

    private static String milliseconds(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0);
    }

    interface ControlContext {
        MapSettings settings();

        void send(CommandSender sender, CommandMessage key);

        void send(CommandSender sender, String message);

        void reloadSettings(CommandSender sender);

        boolean requestFullRescan();

        MapRefresh.@Nullable Metrics lastUpdate();

        @Nullable String lastError();

        List<String> townNames();

        @Nullable TownDebugInfo findTown(String townName);
    }

    record TownDebugInfo(String name, String world, String nation, int plots, int residents,
                         boolean ruined, boolean neutral) {}

    private record PluginControlContext(TownyControlMapPlugin plugin) implements ControlContext {
        @Override
        public MapSettings settings() {
            return plugin.settings();
        }

        @Override
        public void send(CommandSender sender, CommandMessage key) {
            plugin.send(sender, key);
        }

        @Override
        public void send(CommandSender sender, String message) {
            plugin.send(sender, message);
        }

        @Override
        public void reloadSettings(CommandSender sender) {
            plugin.reloadSettings(sender);
        }

        @Override
        public boolean requestFullRescan() {
            var refresh = plugin.refresh();
            if (refresh == null) {
                return false;
            }
            refresh.requestFullRescan();
            return true;
        }

        @Override
        public MapRefresh.@Nullable Metrics lastUpdate() {
            var refresh = plugin.refresh();
            return refresh == null ? null : refresh.lastUpdate();
        }

        @Override
        public @Nullable String lastError() {
            var refresh = plugin.refresh();
            return refresh == null ? null : refresh.lastError();
        }

        @Override
        public List<String> townNames() {
            return TownyAPI.getInstance().getTowns().stream().map(Town::getName).toList();
        }

        @Override
        public @Nullable TownDebugInfo findTown(String townName) {
            var api = TownyAPI.getInstance();
            var town = api.getTown(townName);
            if (town == null && townName.contains(" ")) {
                town = api.getTown(townName.replace(' ', '_'));
            }
            if (town == null) {
                return null;
            }
            String world = town.getWorld() != null ? town.getWorld().getName() : "-";
            var nation = town.getNationOrNull();
            return new TownDebugInfo(town.getName(), world, nation != null ? nation.getName() : "-",
                    town.getNumTownBlocks(), town.getNumResidents(), town.isRuined(), town.isNeutral());
        }
    }
}
