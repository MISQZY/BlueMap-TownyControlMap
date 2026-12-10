package org.misqzy.townycontrolmap.bluemap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import de.bluecolored.bluemap.api.markers.Marker;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritoryProjection;
import org.misqzy.townycontrolmap.core.TerritoryProjection.Area;
import org.misqzy.townycontrolmap.core.TerritorySnapshot;

public final class BlueMapRenderer {
    private static final int BASE_LAYER_SORTING = 10;
    private final MapSettings settings;
    private final TerritoryProjection projection;
    private final MarkerFactory markerFactory;
    private final Map<TerritoryLayer, Integer> layerOrder = new HashMap<>();
    private Map<UUID, RenderedWorld> previous = Map.of();
    private Map<UUID, List<Area>> previousAreas = Map.of();
    private Map<UUID, Map<TerritoryLayer, MarkerSet>> previousFrame = Map.of();

    public BlueMapRenderer(MapSettings settings) {
        this.settings = settings;
        this.projection = new TerritoryProjection(settings.layers().keySet(), settings.plotTypes());
        this.markerFactory = new MarkerFactory(settings, new PopupTemplateRenderer(settings.plotTypeTranslations()));
        var sorted = settings.layers().keySet().stream()
                .sorted(Comparator.comparing((TerritoryLayer layer) -> !layer.basic())
                        .thenComparingInt(layer -> settings.layers().get(layer).sorting())
                        .thenComparing(TerritoryLayer::key))
                .toList();
        for (int index = 0; index < sorted.size(); index++) {
            layerOrder.put(sorted.get(index), index + BASE_LAYER_SORTING);
        }
    }

    public Map<UUID, Map<TerritoryLayer, MarkerSet>> render(TerritorySnapshot snapshot) {
        var projected = projection.project(snapshot);
        if (projected == previousAreas) {
            return previousFrame;
        }
        Map<UUID, RenderedWorld> rendered = new HashMap<>();
        Map<UUID, Map<TerritoryLayer, MarkerSet>> frame = new HashMap<>();
        projected.forEach((world, areas) -> {
            RenderedWorld cached = previous.get(world);
            if (cached == null || !cached.areas().equals(areas)) {
                cached = renderWorld(areas, cached);
            }
            rendered.put(world, cached);
            frame.put(world, cached.sets());
        });
        previous = Map.copyOf(rendered);
        previousFrame = Map.copyOf(frame);
        previousAreas = projected;
        return previousFrame;
    }

    private RenderedWorld renderWorld(List<Area> areas, RenderedWorld previousWorld) {
        Map<TerritoryLayer, List<Area>> byLayer = new HashMap<>();
        for (Area area : areas) {
            byLayer.computeIfAbsent(area.layer(), ignored -> new ArrayList<>()).add(area);
        }
        var layers = new HashMap<TerritoryLayer, RenderedLayer>();
        Map<TerritoryLayer, MarkerSet> sets = new HashMap<>();
        for (var entry : byLayer.entrySet()) {
            var layer = entry.getKey();
            var layerAreas = entry.getValue();
            var previousLayer = previousWorld == null ? null : previousWorld.layers().get(layer);
            var rendered = previousLayer != null && previousLayer.areas().equals(layerAreas)
                    ? previousLayer : renderLayer(layer, layerAreas, previousLayer);
            layers.put(layer, rendered);
            sets.put(layer, rendered.set());
        }
        return new RenderedWorld(areas, Map.copyOf(layers), Map.copyOf(sets));
    }

    private RenderedLayer renderLayer(TerritoryLayer layer, List<Area> areas, RenderedLayer previousLayer) {
        var set = previousLayer != null ? previousLayer.set() : markerFactory.createMarkerSet(layer, layerOrder.get(layer));
        var setMarkers = set.getMarkers();
        var style = settings.layers().get(layer);
        var markersByArea = new HashMap<String, AreaMarkers>();
        for (Area area : areas) {
            var previousMarkers = previousLayer == null ? null : previousLayer.markersByArea().get(area.id());
            if (previousMarkers == null || !previousMarkers.area().equals(area)) {
                if (previousMarkers != null) {
                    previousMarkers.markers().keySet().forEach(setMarkers::remove);
                }
                var markers = markerFactory.createAreaMarkers(style, area);
                setMarkers.putAll(markers);
                previousMarkers = new AreaMarkers(area, markers);
            }
            markersByArea.put(area.id(), previousMarkers);
        }
        if (previousLayer != null) {
            previousLayer.markersByArea().forEach((areaId, oldMarkers) -> {
                if (!markersByArea.containsKey(areaId)) {
                    oldMarkers.markers().keySet().forEach(setMarkers::remove);
                }
            });
        }
        return new RenderedLayer(List.copyOf(areas), Map.copyOf(markersByArea), set);
    }

    public Map<TerritoryLayer, MarkerSet> emptyLayerSets() {
        Map<TerritoryLayer, MarkerSet> sets = new HashMap<>();
        settings.layers().keySet().forEach(layer -> sets.put(layer, markerFactory.createMarkerSet(layer, layerOrder.get(layer))));
        return Map.copyOf(sets);
    }

    private record AreaMarkers(Area area, Map<String, Marker> markers) {}

    private record RenderedLayer(List<Area> areas, Map<String, AreaMarkers> markersByArea, MarkerSet set) {}

    private record RenderedWorld(List<Area> areas, Map<TerritoryLayer, RenderedLayer> layers, Map<TerritoryLayer, MarkerSet> sets) {}
}
