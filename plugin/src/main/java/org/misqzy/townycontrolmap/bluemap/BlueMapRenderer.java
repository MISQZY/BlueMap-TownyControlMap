package org.misqzy.townycontrolmap.bluemap;

import java.util.Comparator;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.flowpowered.math.vector.Vector2d;
import de.bluecolored.bluemap.api.markers.ExtrudeMarker;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.Marker;
import de.bluecolored.bluemap.api.markers.POIMarker;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.math.Shape;
import org.misqzy.townycontrolmap.config.MapSettings;
import org.misqzy.townycontrolmap.config.MapSettings.HeightMode;
import org.misqzy.townycontrolmap.config.MapSettings.LayerStyle;
import org.misqzy.townycontrolmap.core.Footprint.Point;
import org.misqzy.townycontrolmap.core.TerritoryLayer;
import org.misqzy.townycontrolmap.core.TerritoryProjection;
import org.misqzy.townycontrolmap.core.TerritoryProjection.Area;
import org.misqzy.townycontrolmap.core.TerritorySnapshot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;

public final class BlueMapRenderer {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z0-9-]+)}");
    private static final Pattern CONDITIONAL = Pattern.compile("\\{\\{#([a-z0-9-]+)}}(.*?)\\{\\{/\\1}}", Pattern.DOTALL);
    private static final Pattern BR_SPLIT = Pattern.compile("(?i)<br\\s*/?>");
    private final MapSettings settings;
    private final TerritoryProjection projection;
    private final Map<TerritoryLayer, Integer> layerOrder = new HashMap<>();
    private Map<UUID, RenderedWorld> previous = Map.of();
    private Map<UUID, List<Area>> previousAreas = Map.of();
    private Map<UUID, Map<TerritoryLayer, MarkerSet>> previousFrame = Map.of();

    public BlueMapRenderer(MapSettings settings) {
        this.settings = settings;
        this.projection = new TerritoryProjection(settings.layers().keySet(), settings.plotTypes());
        var sorted = settings.layers().keySet().stream()
                .sorted(Comparator.comparing((TerritoryLayer layer) -> !layer.basic())
                        .thenComparingInt(layer -> settings.layers().get(layer).sorting())
                        .thenComparing(TerritoryLayer::key))
                .toList();
        for (int index = 0; index < sorted.size(); index++) {
            layerOrder.put(sorted.get(index), index + 10);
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
        var set = previousLayer != null ? previousLayer.set() : markerSet(layer);
        var setMarkers = set.getMarkers();
        var style = settings.layers().get(layer);
        var markersByArea = new HashMap<String, AreaMarkers>();
        for (Area area : areas) {
            var previousMarkers = previousLayer == null ? null : previousLayer.markersByArea().get(area.id());
            if (previousMarkers == null || !previousMarkers.area().equals(area)) {
                if (previousMarkers != null) {
                    previousMarkers.markers().keySet().forEach(setMarkers::remove);
                }
                var markers = new HashMap<String, Marker>();
                addMarkers(markers, style, area);
                setMarkers.putAll(markers);
                previousMarkers = new AreaMarkers(area, Map.copyOf(markers));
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
        settings.layers().keySet().forEach(layer -> sets.put(layer, markerSet(layer)));
        return Map.copyOf(sets);
    }

    private MarkerSet markerSet(TerritoryLayer layer) {
        LayerStyle style = settings.layers().get(layer);
        return MarkerSet.builder().label(style.name()).defaultHidden(style.hidden()).sorting(layerOrder.get(layer)).build();
    }

    private void addMarkers(Map<String, Marker> markers, LayerStyle style, Area area) {
        List<String> residents = area.residents();
        int visible = Math.min(residents.size(), settings.residentListLimit());
        String residentList = String.join(", ", residents.subList(0, visible));
        if (visible > 0 && residents.size() > visible) {
            residentList += " (+" + (residents.size() - visible) + ")";
        }
        String rawType = area.type();
        String displayType = rawType.isEmpty() ? "" : settings.plotTypeLabels().getOrDefault(rawType, rawType);
        var details = area.details();
        Map<String, String> values = Map.ofEntries(
                Map.entry("town", area.town()),
                Map.entry("nation", area.nation()),
                Map.entry("mayor", area.mayor()),
                Map.entry("king", area.king()),
                Map.entry("owner", area.owner()),
                Map.entry("type", displayType),
                Map.entry("price", formatPrice(area.price())),
                Map.entry("enemies", String.join(", ", area.enemies())),
                Map.entry("enemy-count", Integer.toString(area.enemies().size())),
                Map.entry("war-status", area.warStatus()),
                Map.entry("neutral", Boolean.toString(area.neutral())),
                Map.entry("ruined", Boolean.toString(area.ruined())),
                Map.entry("plot-count", Integer.toString(area.plotCount())),
                Map.entry("resident-count", Integer.toString(area.residentCount())),
                Map.entry("residents", residentList),
                Map.entry("bank", details.bank()),
                Map.entry("tax", details.tax()),
                Map.entry("founded", details.founded()),
                Map.entry("board", details.board()),
                Map.entry("assistants", String.join(", ", details.assistants())),
                Map.entry("trusted", String.join(", ", details.trusted())),
                Map.entry("capital", Boolean.toString(details.capital())),
                Map.entry("pvp", Boolean.toString(details.pvp())),
                Map.entry("mobs", Boolean.toString(details.mobs())),
                Map.entry("explosion", Boolean.toString(details.explosion())),
                Map.entry("fire", Boolean.toString(details.fire())),
                Map.entry("public", Boolean.toString(details.isPublic())),
                Map.entry("upkeep", Boolean.toString(details.upkeep()))
        );
        String label = expand(style.label(), values, false);
        String detail = detail(style.popup(), style.popupTranslations(), style.label(), style.labelTranslations(),
                label, values, rawType);
        Integer rgb = switch (style.colorSource()) {
            case FIXED -> null;
            case TOWN -> area.townColor();
            case NATION -> area.nationColor();
            case OWNER -> ownerColor(area.owner());
        };
        Color line = new Color(rgb == null ? style.lineColor().rgb() : rgb, style.lineColor().opacity());
        Color fill = new Color(rgb == null ? style.fillColor().rgb() : rgb, style.fillColor().opacity());
        int index = 0;
        for (var footprint : area.footprints()) {
            Shape outline = shape(footprint.outline());
            Shape[] holes = footprint.holes().stream().map(BlueMapRenderer::shape).toArray(Shape[]::new);
            Marker marker;
            if (style.heightMode() == HeightMode.EXTRUDE) {
                float minY = Math.min(style.yLevel(), style.yLevel() + style.heightOffset());
                float maxY = Math.max(style.yLevel(), style.yLevel() + style.heightOffset());
                marker = ExtrudeMarker.builder()
                        .shape(outline, minY, maxY)
                        .holes(holes)
                        .centerPosition()
                        .label(label)
                        .detail(detail)
                        .listed(!area.layer().basic())
                        .lineColor(line)
                        .lineWidth(style.lineWidth())
                        .fillColor(fill)
                        .depthTestEnabled(style.depthTest())
                        .build();
            } else {
                marker = ShapeMarker.builder()
                        .shape(outline, height(style, area, outline))
                        .holes(holes)
                        .centerPosition()
                        .label(label)
                        .detail(detail)
                        .listed(!area.layer().basic())
                        .lineColor(line)
                        .lineWidth(style.lineWidth())
                        .fillColor(fill)
                        .depthTestEnabled(style.depthTest())
                        .build();
            }
            markers.put(area.id() + "." + index++, marker);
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
                .label(expand(style.label(), pointValues, false))
                .detail(detail(style.label(), style.translations(), pointValues, ""))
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

    private String detail(String template, Map<String, String> translations, Map<String, String> values, String rawType) {
        return detail(template, translations, "", Map.of(), "", values, rawType);
    }

    private String detail(String template, Map<String, String> translations, String defaultLabelTemplate,
                          Map<String, String> labelTranslations, String fallbackLabel,
                          Map<String, String> values, String rawType) {
        String fallback = expand(template, values, true);
        var locales = new TreeSet<>(translations.keySet());
        locales.addAll(labelTranslations.keySet());
        if (!rawType.isEmpty()) {
            locales.addAll(settings.plotTypeTranslations().keySet());
        }
        if (locales.isEmpty()) {
            return fallback;
        }
        var variants = new StringBuilder();
        boolean hasTranslation = false;
        boolean hasLabelTranslation = false;
        // Keep the server-rendered popup visible when the browser script is unavailable.
        for (String locale : locales) {
            Map<String, String> localized = localizedValues(values, rawType, locale);
            String popupTemplate = translations.getOrDefault(locale, template);
            String html = expand(popupTemplate, localized, true);
            String labelTemplate = labelTranslations.getOrDefault(locale, defaultLabelTemplate);
            String localizedLabel = labelTemplate.isEmpty() ? "" : expand(labelTemplate, localized, false);
            boolean labelDiffers = !localizedLabel.isEmpty() && !localizedLabel.equals(fallbackLabel);
            variants.append("<template data-towny-locale=\"").append(escapeHtml(locale)).append('\"');
            if (labelDiffers) {
                variants.append(" data-towny-label=\"").append(escapeHtml(localizedLabel)).append('\"');
                hasLabelTranslation = true;
            }
            if (html.equals(fallback)) {
                variants.append(" data-towny-fallback>");
            } else {
                variants.append('>').append(html);
                hasTranslation = true;
            }
            variants.append("</template>");
        }
        if (!hasTranslation && !hasLabelTranslation) {
            return fallback;
        }
        String defaultAttrs = hasLabelTranslation
                ? " data-towny-default data-towny-label=\"" + escapeHtml(fallbackLabel) + "\""
                : " data-towny-default";
        return "<div class=\"towny-control-map-popup\"><div" + defaultAttrs + ">" + fallback
                + "</div><div data-towny-translated hidden></div>" + variants + "</div>";
    }

    private Map<String, String> localizedValues(Map<String, String> values, String rawType, String locale) {
        if (rawType.isEmpty()) {
            return values;
        }
        String translated = settings.plotTypeTranslations().getOrDefault(locale, Map.of()).get(rawType);
        if (translated == null || translated.equals(values.get("type"))) {
            return values;
        }
        var copy = new HashMap<>(values);
        copy.put("type", translated);
        return copy;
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

    private static String expand(String template, Map<String, String> values, boolean html) {
        String resolved = resolveConditionals(template, values);
        if (!html) {
            return replacePlaceholders(resolved, values, false, null);
        }
        String[] segments = BR_SPLIT.split(resolved, -1);
        var kept = new ArrayList<String>(segments.length);
        for (String segment : segments) {
            boolean[] state = new boolean[2]; // [0] = hadPlaceholder, [1] = hadNonEmptyValue
            String expanded = replacePlaceholders(segment, values, true, state);
            if (!state[0] || state[1]) {
                kept.add(expanded);
            }
        }
        return String.join("<br>", kept);
    }

    private static String resolveConditionals(String template, Map<String, String> values) {
        if (!template.contains("{{#")) {
            return template;
        }
        return CONDITIONAL.matcher(template).replaceAll(match -> {
            String value = values.get(match.group(1));
            boolean truthy = value != null && !value.isEmpty() && !value.equals("0") && !value.equals("false");
            return Matcher.quoteReplacement(truthy ? match.group(2) : "");
        });
    }

    private static String replacePlaceholders(String template, Map<String, String> values, boolean html, boolean[] state) {
        return PLACEHOLDER.matcher(template).replaceAll(match -> {
            String key = match.group(1);
            String value = values.get(key);
            if (value == null) {
                return Matcher.quoteReplacement(match.group());
            }
            if (state != null) {
                state[0] = true;
                if (!value.isEmpty()) {
                    state[1] = true;
                }
            }
            return Matcher.quoteReplacement(html ? escapeHtml(value) : value);
        });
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

    private static String formatPrice(double price) {
        if (price < 0.0) {
            return "";
        }
        long rounded = Math.round(price);
        if (Math.abs(price - rounded) < 1e-6) {
            return Long.toString(rounded);
        }
        return String.format(Locale.ROOT, "%.2f", price);
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private record AreaMarkers(Area area, Map<String, Marker> markers) {}

    private record RenderedLayer(List<Area> areas, Map<String, AreaMarkers> markersByArea, MarkerSet set) {}

    private record RenderedWorld(List<Area> areas, Map<TerritoryLayer, RenderedLayer> layers, Map<TerritoryLayer, MarkerSet> sets) {}
}
