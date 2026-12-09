package org.misqzy.townycontrolmap.config;

import java.util.EnumMap;
import java.util.Map;

import org.bukkit.configuration.ConfigurationSection;

public enum CommandMessage {
    USAGE("usage"),
    NO_PERMISSION("no-permission"),
    RELOAD_STARTED("reload-started"),
    RELOAD_IN_PROGRESS("reload-in-progress"),
    RELOAD_SUCCESS("reload-success"),
    RELOAD_FAILED("reload-failed"),
    RESCAN_STARTED("rescan-started"),
    STATUS("status"),
    STATUS_WAITING("status-waiting"),
    STATUS_ERROR("status-error"),
    STATUS_FULL("status-full"),
    STATUS_DELTA("status-delta"),
    DEBUG_USAGE("debug-usage"),
    DEBUG_NOT_FOUND("debug-not-found"),
    DEBUG_INFO("debug-info");

    private final String key;

    CommandMessage(String key) {
        this.key = "commands." + key;
    }

    static Map<CommandMessage, String> load(ConfigurationSection messages) {
        var result = new EnumMap<CommandMessage, String>(CommandMessage.class);
        for (CommandMessage message : values()) {
            Object value = messages.get(message.key);
            if (!(value instanceof String text)) {
                throw new IllegalArgumentException(message.key + " must be a string");
            }
            result.put(message, text);
        }
        return Map.copyOf(result);
    }
}
