package org.misqzy.townycontrolmap.core;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import lombok.Builder;

public record TerritorySnapshot(int cellSize, Map<UUID, Town> towns) {
    public TerritorySnapshot {
        if (cellSize <= 0) {
            throw new IllegalArgumentException("Towny cell size must be positive");
        }
        towns = Map.copyOf(towns);
    }

    @Builder(toBuilder = true)
    public record Town(UUID id, String name, String mayor, int residentCount, List<String> residents, Set<Plot> plots,
                       List<Spawn> spawns, Integer mapColor, Nation nation, Integer nationMapColor,
                       boolean neutral, boolean ruined, boolean underAttack, String warStatus,
                       TownDetails details) {
        public Town {
            mayor = mayor == null ? "" : mayor;
            warStatus = warStatus == null ? "" : warStatus;
            residents = List.copyOf(residents);
            residentCount = Math.max(residentCount, residents.size());
            plots = Set.copyOf(plots);
            spawns = List.copyOf(spawns);
            details = details == null ? TownDetails.EMPTY : details;
        }

        public Town(UUID id, String name, String mayor, int residentCount, List<String> residents, Set<Plot> plots,
                    List<Spawn> spawns, Integer mapColor, Nation nation, Integer nationMapColor,
                    boolean neutral, boolean ruined, boolean underAttack, String warStatus) {
            this(id, name, mayor, residentCount, residents, plots, spawns, mapColor, nation, nationMapColor,
                    neutral, ruined, underAttack, warStatus, TownDetails.EMPTY);
        }

        public Town(UUID id, String name, String mayor, List<String> residents, Set<Plot> plots, List<Spawn> spawns,
                    Integer mapColor, Nation nation, Integer nationMapColor, boolean neutral, boolean ruined,
                    boolean underAttack, String warStatus) {
            this(id, name, mayor, residents.size(), residents, plots, spawns, mapColor, nation, nationMapColor,
                    neutral, ruined, underAttack, warStatus);
        }

        public Town(UUID id, String name, String mayor, List<String> residents, Set<Plot> plots, List<Spawn> spawns,
                    Integer mapColor, Nation nation, Integer nationMapColor, boolean neutral, boolean ruined) {
            this(id, name, mayor, residents.size(), residents, plots, spawns, mapColor, nation, nationMapColor,
                    neutral, ruined, false, "");
        }

        public Town(UUID id, String name, String mayor, List<String> residents, Set<Plot> plots, List<Spawn> spawns,
                    Integer mapColor, Nation nation, Integer nationMapColor) {
            this(id, name, mayor, residents.size(), residents, plots, spawns, mapColor, nation, nationMapColor,
                    false, false, false, "");
        }

        public Town(UUID id, String name, List<String> residents, Set<Plot> plots, List<Spawn> spawns,
                    Integer mapColor, Nation nation, Integer nationMapColor) {
            this(id, name, "", residents.size(), residents, plots, spawns, mapColor, nation, nationMapColor,
                    false, false, false, "");
        }

        public Town(UUID id, String name, List<String> residents, Set<Plot> plots, List<Spawn> spawns) {
            this(id, name, "", residents.size(), residents, plots, spawns, null, null, null, false, false, false, "");
        }
    }

    public record Nation(UUID id, String name, String king, Integer mapColor, Spawn spawn,
                         boolean neutral, List<String> enemies) {
        public Nation {
            king = king == null ? "" : king;
            enemies = List.copyOf(enemies);
        }

        public Nation(UUID id, String name, String king, Integer mapColor, Spawn spawn) {
            this(id, name, king, mapColor, spawn, false, List.of());
        }

        public Nation(UUID id, String name, Integer mapColor, Spawn spawn) {
            this(id, name, "", mapColor, spawn, false, List.of());
        }
    }

    public enum SpawnType {
        TOWN("town-spawn"),
        OUTPOST("outpost-spawn"),
        NATION("nation-spawn"),
        CAPITAL("capital-spawn"),
        RUINED("ruined-spawn"),
        WAR("war-spawn"),
        SIEGE_FLAG("siege-flag");

        private final String key;

        SpawnType(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }

    public record Spawn(UUID world, double x, double y, double z, SpawnType type) {
        public Spawn(UUID world, double x, double y, double z) {
            this(world, x, y, z, SpawnType.TOWN);
        }

        public double distanceSquared(double otherX, double otherZ) {
            double dx = x - otherX;
            double dz = z - otherZ;
            return dx * dx + dz * dz;
        }
    }

    public record Plot(UUID world, Cell cell, String type, Owner owner, double price) {
        public Plot(UUID world, Cell cell, String type, Owner owner) {
            this(world, cell, type, owner, -1.0);
        }

        public boolean forSale() {
            return price >= 0.0;
        }
    }

    public record TownDetails(String bank, String tax, String founded, String board,
                              List<String> assistants, List<String> trusted,
                              boolean capital, boolean pvp, boolean mobs,
                              boolean explosion, boolean fire, boolean isPublic, boolean upkeep) {
        public static final TownDetails EMPTY = new TownDetails("", "", "", "", List.of(), List.of(),
                false, false, false, false, false, false, false);

        public TownDetails {
            bank = bank == null ? "" : bank;
            tax = tax == null ? "" : tax;
            founded = founded == null ? "" : founded;
            board = board == null ? "" : board;
            assistants = List.copyOf(assistants);
            trusted = List.copyOf(trusted);
        }
    }

    public record Cell(int x, int z) {}

    public record Owner(UUID id, String name) {}
}
