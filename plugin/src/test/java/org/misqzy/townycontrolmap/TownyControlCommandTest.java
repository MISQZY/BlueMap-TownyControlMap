package org.misqzy.townycontrolmap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.misqzy.townycontrolmap.TownyControlCommand.ControlContext;
import org.misqzy.townycontrolmap.TownyControlCommand.TownDebugInfo;
import org.misqzy.townycontrolmap.config.CommandMessage;
import org.misqzy.townycontrolmap.config.MapSettings;

class TownyControlCommandTest {
    private static final Command DUMMY_COMMAND = new Command("townycontrolmap") {
        @Override
        public boolean execute(CommandSender sender, String commandLabel, String[] args) {
            return false;
        }
    };

    @Test
    void routesStatusAndReloadAndRescanWithPermissions() {
        var context = new FakeContext(baseSettings());
        var command = new TownyControlCommand(context);

        CommandSender unprivileged = senderWithPermissions(Set.of());
        command.onCommand(unprivileged, DUMMY_COMMAND, "tcm", new String[]{"status"});
        command.onCommand(unprivileged, DUMMY_COMMAND, "tcm", new String[]{"reload"});
        command.onCommand(unprivileged, DUMMY_COMMAND, "tcm", new String[]{"rescan"});
        assertEquals(List.of(
                CommandMessage.NO_PERMISSION.name(),
                CommandMessage.NO_PERMISSION.name(),
                CommandMessage.NO_PERMISSION.name()), context.sent);

        context.sent.clear();
        CommandSender admin = senderWithPermissions(Set.of(
                "townycontrolmap.status", "townycontrolmap.reload", "townycontrolmap.rescan"));

        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"status"});
        assertEquals(List.of(CommandMessage.STATUS_WAITING.name()), context.sent);

        context.sent.clear();
        context.lastUpdate = new MapRefresh.Metrics(true, 10, 8, 42L, 2, 1_500_000L, 500_000L, 250_000L, 100_000L,
                System.nanoTime());
        context.lastError = "boom";
        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"status"});
        assertEquals(2, context.sent.size());
        assertTrue(context.sent.get(0).contains("FULL"));
        assertTrue(context.sent.get(0).contains("towns=8"));
        assertTrue(context.sent.get(0).contains("plots=42"));
        assertEquals("error:boom", context.sent.get(1));

        context.sent.clear();
        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"reload"});
        assertTrue(context.reloadCalled);

        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"rescan"});
        assertEquals(List.of(CommandMessage.STATUS_WAITING.name()), context.sent);

        context.sent.clear();
        context.refreshAvailable = true;
        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"rescan"});
        assertTrue(context.rescanCalled);
        assertEquals(List.of(CommandMessage.RESCAN_STARTED.name()), context.sent);

        context.sent.clear();
        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"unknown"});
        command.onCommand(admin, DUMMY_COMMAND, "tcm", new String[]{"status", "extra"});
        assertEquals(List.of(CommandMessage.USAGE.name(), CommandMessage.USAGE.name()), context.sent);
    }

    @Test
    void routesDebugCommandAndHandlesIgnoredTowns() {
        var context = new FakeContext(baseSettings().toBuilder()
                .ignoredTowns(Set.of("hidden"))
                .ignoredWorlds(Set.of("world_nether"))
                .build());
        context.towns.put("Metro", new TownDebugInfo("Metro", "world", "Empire", 12, 4, false, true));
        context.towns.put("Hidden", new TownDebugInfo("Hidden", "world_nether", "-", 3, 1, true, false));
        var command = new TownyControlCommand(context);

        CommandSender debugSender = senderWithPermissions(Set.of("townycontrolmap.debug"));
        command.onCommand(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug"});
        command.onCommand(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug", "Missing"});
        command.onCommand(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug", "Metro"});
        command.onCommand(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug", "Hidden"});

        assertEquals(CommandMessage.DEBUG_USAGE.name(), context.sent.get(0));
        assertEquals("not-found:Missing", context.sent.get(1));
        assertEquals("info:Metro|world|Empire|12|4|false|false|true", context.sent.get(2));
        assertEquals("info:Hidden|world_nether|-|3|1|true|true|false", context.sent.get(3));
    }

    @Test
    void completesSubcommandsAndTownNamesByPermission() {
        var context = new FakeContext(baseSettings());
        context.towns.put("Beta", new TownDebugInfo("Beta", "world", "-", 1, 1, false, false));
        context.towns.put("Alpha", new TownDebugInfo("Alpha", "world", "-", 1, 1, false, false));
        var command = new TownyControlCommand(context);

        CommandSender statusOnly = senderWithPermissions(Set.of("townycontrolmap.status"));
        assertEquals(List.of("status"), command.onTabComplete(statusOnly, DUMMY_COMMAND, "tcm", new String[]{""}));
        assertEquals(List.of(), command.onTabComplete(statusOnly, DUMMY_COMMAND, "tcm", new String[]{"debug", ""}));

        CommandSender debugSender = senderWithPermissions(Set.of("townycontrolmap.debug", "townycontrolmap.reload"));
        assertEquals(List.of("reload", "debug"),
                command.onTabComplete(debugSender, DUMMY_COMMAND, "tcm", new String[]{""}));
        assertEquals(List.of("Alpha", "Beta"),
                command.onTabComplete(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug", ""}));
        assertEquals(List.of("Alpha"),
                command.onTabComplete(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug", "al"}));
        assertEquals(List.of(),
                command.onTabComplete(debugSender, DUMMY_COMMAND, "tcm", new String[]{"debug", "al", "extra"}));
    }

    private static MapSettings baseSettings() {
        Map<CommandMessage, String> messages = new EnumMap<>(CommandMessage.class);
        for (CommandMessage msg : CommandMessage.values()) {
            messages.put(msg, msg.name());
        }
        messages.put(CommandMessage.STATUS, "{mode} towns={towns} plots={plots} scanned={scanned}");
        messages.put(CommandMessage.STATUS_FULL, "FULL");
        messages.put(CommandMessage.STATUS_DELTA, "DELTA");
        messages.put(CommandMessage.STATUS_ERROR, "error:{error}");
        messages.put(CommandMessage.DEBUG_NOT_FOUND, "not-found:{town}");
        messages.put(CommandMessage.DEBUG_INFO,
                "info:{town}|{world}|{nation}|{plots}|{residents}|{ignored}|{ruined}|{neutral}");
        return MapSettings.builder().commandMessages(messages).build();
    }

    private static CommandSender senderWithPermissions(Set<String> permissions) {
        return (CommandSender) Proxy.newProxyInstance(
                CommandSender.class.getClassLoader(),
                new Class<?>[]{CommandSender.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("hasPermission") && args != null && args.length == 1) {
                        return permissions.contains(String.valueOf(args[0]));
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                });
    }

    private static final class FakeContext implements ControlContext {
        private final MapSettings settings;
        private final List<String> sent = new ArrayList<>();
        private final Map<String, TownDebugInfo> towns = new java.util.LinkedHashMap<>();
        private boolean reloadCalled;
        private boolean refreshAvailable;
        private boolean rescanCalled;
        private MapRefresh.@Nullable Metrics lastUpdate;
        private @Nullable String lastError;

        private FakeContext(MapSettings settings) {
            this.settings = settings;
        }

        @Override
        public MapSettings settings() {
            return settings;
        }

        @Override
        public void send(CommandSender sender, CommandMessage key) {
            sent.add(key.name());
        }

        @Override
        public void send(CommandSender sender, String message) {
            sent.add(message);
        }

        @Override
        public void reloadSettings(CommandSender sender) {
            reloadCalled = true;
        }

        @Override
        public boolean requestFullRescan() {
            if (!refreshAvailable) {
                return false;
            }
            rescanCalled = true;
            return true;
        }

        @Override
        public MapRefresh.@Nullable Metrics lastUpdate() {
            return lastUpdate;
        }

        @Override
        public @Nullable String lastError() {
            return lastError;
        }

        @Override
        public List<String> townNames() {
            return List.copyOf(towns.keySet());
        }

        @Override
        public @Nullable TownDebugInfo findTown(String townName) {
            return towns.get(townName);
        }
    }
}
