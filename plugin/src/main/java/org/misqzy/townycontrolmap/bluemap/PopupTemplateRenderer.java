package org.misqzy.townycontrolmap.bluemap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import lombok.RequiredArgsConstructor;
import org.misqzy.townycontrolmap.core.TerritoryProjection.Area;

@RequiredArgsConstructor
final class PopupTemplateRenderer {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z0-9-]+)}");
    private static final Pattern CONDITIONAL = Pattern.compile("\\{\\{#([a-z0-9-]+)}}(.*?)\\{\\{/\\1}}", Pattern.DOTALL);
    private static final Pattern BR_SPLIT = Pattern.compile("(?i)<br\\s*/?>");

    private final Map<String, Map<String, String>> plotTypeTranslations;

    Map<String, String> buildValues(Area area, int residentListLimit, Map<String, String> plotTypeLabels) {
        List<String> residents = area.residents();
        int visible = Math.min(residents.size(), residentListLimit);
        String residentList = String.join(", ", residents.subList(0, visible));
        if (visible > 0 && residents.size() > visible) {
            residentList += " (+" + (residents.size() - visible) + ")";
        }
        String rawType = area.type();
        String displayType = rawType.isEmpty() ? "" : plotTypeLabels.getOrDefault(rawType, rawType);
        var details = area.details();
        return Map.ofEntries(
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
    }

    String detail(String template, Map<String, String> translations, Map<String, String> values, String rawType) {
        return detail(template, translations, "", Map.of(), "", values, rawType);
    }

    String detail(String template, Map<String, String> translations, String defaultLabelTemplate,
                  Map<String, String> labelTranslations, String fallbackLabel,
                  Map<String, String> values, String rawType) {
        String fallback = expand(template, values, true);
        var locales = new TreeSet<>(translations.keySet());
        locales.addAll(labelTranslations.keySet());
        if (!rawType.isEmpty()) {
            locales.addAll(plotTypeTranslations.keySet());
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

    String expand(String template, Map<String, String> values, boolean html) {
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

    private Map<String, String> localizedValues(Map<String, String> values, String rawType, String locale) {
        if (rawType.isEmpty()) {
            return values;
        }
        String translated = plotTypeTranslations.getOrDefault(locale, Map.of()).get(rawType);
        if (translated == null || translated.equals(values.get("type"))) {
            return values;
        }
        var copy = new HashMap<>(values);
        copy.put("type", translated);
        return copy;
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
}
