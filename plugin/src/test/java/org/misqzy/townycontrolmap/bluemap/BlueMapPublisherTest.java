package org.misqzy.townycontrolmap.bluemap;

import java.util.Map;
import java.util.UUID;

import de.bluecolored.bluemap.api.markers.MarkerSet;
import org.junit.jupiter.api.Test;
import org.misqzy.townycontrolmap.core.TerritoryLayer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BlueMapPublisherTest {
    @Test
    void formatsMarkerSetIdsConsistently() {
        assertEquals("towny-control-map.towns", BlueMapPublisher.setId(TerritoryLayer.TOWNS));
        assertEquals("towny-control-map.nations", BlueMapPublisher.setId(TerritoryLayer.NATIONS));
        assertEquals("towny-control-map.farms",
                BlueMapPublisher.setId(new TerritoryLayer("farms", TerritoryLayer.Kind.PLOT_TYPES)));
    }

    @Test
    void publishAndCloseAreSafeWithoutActiveBlueMapApi() {
        var emptySet = MarkerSet.builder().label("Towns").build();
        var publisher = new BlueMapPublisher(Map.of(TerritoryLayer.TOWNS, emptySet));

        assertDoesNotThrow(() -> publisher.publish(Map.of(UUID.randomUUID(), Map.of(TerritoryLayer.TOWNS, emptySet))));
        assertDoesNotThrow(publisher::close);
        assertDoesNotThrow(() -> publisher.publish(Map.of()));
    }
}
