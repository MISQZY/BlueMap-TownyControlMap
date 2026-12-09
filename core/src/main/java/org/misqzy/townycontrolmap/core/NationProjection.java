package org.misqzy.townycontrolmap.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.misqzy.townycontrolmap.core.TerritoryProjection.Area;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Town;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.TownDetails;

final class NationProjection {
    private final Map<UUID, Set<UUID>> nationTowns = new HashMap<>();
    private Map<NationWorld, ProjectedNation> previousNations = Map.of();

    void trackTown(Set<UUID> changed, Town town) {
        if (town.nation() != null) {
            UUID nationId = town.nation().id();
            changed.add(nationId);
            nationTowns.computeIfAbsent(nationId, ignored -> new HashSet<>()).add(town.id());
        }
    }

    void untrackTown(Set<UUID> changed, Town town) {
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

    void project(TerritorySnapshot snapshot, Map<UUID, List<Area>> worlds, Set<UUID> changedNations,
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

    private record NationWorld(Nation nation, UUID world) {}

    private static final class NationTerritory {
        private final Set<Cell> cells = new HashSet<>();
        private final Set<Spawn> spawns = new HashSet<>();
    }

    private record ProjectedNation(int cellSize, Set<Cell> cells, Set<Spawn> spawns, Area area) {}
}
