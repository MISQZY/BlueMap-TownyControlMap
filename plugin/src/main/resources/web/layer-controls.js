(() => {
    const scriptUrl = document.currentScript?.src || location.href;
    const settingsUrl = new URL("controls-settings.txt", scriptUrl);
    let labels = new URLSearchParams();
    let settingsBody;
    const layerLabels = new Map();
    const renderOrders = new Map();
    const groupHeadings = new Map();
    const popupSelector = ".towny-control-map-popup";
    const activeTemplates = new WeakMap();
    const visibilityStorageKey = "towny-control-map.hidden-layers";
    let appliedShapes = new WeakMap();
    let appliedPointLocales = new WeakMap();
    let previousVisibility = loadVisibility();
    let button = null;
    let searchInput = null;
    let filterQuery = "";

    function loadVisibility() {
        try {
            const raw = localStorage.getItem(visibilityStorageKey);
            return raw ? new Map(JSON.parse(raw)) : null;
        } catch {
            return null;
        }
    }

    function saveVisibility(visibility) {
        try {
            if (visibility) {
                localStorage.setItem(visibilityStorageKey, JSON.stringify([...visibility.entries()]));
            } else {
                localStorage.removeItem(visibilityStorageKey);
            }
        } catch {
            // Ignore storage errors in restricted browser contexts.
        }
    }

    function restoreVisibility() {
        if (previousVisibility) {
            for (const [id, set] of managedSets(markerSets())) {
                if (previousVisibility.has(id)) {
                    set.visible = previousVisibility.get(id);
                }
            }
            previousVisibility = null;
            saveVisibility(null);
        }
    }

    function createButton() {
        const button = document.createElement("button");
        button.id = "towny-control-map-towns-button";
        button.type = "button";
        button.className = "towny-control-map-towns-button";
        button.addEventListener("click", () => {
            if (previousVisibility) {
                restoreVisibility();
            } else {
                previousVisibility = new Map();
                saveVisibility(previousVisibility);
            }
            updateControls();
        });
        return button;
    }

    async function readSettings() {
        try {
            const response = await fetch(settingsUrl, {cache: "no-store"});
            if (!response.ok) {
                return;
            }
            const body = await response.text();
            if (body === settingsBody) {
                return;
            }
            settingsBody = body;
            appliedShapes = new WeakMap();
            appliedPointLocales = new WeakMap();
            labels = new URLSearchParams(body);
            if (labels.get("toolbar") !== "true" && button) {
                restoreVisibility();
                button.remove();
                button = null;
            }
            layerLabels.clear();
            renderOrders.clear();
            for (const [key, label] of labels) {
                if (key.startsWith("layer.")) {
                    layerLabels.set(key.slice("layer.".length), label);
                } else if (key.startsWith("render-order.")) {
                    renderOrders.set(key.slice("render-order.".length), Number(label));
                }
            }
            if (labels.get("toolbar") === "true" && !button) {
                button = createButton();
            }
            updateControls();
        } catch {
            // BlueMap may be temporarily unavailable while it restarts.
        }
    }

    function markerSets() {
        return window.bluemap?.mapViewer?.markers?.markerSets;
    }

    function managedSets(sets) {
        return [...layerLabels.keys()].map(id => [id, sets?.get(id)])
            .filter(([, set]) => set && set.data?.toggleable !== false);
    }

    function translated(prefix, locale) {
        return labels.get(prefix + locale) || labels.get(prefix + locale.split("_")[0]);
    }

    function localizedLabel(id, locale) {
        return translated("label." + id + ".", locale) || layerLabels.get(id);
    }

    function currentLocale() {
        return (document.documentElement.lang || navigator.language || "").toLowerCase().replaceAll("-", "_");
    }

    function updateControls() {
        const locale = currentLocale();
        const sets = markerSets();
        for (const id of layerLabels.keys()) {
            const set = sets?.get(id);
            const label = localizedLabel(id, locale);
            if (!set) {
                continue;
            }
            if (set.data.label !== label) {
                set.data.label = label;
            }
            for (const marker of set.markers.values()) {
                if (marker.data.type === "shape") {
                    orderShape(marker, renderOrders.get(id));
                } else if (marker.data.type === "poi") {
                    localizePoint(marker, locale);
                }
            }
        }
        if (button) {
            const managed = managedSets(sets);
            if (previousVisibility) {
                let updated = false;
                for (const [id, set] of managed) {
                    if (!previousVisibility.has(id)) {
                        previousVisibility.set(id, set.visible);
                        updated = true;
                    }
                    // This is a temporary override of the native per-layer preferences.
                    set.visible = false;
                }
                if (updated) {
                    saveVisibility(previousVisibility);
                }
            }
            const action = previousVisibility ? "show" : "hide";
            const prefix = "toolbar." + action + ".";
            updateButton(managed, translated(prefix, locale) || labels.get(prefix + "en"));
        }
        updateGroupHeadings(locale, sets);
        updateMarkerFilter(locale);
    }

    function orderShape(marker, order) {
        if (!marker.fill?.material || !marker.border?.material || !Number.isFinite(order)) {
            return;
        }
        if (appliedShapes.get(marker) === order) {
            return;
        }
        marker.fill.renderOrder = order * 2;
        marker.border.renderOrder = order * 2 + 1;
        // Keep terrain depth tests while letting overlapping overlays blend in the configured order.
        marker.fill.material.depthWrite = false;
        marker.border.material.depthWrite = false;
        appliedShapes.set(marker, order);
    }

    function localizePoint(marker, locale) {
        const popup = marker.labelElement?.querySelector(popupSelector);
        if (!popup) {
            return;
        }
        if (appliedPointLocales.get(marker) === locale && activeTemplates.has(popup)) {
            return;
        }
        updatePopup(popup, locale);
        const text = popup.querySelector(":scope > div:not([hidden])")?.textContent;
        if (text && marker.data.label !== text) {
            marker.data.label = text;
            if (marker.iconElement) {
                marker.iconElement.alt = text;
            }
        }
        appliedPointLocales.set(marker, locale);
    }

    function toggleGroup(group) {
        const sets = markerSets();
        const groupSets = managedSets(sets).filter(([id]) => labels.get("group-of." + id) === group);
        if (!groupSets.length) {
            return;
        }
        const anyVisible = groupSets.some(([, set]) => set.visible);
        for (const [, set] of groupSets) {
            set.visible = !anyVisible;
        }
        updateControls();
    }

    function updateGroupHeadings(locale, sets) {
        const firstItems = new Map();
        for (const item of document.querySelectorAll(".side-menu .marker-set[title]")) {
            const group = labels.get("group-of." + item.title);
            if (group && !firstItems.has(group)) {
                firstItems.set(group, item);
            }
        }
        for (const [group, heading] of groupHeadings) {
            if (!firstItems.has(group)) {
                heading.remove();
            }
        }
        for (const [group, item] of firstItems) {
            if (!groupHeadings.has(group)) {
                const heading = document.createElement("div");
                heading.className = "towny-control-map-layer-heading";
                heading.setAttribute("role", "heading");
                heading.setAttribute("aria-level", "3");
                const title = document.createElement("span");
                const toggle = document.createElement("button");
                toggle.type = "button";
                toggle.className = "towny-control-map-group-toggle";
                toggle.addEventListener("click", () => toggleGroup(group));
                heading.append(title, toggle);
                groupHeadings.set(group, heading);
            }
            const heading = groupHeadings.get(group);
            const title = heading.firstElementChild;
            const toggle = heading.lastElementChild;
            const prefix = "group." + group + ".";
            const label = translated(prefix, locale) || labels.get(prefix + "en") || group;
            if (title.textContent !== label) {
                title.textContent = label;
            }
            const groupSets = managedSets(sets).filter(([id]) => labels.get("group-of." + id) === group);
            const anyVisible = groupSets.some(([, set]) => set.visible);
            const pressed = String(anyVisible);
            if (toggle.getAttribute("aria-pressed") !== pressed) {
                toggle.setAttribute("aria-pressed", pressed);
                toggle.textContent = anyVisible ? "●" : "○";
            }
            if (item.previousElementSibling !== heading) {
                item.before(heading);
            }
        }
    }

    function updateMarkerFilter(locale) {
        const firstMarker = document.querySelector(".side-menu .marker");
        const firstHeading = document.querySelector(".side-menu .towny-control-map-layer-heading");
        const anchor = firstMarker || firstHeading;
        if (!anchor) {
            if (searchInput) {
                searchInput.remove();
            }
            return;
        }
        if (!searchInput) {
            searchInput = document.createElement("input");
            searchInput.type = "search";
            searchInput.className = "towny-control-map-search";
            searchInput.addEventListener("input", () => {
                filterQuery = searchInput.value.trim().toLowerCase();
                applyMarkerFilter();
            });
        }
        const placeholder = locale.startsWith("ru") ? "Поиск маркеров…" : "Filter markers…";
        if (searchInput.placeholder !== placeholder) {
            searchInput.placeholder = placeholder;
            searchInput.setAttribute("aria-label", placeholder);
        }
        if (firstMarker && firstMarker.previousElementSibling !== searchInput && !firstMarker.previousElementSibling?.classList?.contains("marker")) {
            firstMarker.before(searchInput);
        } else if (!firstMarker && firstHeading && firstHeading.previousElementSibling !== searchInput) {
            firstHeading.before(searchInput);
        }
        applyMarkerFilter();
    }

    function applyMarkerFilter() {
        for (const item of document.querySelectorAll(".side-menu .marker")) {
            const hidden = Boolean(filterQuery) && !item.textContent.toLowerCase().includes(filterQuery);
            if (item.hidden !== hidden) {
                item.hidden = hidden;
            }
        }
    }

    function updatePopup(popup, locale) {
        const language = locale.split("_")[0];
        const templates = [...popup.querySelectorAll(":scope > template[data-towny-locale]")];
        const template = templates.find(item => item.dataset.townyLocale === locale)
            || templates.find(item => item.dataset.townyLocale === language);
        const translation = template?.hasAttribute("data-towny-fallback") ? undefined : template;
        if (activeTemplates.get(popup) === translation) {
            return;
        }

        const fallback = popup.querySelector(":scope > [data-towny-default]");
        const translated = popup.querySelector(":scope > [data-towny-translated]");
        fallback.hidden = Boolean(translation);
        translated.hidden = !translation;
        translated.replaceChildren(...(translation ? [translation.content.cloneNode(true)] : []));
        activeTemplates.set(popup, translation);
    }

    function updateButton(sets, label) {
        const toolbar = document.querySelector("#app .control-bar");
        if (!toolbar) {
            return;
        }

        const compass = toolbar.querySelector(":scope > .compass");
        if (button.parentElement !== toolbar || (compass && button.nextElementSibling !== compass)) {
            toolbar.insertBefore(button, compass);
        }

        if (button.title !== label) {
            button.title = label;
            button.setAttribute("aria-label", label);
        }
        button.disabled = !previousVisibility && !sets.some(([, set]) => set.markers?.size);
        const pressed = String(previousVisibility !== null);
        if (button.getAttribute("aria-pressed") !== pressed) {
            button.setAttribute("aria-pressed", pressed);
        }
    }

    readSettings();
    window.setInterval(readSettings, 15000);
    new MutationObserver(() => {
        updateControls();
        const locale = currentLocale();
        document.querySelectorAll(popupSelector).forEach(popup => updatePopup(popup, locale));
    }).observe(document.documentElement, {attributes: true, attributeFilter: ["lang"]});

    const mapContainer = document.getElementById("map-container");
    if (mapContainer) {
        new MutationObserver(records => {
            const locale = currentLocale();
            for (const record of records) {
                for (const node of record.addedNodes) {
                    if (!(node instanceof Element)) {
                        continue;
                    }
                    if (node.matches(popupSelector)) {
                        updatePopup(node, locale);
                    }
                    node.querySelectorAll(popupSelector).forEach(popup => updatePopup(popup, locale));
                }
            }
        }).observe(mapContainer, {childList: true, subtree: true});
    }
    // BlueMap refreshes marker sets and visibility without emitting a toolbar event.
    window.setInterval(updateControls, 500);
})();
