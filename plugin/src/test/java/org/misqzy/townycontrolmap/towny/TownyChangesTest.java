package org.misqzy.townycontrolmap.towny;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TownyChangesTest {
    @Test
    void initialDrainRequestsFullScanAndResetsAfterwards() {
        var changes = new TownyChanges();

        var first = changes.drain(false);
        assertTrue(first.full());
        assertFalse(first.empty());

        var second = changes.drain(false);
        assertFalse(second.full());
        assertTrue(second.empty());
    }

    @Test
    void fullDueAndExplicitRequestTriggerFullScan() {
        var changes = new TownyChanges();
        changes.drain(false);

        assertTrue(changes.drain(true).full());
        assertTrue(changes.drain(false).empty());

        changes.requestFull();
        assertTrue(changes.drain(false).full());
    }

    @Test
    void worldAndDatabaseLifecycleEventsRequestFullScan() {
        var changes = new TownyChanges();
        changes.drain(false);

        changes.onDatabaseLoaded(null);
        assertTrue(changes.drain(false).full());

        changes.onWorldLoaded(null);
        assertTrue(changes.drain(false).full());

        changes.onWorldUnloaded(null);
        assertTrue(changes.drain(false).full());
    }
}
