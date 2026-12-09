package org.misqzy.townycontrolmap.integration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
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
