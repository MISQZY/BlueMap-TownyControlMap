package org.misqzy.townycontrolmap.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.configuration.ConfigurationSection;

public record IntegrationSettings(boolean placeholderApiEnabled, boolean flectonePulseMessageDispatch,
                                  boolean siegeWarEnabled, boolean townyWarEnabled,
                                  List<NameReplacement> townNameReplacements) {
    public IntegrationSettings {
        townNameReplacements = List.copyOf(townNameReplacements);
    }

    public IntegrationSettings(boolean placeholderApiEnabled, boolean flectonePulseMessageDispatch,
                               List<NameReplacement> townNameReplacements) {
        this(placeholderApiEnabled, flectonePulseMessageDispatch, false, false, townNameReplacements);
    }

    static IntegrationSettings load(ConfigurationSection config) {
        boolean placeholderApi = bool(config, "placeholderapi.enabled");
        boolean pulseEnabled = bool(config, "flectonepulse.enabled");
        boolean pulseDispatch = bool(config, "flectonepulse.message-dispatch");
        boolean siegeWar = bool(config, "siegewar.enabled");
        boolean townyWar = bool(config, "towny-war.enabled");

        String path = "towny.town-names.replacements";
        var entries = config.getList(path);
        if (entries == null) {
            throw new IllegalArgumentException(path + " must be a list");
        }
        var replacements = new ArrayList<NameReplacement>();
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> rule) || !(rule.get("from") instanceof String from) || from.isEmpty()
                    || !(rule.get("to") instanceof String to)) {
                throw new IllegalArgumentException(path + " entries must have a non-empty from and a string to");
            }
            replacements.add(new NameReplacement(from, to));
        }
        return new IntegrationSettings(placeholderApi, pulseEnabled && pulseDispatch, siegeWar, townyWar, replacements);
    }

    private static boolean bool(ConfigurationSection config, String path) {
        if (config.get(path) instanceof Boolean value) {
            return value;
        }
        throw new IllegalArgumentException(path + " must be a boolean");
    }

    public String formatTownName(String name) {
        for (NameReplacement rule : townNameReplacements) {
            name = name.replace(rule.from(), rule.to());
        }
        return name;
    }

    public record NameReplacement(String from, String to) {}
}
