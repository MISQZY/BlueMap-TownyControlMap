package org.misqzy.townycontrolmap.towny;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class TownPlaceholderData {
    private final ConcurrentHashMap<UUID, Values> residents = new ConcurrentHashMap<>();

    public Values get(UUID resident) {
        return residents.getOrDefault(resident, Values.EMPTY);
    }

    void replaceAll(Map<UUID, Values> next) {
        residents.keySet().retainAll(next.keySet());
        residents.putAll(next);
    }

    void remove(UUID id, Values expected) {
        residents.remove(id, expected);
    }

    void put(UUID id, Values values) {
        residents.put(id, values);
    }

    public record Values(String town, String nation, int residentCount, int claimedPlots) {
        private static final Values EMPTY = new Values("", "", 0, 0);
    }
}
