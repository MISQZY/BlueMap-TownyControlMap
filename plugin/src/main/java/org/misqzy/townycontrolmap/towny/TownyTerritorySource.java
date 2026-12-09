package org.misqzy.townycontrolmap.towny;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import com.palmergames.bukkit.towny.Towny;
import org.misqzy.townycontrolmap.core.TerritorySnapshot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Town;
import org.misqzy.townycontrolmap.integration.WarIntegrations;
import org.misqzy.townycontrolmap.towny.TownyCaptureSession.Captured;
import org.misqzy.townycontrolmap.towny.TownyCaptureSession.TownData;

public final class TownyTerritorySource {
    private final TownPlaceholderData placeholders;
    private final UnaryOperator<String> townNameFormatter;
    private final Set<String> ignoredWorlds;
    private final Set<String> ignoredTowns;
    private final WarIntegrations warIntegrations;
    private final boolean includeResidentNames;
    private final int minTownBlocks;
    private final int minResidents;
    private final Map<UUID, PreparedTown> preparedTowns = new HashMap<>();
    private final Map<UUID, Set<UUID>> nationTownIds = new HashMap<>();
    private final Map<UUID, Nation> preparedNations = new HashMap<>();
    private final Set<UUID> underAttackTowns = new HashSet<>();
    private long totalClaimedPlots;

    public TownyTerritorySource(TownPlaceholderData placeholders, UnaryOperator<String> townNameFormatter) {
        this(placeholders, townNameFormatter, Set.of(), Set.of(), WarIntegrations.disabled(), true);
    }

    public TownyTerritorySource(TownPlaceholderData placeholders, UnaryOperator<String> townNameFormatter,
                                Set<String> ignoredWorlds, Set<String> ignoredTowns) {
        this(placeholders, townNameFormatter, ignoredWorlds, ignoredTowns, WarIntegrations.disabled(), true);
    }

    public TownyTerritorySource(TownPlaceholderData placeholders, UnaryOperator<String> townNameFormatter,
                                Set<String> ignoredWorlds, Set<String> ignoredTowns, WarIntegrations warIntegrations) {
        this(placeholders, townNameFormatter, ignoredWorlds, ignoredTowns, warIntegrations, true);
    }

    public TownyTerritorySource(TownPlaceholderData placeholders, UnaryOperator<String> townNameFormatter,
                                Set<String> ignoredWorlds, Set<String> ignoredTowns, WarIntegrations warIntegrations,
                                boolean includeResidentNames) {
        this(placeholders, townNameFormatter, ignoredWorlds, ignoredTowns, warIntegrations, includeResidentNames, 0, 0);
    }

    public TownyTerritorySource(TownPlaceholderData placeholders, UnaryOperator<String> townNameFormatter,
                                Set<String> ignoredWorlds, Set<String> ignoredTowns, WarIntegrations warIntegrations,
                                boolean includeResidentNames, int minTownBlocks, int minResidents) {
        this.placeholders = placeholders;
        this.townNameFormatter = townNameFormatter;
        this.ignoredWorlds = Set.copyOf(ignoredWorlds);
        this.ignoredTowns = Set.copyOf(ignoredTowns);
        this.warIntegrations = warIntegrations;
        this.includeResidentNames = includeResidentNames;
        this.minTownBlocks = minTownBlocks;
        this.minResidents = minResidents;
    }

    public boolean hasPlaceholders() {
        return placeholders != null;
    }

    public Set<UUID> activeWarTownIds() {
        var sieges = warIntegrations.activeSiegesByTown().keySet();
        if (underAttackTowns.isEmpty() && sieges.isEmpty()) {
            return Set.of();
        }
        var ids = new HashSet<>(underAttackTowns);
        ids.addAll(sieges);
        return ids;
    }

    public boolean hasActiveFlagWar() {
        return warIntegrations.hasActiveFlags();
    }

    public TownyCaptureSession begin(boolean includeTerritories, TownyChanges.Batch changes) {
        return Towny.getPlugin().isError() ? null : new TownyCaptureSession(
                includeTerritories, changes, nationTownIds, ignoredWorlds, ignoredTowns,
                warIntegrations, includeResidentNames, placeholders != null, minTownBlocks, minResidents);
    }

    private record PreparedTown(Town territory, List<UUID> residentIds, TownPlaceholderData.Values values) {}

    public record Prepared(TerritorySnapshot snapshot, int townCount, long claimedPlots) {}

    public Prepared prepare(Captured captured) {
        Map<UUID, TownPlaceholderData.Values> fullResidents =
                placeholders != null && captured.full ? new HashMap<>() : null;
        if (captured.full) {
            preparedTowns.clear();
            nationTownIds.clear();
            preparedNations.clear();
            underAttackTowns.clear();
            totalClaimedPlots = 0;
        } else {
            for (UUID changedId : captured.changedTowns) {
                underAttackTowns.remove(changedId);
                PreparedTown removed = preparedTowns.remove(changedId);
                if (removed != null) {
                    if (removed.territory() != null && removed.territory().nation() != null) {
                        Set<UUID> members = nationTownIds.get(removed.territory().nation().id());
                        if (members != null) {
                            members.remove(changedId);
                            if (members.isEmpty()) {
                                nationTownIds.remove(removed.territory().nation().id());
                            }
                        }
                    }
                    totalClaimedPlots -= removed.values().claimedPlots();
                    if (placeholders != null) {
                        removed.residentIds().forEach(id -> placeholders.remove(id, removed.values()));
                    }
                }
            }
        }
        for (TownData town : captured.towns) {
            Town territory = null;
            boolean eligible = !town.plots().isEmpty()
                    && (minTownBlocks <= 0 || town.plots().size() >= minTownBlocks);
            if (eligible) {
                var names = town.residentNames().stream().sorted().toList();
                Nation nation = town.nation();
                if (nation != null) {
                    nation = preparedNations.compute(nation.id(), (id, existing) -> {
                        List<String> sortedEnemies = town.nation().enemies().stream().sorted().toList();
                        return new Nation(id, town.nation().name(), town.nation().king(), town.nation().mapColor(),
                                town.nation().spawn(), town.nation().neutral(), sortedEnemies);
                    });
                    nationTownIds.computeIfAbsent(nation.id(), ignored -> new HashSet<>()).add(town.id());
                }
                territory = new Town(town.id(), townNameFormatter.apply(town.name()), town.mayor(), town.residentCount(),
                        names, Set.copyOf(town.plots()), town.spawns(), town.color(), nation, town.nationColor(),
                        town.neutral(), town.ruined(), town.underAttack(), town.warStatus(), town.details());
                if (town.underAttack()) {
                    underAttackTowns.add(town.id());
                }
            }
            Nation effectiveNation = territory != null ? territory.nation() : town.nation();
            String king = effectiveNation != null ? effectiveNation.king() : "";
            int enemiesCount = effectiveNation != null ? effectiveNation.enemies().size() : 0;
            if (town.underAttack() && enemiesCount == 0) {
                enemiesCount = 1;
            }
            var values = new TownPlaceholderData.Values(town.name(), town.nationName(), town.mayor(), king,
                    town.residentCount(), town.claimedPlots(), enemiesCount);
            preparedTowns.put(town.id(), new PreparedTown(territory, town.residentIds(), values));
            totalClaimedPlots += town.claimedPlots();
            if (placeholders != null) {
                if (fullResidents != null) {
                    town.residentIds().forEach(id -> fullResidents.put(id, values));
                } else {
                    town.residentIds().forEach(id -> placeholders.put(id, values));
                }
            }
        }

        TerritorySnapshot snapshot = null;
        if (captured.includeTerritories) {
            var towns = new HashMap<UUID, Town>();
            var activeNations = new HashSet<UUID>();
            for (var entry : preparedTowns.entrySet()) {
                PreparedTown town = entry.getValue();
                if (town.territory() != null) {
                    if (town.territory().nation() != null) {
                        activeNations.add(town.territory().nation().id());
                    }
                    Town territory = normalizeNation(town.territory());
                    if (territory != town.territory()) {
                        entry.setValue(new PreparedTown(territory, town.residentIds(), town.values()));
                    }
                    towns.put(territory.id(), territory);
                }
            }
            preparedNations.keySet().retainAll(activeNations);
            snapshot = new TerritorySnapshot(captured.cellSize, towns);
        }
        if (fullResidents != null) {
            placeholders.replaceAll(fullResidents);
        }
        return new Prepared(snapshot, preparedTowns.size(), totalClaimedPlots);
    }

    private Town normalizeNation(Town town) {
        Nation previous = town.nation();
        if (previous == null) {
            return town;
        }
        Nation current = preparedNations.get(previous.id());
        if (current == null || current.equals(previous)) {
            return town;
        }
        Integer effectiveColor = Objects.equals(town.nationMapColor(), previous.mapColor())
                ? current.mapColor() : town.nationMapColor();
        return new Town(town.id(), town.name(), town.mayor(), town.residentCount(), town.residents(), town.plots(),
                town.spawns(), town.mapColor(), current, effectiveColor, town.neutral(), town.ruined(),
                town.underAttack(), town.warStatus(), town.details());
    }
}
