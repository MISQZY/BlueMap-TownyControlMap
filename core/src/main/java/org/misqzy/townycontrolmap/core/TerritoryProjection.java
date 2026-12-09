package org.misqzy.townycontrolmap.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.misqzy.townycontrolmap.core.TerritoryLayer.Group;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Town;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.TownDetails;

public final class TerritoryProjection {
    private final Set<TerritoryLayer> layers;
    private final Map<TerritoryLayer, Set<String>> plotTypes;
    private Map<UUID, ProjectedTown> previous = Map.of();
    private final Map<UUID, Set<UUID>> nationTowns = new HashMap<>();
    private Map<NationWorld, ProjectedNation> previousNations = Map.of();
    private Map<UUID, List<Area>> previousWorlds = Map.of();

    public TerritoryProjection(Set<TerritoryLayer> layers, Map<TerritoryLayer, Set<String>> plotTypes) {
        this.layers = Set.copyOf(layers);
        this.plotTypes = Map.copyOf(plotTypes);
    }

    public Map<UUID, List<Area>> project(TerritorySnapshot snapshot) {
        Map<UUID, ProjectedTown> projected = new HashMap<>();
        Set<UUID> changedNations = new HashSet<>();
        Set<UUID> touchedWorlds = new HashSet<>();
        boolean changed = snapshot.towns().size() != previous.size();
        for (var entry : snapshot.towns().entrySet()) {
            Town town = entry.getValue();
            ProjectedTown cached = previous.get(entry.getKey());
            if (cached == null || cached.cellSize() != snapshot.cellSize() || !cached.town().equals(town)) {
                if (cached != null) {
                    untrackNationTown(changedNations, cached.town());
                    cached.areas().forEach(area -> touchedWorlds.add(area.world()));
                }
                trackNationTown(changedNations, town);
                cached = projectTown(town, snapshot.cellSize(), cached);
                cached.areas().forEach(area -> touchedWorlds.add(area.world()));
                changed = true;
            }
            projected.put(entry.getKey(), cached);
        }
        if (!changed) {
            return previousWorlds;
        }

        Map<UUID, List<Area>> worlds = new HashMap<>();
        for (ProjectedTown cached : projected.values()) {
            for (Area area : cached.areas()) {
                worlds.computeIfAbsent(area.world(), ignored -> new ArrayList<>()).add(area);
            }
        }
        previous.forEach((id, town) -> {
            if (!projected.containsKey(id)) {
                untrackNationTown(changedNations, town.town());
                town.areas().forEach(area -> touchedWorlds.add(area.world()));
            }
        });
        previous = Map.copyOf(projected);
        if (layers.contains(TerritoryLayer.NATIONS)) {
            projectNations(snapshot, worlds, changedNations, touchedWorlds);
        }
        worlds.replaceAll((world, areas) -> {
            if (!touchedWorlds.contains(world)) {
                List<Area> reused = previousWorlds.get(world);
                if (reused != null) {
                    return reused;
                }
            }
            return List.copyOf(areas);
        });
        previousWorlds = Map.copyOf(worlds);
        return previousWorlds;
    }

    private void trackNationTown(Set<UUID> changed, Town town) {
        if (town.nation() != null) {
            UUID nationId = town.nation().id();
            changed.add(nationId);
            nationTowns.computeIfAbsent(nationId, ignored -> new HashSet<>()).add(town.id());
        }
    }

    private void untrackNationTown(Set<UUID> changed, Town town) {
        if (town.nation() != null) {
            UUID nationId = town.nation().id();
            changed.add(nationId);
            Set<UUID> members = nationTowns.get(nationId);
            if (members != null) {
                members.remove(town.id());
                if (members.isEmpty()) {
                    nationTowns.remove(nationId);
                }
            }
        }
    }

    private ProjectedTown projectTown(Town town, int cellSize, ProjectedTown previousTown) {
        Map<Set<Cell>, List<Footprint>> previousGeometries =
                previousTown != null && previousTown.cellSize() == cellSize ? previousTown.geometries() : Map.of();
        Map<AreaKey, Set<Cell>> groups = new HashMap<>();
        boolean atWar = (town.nation() != null && !town.nation().enemies().isEmpty()) || town.underAttack();
        boolean neutral = town.neutral() || (town.nation() != null && town.nation().neutral());
        for (Plot plot : town.plots()) {
            for (TerritoryLayer layer : layers) {
                if (layer.kind() == TerritoryLayer.Kind.AT_WAR && !atWar) {
                    continue;
                }
                if (layer.kind() == TerritoryLayer.Kind.RUINED && !town.ruined()) {
                    continue;
                }
                if (layer.kind() == TerritoryLayer.Kind.NEUTRAL && !neutral) {
                    continue;
                }
                Group group = layer.group(plot, plotTypes.getOrDefault(layer, Set.of()));
                if (group != null) {
                    var key = new AreaKey(plot.world(), layer, group);
                    groups.computeIfAbsent(key, ignored -> new HashSet<>()).add(plot.cell());
                }
            }
        }

        Map<Set<Cell>, List<Footprint>> geometries = new HashMap<>();
        var spawnsByWorld = town.spawns().stream().collect(Collectors.groupingBy(Spawn::world));
        List<Area> areas = new ArrayList<>();
        List<String> enemies = town.nation() == null ? List.of() : town.nation().enemies();
        groups.forEach((key, cells) -> {
            Group group = key.group();
            var footprints = geometries.computeIfAbsent(cells, sameCells -> {
                List<Footprint> cached = previousGeometries.get(sameCells);
                return cached != null ? cached : PlotGeometry.merge(sameCells, cellSize);
            });
            String id = group.id().isEmpty() ? town.id().toString() : town.id() + "." + group.id();
            String nation = town.nation() == null ? "" : town.nation().name();
            String king = town.nation() == null ? "" : town.nation().king();
            areas.add(new Area(key.world(), key.layer(), id, town.name(), nation, town.mayor(), king,
                    cells.size(), town.residentCount(), town.residents(), group.owner(), group.type(), group.price(),
                    neutral, town.ruined(), town.warStatus(), enemies, footprints,
                    spawnsByWorld.getOrDefault(key.world(), List.of()), town.mapColor(), town.nationMapColor(),
                    null, town.details()));
        });
        return new ProjectedTown(cellSize, town, List.copyOf(areas), Map.copyOf(geometries));
    }

    private void projectNations(TerritorySnapshot snapshot, Map<UUID, List<Area>> worlds, Set<UUID> changedNations,
                                Set<UUID> touchedWorlds) {
        if (changedNations.isEmpty()) {
            previousNations.forEach((key, cached) ->
                    worlds.computeIfAbsent(key.world(), ignored -> new ArrayList<>()).add(cached.area()));
            return;
        }

        Map<NationWorld, NationTerritory> territories = new HashMap<>();
        for (UUID nationId : changedNations) {
            for (UUID townId : nationTowns.getOrDefault(nationId, Set.of())) {
                Town town = snapshot.towns().get(townId);
                if (town == null || town.nation() == null) {
                    continue;
                }
                for (Plot plot : town.plots()) {
                    var key = new NationWorld(town.nation(), plot.world());
                    territories.computeIfAbsent(key, ignored -> new NationTerritory()).cells.add(plot.cell());
                }
                for (Spawn spawn : town.spawns()) {
                    var key = new NationWorld(town.nation(), spawn.world());
                    territories.computeIfAbsent(key, ignored -> new NationTerritory()).spawns.add(spawn);
                }
                if (town.nation().spawn() != null) {
                    var key = new NationWorld(town.nation(), town.nation().spawn().world());
                    territories.computeIfAbsent(key, ignored -> new NationTerritory());
                }
            }
        }

        Map<NationWorld, ProjectedNation> next = new HashMap<>();
        previousNations.forEach((key, cached) -> {
            if (!changedNations.contains(key.nation().id())) {
                next.put(key, cached);
            } else {
                touchedWorlds.add(key.world());
            }
        });
        territories.forEach((key, territory) -> {
            Spawn spawn = key.nation().spawn();
            Spawn spawnInWorld = spawn != null && spawn.world().equals(key.world()) ? spawn : null;
            if (territory.cells.isEmpty() && spawnInWorld == null) {
                return;
            }
            var cached = previousNations.get(key);
            if (cached == null || cached.cellSize() != snapshot.cellSize() || !cached.cells().equals(territory.cells)
                    || !cached.spawns().equals(territory.spawns)) {
                touchedWorlds.add(key.world());
                var area = new Area(key.world(), TerritoryLayer.NATIONS, key.nation().id().toString(), "",
                        key.nation().name(), "", key.nation().king(), territory.cells.size(), 0, List.of(), "", "", -1.0,
                        key.nation().neutral(), false, "", key.nation().enemies(),
                        PlotGeometry.merge(territory.cells, snapshot.cellSize()),
                        List.copyOf(territory.spawns), null, key.nation().mapColor(), spawnInWorld, TownDetails.EMPTY);
                cached = new ProjectedNation(snapshot.cellSize(), Set.copyOf(territory.cells),
                        Set.copyOf(territory.spawns), area);
            }
            next.put(key, cached);
        });
        previousNations = Map.copyOf(next);
        previousNations.forEach((key, cached) ->
                worlds.computeIfAbsent(key.world(), ignored -> new ArrayList<>()).add(cached.area()));
    }

    public record Area(UUID world, TerritoryLayer layer, String id, String town, String nation, String mayor,
                       String king, int plotCount, int residentCount, List<String> residents, String owner, String type,
                       double price, boolean neutral, boolean ruined, String warStatus, List<String> enemies,
                       List<Footprint> footprints, List<Spawn> spawns, Integer townColor, Integer nationColor,
                       Spawn nationSpawn, TownDetails details) {
        public Area {
            mayor = mayor == null ? "" : mayor;
            king = king == null ? "" : king;
            warStatus = warStatus == null ? "" : warStatus;
            residents = List.copyOf(residents);
            residentCount = Math.max(residentCount, residents.size());
            enemies = List.copyOf(enemies);
            spawns = List.copyOf(spawns);
            details = details == null ? TownDetails.EMPTY : details;
        }

        public Area(UUID world, TerritoryLayer layer, String id, String town, String nation, String mayor,
                    String king, int plotCount, int residentCount, List<String> residents, String owner, String type,
                    double price, boolean neutral, boolean ruined, String warStatus, List<String> enemies,
                    List<Footprint> footprints, List<Spawn> spawns, Integer townColor, Integer nationColor,
                    Spawn nationSpawn) {
            this(world, layer, id, town, nation, mayor, king, plotCount, residentCount, residents, owner, type,
                    price, neutral, ruined, warStatus, enemies, footprints, spawns, townColor, nationColor,
                    nationSpawn, TownDetails.EMPTY);
        }

        public Area(UUID world, TerritoryLayer layer, String id, String town, String nation, String mayor,
                    String king, int plotCount, List<String> residents, String owner, String type, double price,
                    boolean neutral, boolean ruined, String warStatus, List<String> enemies,
                    List<Footprint> footprints, List<Spawn> spawns, Integer townColor, Integer nationColor,
                    Spawn nationSpawn) {
            this(world, layer, id, town, nation, mayor, king, plotCount, residents.size(), residents, owner, type,
                    price, neutral, ruined, warStatus, enemies, footprints, spawns, townColor, nationColor,
                    nationSpawn);
        }
    }

    private record AreaKey(UUID world, TerritoryLayer layer, Group group) {}

    private record ProjectedTown(int cellSize, Town town, List<Area> areas, Map<Set<Cell>, List<Footprint>> geometries) {}

    private record NationWorld(Nation nation, UUID world) {}

    private static final class NationTerritory {
        private final Set<Cell> cells = new HashSet<>();
        private final Set<Spawn> spawns = new HashSet<>();
    }

    private record ProjectedNation(int cellSize, Set<Cell> cells, Set<Spawn> spawns, Area area) {}
}
