package org.misqzy.townycontrolmap.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.Test;

class IntegrationBridgesTest {
    @Test
    void reflectionBridgesReturnNullWhenOptionalPluginsAreAbsent() {
        Logger logger = Logger.getLogger("IntegrationBridgesTest");
        logger.setUseParentHandlers(false);

        assertNull(SiegeWarBridge.open(logger));
        assertNull(FlagWarBridge.open(logger));
    }

    @Test
    void warIntegrationsCreateRespectsEnabledPluginsAndFallback() {
        Logger logger = Logger.getLogger("IntegrationBridgesTest");
        logger.setUseParentHandlers(false);

        PluginManager noneEnabled = pluginManager(Set.of());
        assertSame(WarIntegrations.disabled(), WarIntegrations.create(noneEnabled, true, true, logger));

        PluginManager eventWarOnly = pluginManager(Set.of("EventWar"));
        WarIntegrations eventWar = WarIntegrations.create(eventWarOnly, false, true, logger);
        assertTrue(eventWar.isEnabled());
        assertFalse(eventWar.hasActiveFlags());
        assertTrue(eventWar.activeSiegesByTown().isEmpty());
    }

    @Test
    void siegeWarBridgeSkipsNullAndInactiveEntriesSafely() throws ReflectiveOperationException {
        FakeSiege.sieges = java.util.Arrays.asList(null, new FakeSiege(false), new FakeSiege(true));

        var bridge = new SiegeWarBridge(
                FakeSiege.class.getMethod("getSieges"),
                FakeSiege.class.getMethod("getTown"),
                FakeSiege.class.getMethod("getStatus"),
                FakeStatus.class.getMethod("isActive"),
                FakeStatus.class.getMethod("getName"),
                FakeSiege.class.getMethod("getAttackerName"),
                FakeSiege.class.getMethod("getDefenderName"),
                FakeSiege.class.getMethod("getAttackerPoints"),
                FakeSiege.class.getMethod("getDefenderPoints"),
                null, null,
                FakeSiege.class.getMethod("getTimeRemaining"),
                null);

        assertEquals(0, bridge.readActiveSieges().size());
    }

    public static final class FakeStatus {
        private final boolean active;

        FakeStatus(boolean active) {
            this.active = active;
        }

        public boolean isActive() {
            return active;
        }

        public String getName() {
            return null;
        }
    }

    public static final class FakeSiege {
        static List<FakeSiege> sieges = List.of();
        private final FakeStatus status;

        FakeSiege(boolean active) {
            this.status = new FakeStatus(active);
        }

        public static List<FakeSiege> getSieges() {
            return sieges;
        }

        public Object getTown() {
            return null;
        }

        public FakeStatus getStatus() {
            return status;
        }

        public String getAttackerName() {
            return null;
        }

        public String getDefenderName() {
            return null;
        }

        public Integer getAttackerPoints() {
            return null;
        }

        public Integer getDefenderPoints() {
            return null;
        }

        public String getTimeRemaining() {
            return null;
        }
    }

    private static PluginManager pluginManager(Set<String> enabledPlugins) {
        return (PluginManager) Proxy.newProxyInstance(
                PluginManager.class.getClassLoader(),
                new Class<?>[]{PluginManager.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("isPluginEnabled") && args != null && args.length == 1) {
                        return enabledPlugins.contains(String.valueOf(args[0]));
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    return null;
                });
    }
}
