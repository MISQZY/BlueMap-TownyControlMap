package org.misqzy.townycontrolmap.towny;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TownPlaceholderDataTest {
    @Test
    void storesAndUpdatesExtendedTownPlaceholderValues() {
        var data = new TownPlaceholderData();
        UUID playerId = UUID.randomUUID();
        assertEquals("", data.get(playerId).town());
        assertFalse(data.get(playerId).atWar());

        var values = new TownPlaceholderData.Values("Capital", "Empire", "MayorA", "KingB", 12, 45, 2);
        data.put(playerId, values);
        assertEquals("Capital", data.get(playerId).town());
        assertEquals("Empire", data.get(playerId).nation());
        assertEquals("MayorA", data.get(playerId).mayor());
        assertEquals("KingB", data.get(playerId).king());
        assertEquals(12, data.get(playerId).residentCount());
        assertEquals(45, data.get(playerId).claimedPlots());
        assertEquals(2, data.get(playerId).enemiesCount());
        assertTrue(data.get(playerId).atWar());

        data.remove(playerId, values);
        assertEquals("", data.get(playerId).town());

        data.replaceAll(Map.of(playerId, new TownPlaceholderData.Values("Town2", "", 3, 5)));
        assertEquals("Town2", data.get(playerId).town());
        assertFalse(data.get(playerId).atWar());
    }
}
