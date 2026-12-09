package org.misqzy.townycontrolmap.bluemap;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.flowpowered.math.vector.Vector2d;
import de.bluecolored.bluemap.api.markers.ExtrudeMarker;
import de.bluecolored.bluemap.api.markers.Marker;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.POIMarker;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.math.Shape;
import lombok.RequiredArgsConstructor;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.config.MapSettings.HeightMode;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.core.Footprint;
import org.misqzy.townycontrolmap.core.Footprint.Point;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritoryProjection.Area;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

@RequiredArgsConstructor
final class MarkerFactory {
    private final MapSettings settings;
    private final PopupTemplateRenderer templates;

    MarkerSet createMarkerSet(TerritoryLayer layer, int sorting) {
        LayerStyle style = settings.layers().get(layer);
        return MarkerSet.builder()
                .label(style.name())
                .defaultHidden(style.hidden())
                .sorting(sorting)
                .build();
    }

    Map<String, Marker> createAreaMarkers(LayerStyle style, Area area) {
        var markers = new HashMap<String, Marker>();
        var values = templates.buildValues(area, settings.residentListLimit(), settings.plotTypeLabels());
        String rawType = area.type();
        String label = templates.expand(style.label(), values, false);
        String detail = templates.detail(style.popup(), style.popupTranslations(),
                style.label(), style.labelTranslations(), label, values, rawType);
        Integer rgb = resolveRgb(style, area);
        Color line = new Color(rgb == null ? style.lineColor().rgb() : rgb, style.lineColor().opacity());
        Color fill = new Color(rgb == null ? style.fillColor().rgb() : rgb, style.fillColor().opacity());

        int index = 0;
        for (var footprint : area.footprints()) {
            markers.put(area.id() + "." + index++, createFootprintMarker(style, area, footprint, label, detail, line, fill));
        }
        if (area.layer().equals(TerritoryLayer.TOWNS)) {
            int spawnIndex = 0;
            int outpostIndex = 0;
            for (Spawn spawn : area.spawns()) {
                int pointIndex = spawn.type() == SpawnType.OUTPOST ? ++outpostIndex : 1;
                addSpawnPoint(markers, area, spawn, spawnIndex++, pointIndex, values);
            }
        } else if (area.nationSpawn() != null) {
            addSpawnPoint(markers, area, area.nationSpawn(), 0, 1, values);
        }
        return Map.copyOf(markers);
    }

    private Marker createFootprintMarker(LayerStyle style, Area area, Footprint footprint,
                                         String label, String detail, Color line, Color fill) {
        Shape outline = shape(footprint.outline());
        Shape[] holes = footprint.holes().stream().map(MarkerFactory::shape).toArray(Shape[]::new);
        boolean listed = !area.layer().basic();
        if (style.heightMode() == HeightMode.EXTRUDE) {
            float minY = Math.min(style.yLevel(), style.yLevel() + style.heightOffset());
            float maxY = Math.max(style.yLevel(), style.yLevel() + style.heightOffset());
            return ExtrudeMarker.builder()
                    .shape(outline, minY, maxY)
                    .holes(holes)
                    .centerPosition()
                    .label(label)
                    .detail(detail)
                    .listed(listed)
                    .lineColor(line)
                    .lineWidth(style.lineWidth())
                    .fillColor(fill)
                    .depthTestEnabled(style.depthTest())
                    .build();
        }
        return ShapeMarker.builder()
                .shape(outline, height(style, area, outline))
                .holes(holes)
                .centerPosition()
                .label(label)
                .detail(detail)
                .listed(listed)
                .lineColor(line)
                .lineWidth(style.lineWidth())
                .fillColor(fill)
                .depthTestEnabled(style.depthTest())
                .build();
    }

    private void addSpawnPoint(Map<String, Marker> markers, Area area, Spawn spawn, int index, int pointIndex,
                               Map<String, String> values) {
        SpawnType effectiveType = effectiveSpawnType(area, spawn.type());
        var style = settings.spawnPoints().get(effectiveType);
        if (style == null) {
            return;
        }
        var pointValues = new HashMap<>(values);
        pointValues.put("index", Integer.toString(pointIndex));
        var marker = POIMarker.builder()
                .position(spawn.x(), spawn.y(), spawn.z())
                .icon(style.icon(), style.anchorX(), style.anchorY())
                .label(templates.expand(style.label(), pointValues, false))
                .detail(templates.detail(style.label(), style.translations(), pointValues, ""))
                .build();
        markers.put(area.id() + "." + effectiveType.key() + "." + index, marker);
    }

    private SpawnType effectiveSpawnType(Area area, SpawnType type) {
        if (type != SpawnType.TOWN) {
            return type;
        }
        if (area.ruined() && settings.spawnPoints().containsKey(SpawnType.RUINED)) {
            return SpawnType.RUINED;
        }
        if (!area.warStatus().isEmpty() && settings.spawnPoints().containsKey(SpawnType.WAR)) {
            return SpawnType.WAR;
        }
        if (area.details().capital() && settings.spawnPoints().containsKey(SpawnType.CAPITAL)) {
            return SpawnType.CAPITAL;
        }
        return SpawnType.TOWN;
    }

    private static Integer resolveRgb(LayerStyle style, Area area) {
        return switch (style.colorSource()) {
            case FIXED -> null;
            case TOWN -> area.townColor();
            case NATION -> area.nationColor();
            case OWNER -> ownerColor(area.owner());
        };
    }

    private static float height(LayerStyle style, Area area, Shape outline) {
        if (style.heightMode() == HeightMode.FIXED || area.spawns().isEmpty()) {
            return style.yLevel();
        }
        Vector2d center = outline.getMin().add(outline.getMax()).div(2);
        return area.spawns().stream()
                .min(Comparator.comparingDouble(spawn -> spawn.distanceSquared(center.getX(), center.getY())))
                .map(spawn -> (float) (spawn.y() + style.heightOffset()))
                .orElse(style.yLevel());
    }

    private static Shape shape(List<Point> ring) {
        return new Shape(ring.stream().map(point -> new Vector2d(point.x(), point.z())).toList());
    }

    private static Integer ownerColor(String owner) {
        if (owner == null || owner.isEmpty()) {
            return null;
        }
        int hash = owner.toLowerCase(Locale.ROOT).hashCode();
        hash ^= (hash >>> 16);
        hash *= 0x45d9f3b;
        hash ^= (hash >>> 16);
        float hue = ((hash & 0x7fffffff) % 360) / 60.0f;
        float saturation = 0.65f;
        float value = 0.85f;
        float chroma = value * saturation;
        float x = chroma * (1.0f - Math.abs((hue % 2.0f) - 1.0f));
        float m = value - chroma;
        float r, g, b;
        if (hue < 1.0f) {
            r = chroma; g = x; b = 0;
        } else if (hue < 2.0f) {
            r = x; g = chroma; b = 0;
        } else if (hue < 3.0f) {
            r = 0; g = chroma; b = x;
        } else if (hue < 4.0f) {
            r = 0; g = x; b = chroma;
        } else if (hue < 5.0f) {
            r = x; g = 0; b = chroma;
        } else {
            r = chroma; g = 0; b = x;
        }
        int red = Math.round((r + m) * 255.0f);
        int green = Math.round((g + m) * 255.0f);
        int blue = Math.round((b + m) * 255.0f);
        return (red << 16) | (green << 8) | blue;
    }
}
