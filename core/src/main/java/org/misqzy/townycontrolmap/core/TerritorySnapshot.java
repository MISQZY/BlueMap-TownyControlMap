package org.misqzy.townycontrolmap.core;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record TerritorySnapshot(int cellSize, Map<UUID, Town> towns) {
    public TerritorySnapshot {
        if (cellSize <= 0) {
            throw new IllegalArgumentException("Towny cell size must be positive");
        }
        towns = Map.copyOf(towns);
    }

    public record Town(UUID id, String name, String mayor, int residentCount, List<String> residents, Set<Plot> plots,
                       List<Spawn> spawns, Integer mapColor, Nation nation, Integer nationMapColor,
                       boolean neutral, boolean ruined, boolean underAttack, String warStatus) {
        public Town {
            mayor = mayor == null ? "" : mayor;
            warStatus = warStatus == null ? "" : warStatus;
            residents = List.copyOf(residents);
            residentCount = Math.max(residentCount, residents.size());
            plots = Set.copyOf(plots);
            spawns = List.copyOf(spawns);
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
        TOWN("town-spawn"), OUTPOST("outpost-spawn"), NATION("nation-spawn");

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

    public record Cell(int x, int z) {}

    public record Owner(UUID id, String name) {}
}
