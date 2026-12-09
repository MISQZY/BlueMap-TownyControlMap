package org.misqzy.townycontrolmap.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.misqzy.townycontrolmap.integration.WarIntegrations.SiegeFlag;
import org.misqzy.townycontrolmap.integration.WarIntegrations.SiegeInfo;

class WarIntegrationsTest {
    @Test
    void disabledInstanceReportsNoActiveIntegrations() {
        var disabled = WarIntegrations.disabled();
        assertFalse(disabled.isEnabled());
        assertFalse(disabled.hasActiveFlags());
        assertTrue(disabled.activeSiegesByTown().isEmpty());
    }

    @Test
    void formatsSiegeWarFlagWarAndEventWarSummaries() {
        var fullSiege = new SiegeInfo("North", "South", 120, 85, "Active", 2, 4, "15m",
                new SiegeFlag(UUID.randomUUID(), 10, 64, 20));
        assertEquals("Siege: North vs South (120:85) · Active · 2/4 · 15m",
                WarIntegrations.formatSummary(fullSiege, 0));

        var minimalSiege = new SiegeInfo("Alpha", "Beta", 0, 0, "", 0, 0, "", null);
        assertEquals("Siege: Alpha vs Beta (0:0)", WarIntegrations.formatSummary(minimalSiege, 2));

        assertEquals("FlagWar (3)", WarIntegrations.formatSummary(null, 3));
        assertEquals("War", WarIntegrations.formatSummary(null, 0));
    }
}
