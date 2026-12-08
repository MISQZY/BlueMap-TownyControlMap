package org.misqzy.townycontrolmap.towny;

import java.util.Map;
import java.util.UUID;

public final class TownPlaceholderData {
    private volatile Map<UUID, Values> residents = Map.of();

    public Values get(UUID resident) {
        return residents.getOrDefault(resident, Values.EMPTY);
    }

    void update(Map<UUID, Values> next) {
        residents = Map.copyOf(next);
    }

    public record Values(String town, String nation, int residentCount, int claimedPlots) {
        private static final Values EMPTY = new Values("", "", 0, 0);
    }
}
