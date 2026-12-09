package org.misqzy.townycontrolmap.bluemap;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import lombok.RequiredArgsConstructor;
import org.misqzy.townycontrolmap.core.TerritoryLayer;

/**
 * Publishes rendered {@link MarkerSet} layers to BlueMap maps.
 * <p>
 * {@link #publish(Map)} prepares the target map state outside the lock and synchronizes on
 * {@code this} only for {@link #apply(Map)} and the {@code closed} guard, ensuring
 * {@link #close()} cannot race with an in-flight publish.
 */
@RequiredArgsConstructor
public final class BlueMapPublisher {
    private static final String SET_PREFIX = "towny-control-map.";
    private final Map<TerritoryLayer, MarkerSet> emptyLayerSets;
    private Map<Map<String, MarkerSet>, Map<TerritoryLayer, MarkerSet>> attached = new IdentityHashMap<>();
    private boolean closed;

    public void publish(Map<UUID, Map<TerritoryLayer, MarkerSet>> frame) {
        Map<Map<String, MarkerSet>, Map<TerritoryLayer, MarkerSet>> next = new IdentityHashMap<>();
        BlueMapAPI.getInstance().ifPresent(api -> {
            // BlueMap can return different wrappers for the same map from API and world lookups.
            Map<String, Map<TerritoryLayer, MarkerSet>> layersByMapId = new HashMap<>();
            frame.forEach((worldId, layers) -> {
                api.getWorld(worldId).ifPresent(world -> {
                    var merged = new HashMap<>(emptyLayerSets);
                    merged.putAll(layers);
                    world.getMaps().forEach(map -> layersByMapId.put(map.getId(), merged));
                });
            });
            api.getMaps().forEach(map -> next.put(map.getMarkerSets(), layersByMapId.getOrDefault(map.getId(), emptyLayerSets)));
        });
        synchronized (this) {
            if (!closed) {
                apply(next);
            }
        }
    }

    private void apply(Map<Map<String, MarkerSet>, Map<TerritoryLayer, MarkerSet>> next) {
        attached.forEach((sets, layers) -> {
            var remaining = next.getOrDefault(sets, Map.of());
            layers.forEach((layer, set) -> {
                if (!remaining.containsKey(layer)) {
                    sets.computeIfPresent(setId(layer), (id, current) -> current == set ? null : current);
                }
            });
        });
        next.forEach((sets, layers) -> {
            layers.forEach((layer, set) -> {
                String id = setId(layer);
                if (sets.get(id) != set) {
                    sets.put(id, set);
                }
            });
        });
        attached = next;
    }

    public synchronized void close() {
        closed = true;
        apply(Map.of());
    }

    static String setId(TerritoryLayer layer) {
        return SET_PREFIX + layer.key();
    }
}
