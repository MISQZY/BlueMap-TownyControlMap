package org.misqzy.townycontrolmap.towny;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownyWorld;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.bukkit.World;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Owner;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.TownDetails;
import org.misqzy.townycontrolmap.integration.WarIntegrations;

/**
 * Time-sliced main-thread capture of Towny town state into immutable {@link Captured} data.
 * <p>
 * Because Towny exposes live mutable collections that can change between server ticks, each
 * {@link TownCursor} copies {@code residents} and {@code townBlocks} into fixed arrays when
 * starting a town and re-validates live membership on each slice.
 */
public final class TownyCaptureSession {
    private final boolean includeTerritories;
    private final boolean full;
    private final Set<UUID> changedTowns;
    private final int cellSize = TownySettings.getTownBlockSize();
    private final Iterator<Town> towns;
    private final Set<String> ignoredWorlds;
    private final Set<String> ignoredTowns;
    private final WarIntegrations warIntegrations;
    private final boolean includeResidentNames;
    private final boolean collectPlaceholders;
    private final int minTownBlocks;
    private final int minResidents;
    private final Map<TownyWorld, Optional<UUID>> worlds = new IdentityHashMap<>();
    private final Map<Resident, Owner> owners = new IdentityHashMap<>();
    private final Map<String, String> typeNames = new HashMap<>();
    private final Map<UUID, Nation> nations = new HashMap<>();
    private final Map<UUID, WarIntegrations.SiegeInfo> activeSieges;
    private final List<TownData> collected = new ArrayList<>();
    private TownCursor town;

    record CaptureOptions(Set<String> ignoredWorlds, Set<String> ignoredTowns, WarIntegrations warIntegrations,
                          boolean includeResidentNames, boolean collectPlaceholders,
                          int minTownBlocks, int minResidents) {}

    TownyCaptureSession(boolean includeTerritories, TownyChanges.Batch changes,
                        Map<UUID, Set<UUID>> nationTownIds, CaptureOptions options) {
        this.includeTerritories = includeTerritories;
        this.full = changes.full();
        this.ignoredWorlds = options.ignoredWorlds();
        this.ignoredTowns = options.ignoredTowns();
        this.warIntegrations = options.warIntegrations();
        this.includeResidentNames = options.includeResidentNames();
        this.collectPlaceholders = options.collectPlaceholders();
        this.minTownBlocks = options.minTownBlocks();
        this.minResidents = options.minResidents();
        this.activeSieges = warIntegrations.activeSiegesByTown();

        var api = TownyAPI.getInstance();
        if (full) {
            this.changedTowns = Set.of();
            this.towns = api.getTowns().iterator();
        } else {
            this.changedTowns = new HashSet<>(changes.towns());
            if (!changes.nations().isEmpty()) {
                for (UUID id : changes.nations()) {
                    var nation = api.getNation(id);
                    if (nation != null) {
                        nation.getTowns().forEach(member -> changedTowns.add(member.getUUID()));
                    }
                    changedTowns.addAll(nationTownIds.getOrDefault(id, Set.of()));
                }
            }
            this.towns = changedTowns.stream().map(api::getTown).iterator();
        }
    }

    public boolean advance(int entries, long deadline) {
        for (int step = 0; step < entries && (step == 0 || System.nanoTime() - deadline < 0); step++) {
            if (town == null) {
                if (!towns.hasNext()) {
                    return true;
                }
                var next = towns.next();
                if (next != null && !ignoredTowns.contains(next.getName().toLowerCase(Locale.ROOT))) {
                    town = new TownCursor(next);
                }
            } else if (town.residentIndex < town.residents.length) {
                town.readResident();
            } else if (town.ensureBlocksLoaded() && town.blockIndex < town.blocks.length) {
                town.readBlock();
            } else {
                town.finish();
                town = null;
            }
        }
        return town == null && !towns.hasNext();
    }

    public Captured finish() {
        return new Captured(cellSize, includeTerritories, full, changedTowns, collected);
    }

    private Optional<UUID> worldId(TownyWorld world) {
        World bukkit = world.getBukkitWorld();
        if (bukkit == null || ignoredWorlds.contains(bukkit.getName().toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(bukkit.getUID());
    }

    private final class TownCursor {
        private final Town live;
        private final Resident[] residents;
        private TownBlock[] blocks;
        private final List<String> names;
        private final List<UUID> residentIds;
        private final List<Plot> plots;
        private int residentIndex;
        private int blockIndex;
        private final boolean showOnMap;

        private TownCursor(Town live) {
            this.live = live;
            this.showOnMap = includeTerritories
                    && (minTownBlocks <= 0 || live.getNumTownBlocks() >= minTownBlocks)
                    && (minResidents <= 0 || live.getNumResidents() >= minResidents);
            boolean needNames = showOnMap && includeResidentNames;
            boolean needResidents = needNames || collectPlaceholders;
            // Towny exposes live collections. Keep stable reference lists for the ticks of this capture.
            residents = needResidents ? live.getResidents().toArray(Resident[]::new) : new Resident[0];
            names = needNames ? new ArrayList<>(residents.length) : List.of();
            residentIds = collectPlaceholders ? new ArrayList<>(residents.length) : List.of();
            plots = showOnMap ? new ArrayList<>() : List.of();
        }

        private boolean ensureBlocksLoaded() {
            if (blocks == null) {
                blocks = showOnMap ? live.getTownBlocks().toArray(TownBlock[]::new) : new TownBlock[0];
            }
            return blocks.length > 0;
        }

        private void readResident() {
            Resident resident = residents[residentIndex++];
            if (resident.getTownOrNull() != live) {
                return;
            }
            if (showOnMap && includeResidentNames) {
                names.add(resident.getName());
            }
            if (collectPlaceholders && resident.getUUID() != null) {
                residentIds.add(resident.getUUID());
            }
        }

        private void readBlock() {
            TownBlock block = blocks[blockIndex++];
            if (block.getTownOrNull() != live) {
                return;
            }
            var world = worlds.computeIfAbsent(block.getWorld(), TownyCaptureSession.this::worldId);
            if (world.isPresent()) {
                Resident resident = block.getResidentOrNull();
                Owner owner = resident == null ? null : owners.computeIfAbsent(resident, TownSnapshotFactory::createOwner);
                String type = typeNames.computeIfAbsent(block.getType().getName(), key -> key.toLowerCase(Locale.ROOT));
                double price = block.isForSale() ? Math.max(0.0, block.getPlotPrice()) : -1.0;
                plots.add(new Plot(world.get(), new Cell(block.getX(), block.getZ()), type, owner, price));
            }
        }

        private void finish() {
            UUID id = live.getUUID();
            if (TownyAPI.getInstance().getTown(id) != live) {
                return;
            }
            var spawns = new ArrayList<Spawn>();
            Integer color = null;
            Integer nationalColor = null;
            Nation nation = null;
            String mayor = live.hasMayor() ? live.getMayor().getName() : "";
            boolean neutral = live.isNeutral();
            boolean ruined = live.isRuined();
            var liveNation = live.getNationOrNull();
            String nationName = liveNation == null ? "" : liveNation.getName();
            if (!plots.isEmpty() && (minTownBlocks <= 0 || plots.size() >= minTownBlocks)) {
                TownSnapshotFactory.addSpawn(spawns, live.getSpawnOrNull(), SpawnType.TOWN);
                live.getAllOutpostSpawns().forEach(location -> TownSnapshotFactory.addSpawn(spawns, location, SpawnType.OUTPOST));
                color = TownSnapshotFactory.mapColor(live.getMapColorHexCode());
                if (liveNation != null) {
                    nation = nations.computeIfAbsent(liveNation.getUUID(),
                            key -> TownSnapshotFactory.createNation(liveNation));
                    nationalColor = TownSnapshotFactory.mapColor(live.getNationMapColorHexCode());
                }
            }
            WarIntegrations.TownWarState warState = warIntegrations.readTownWar(live, activeSieges);
            if (showOnMap && warState.flag() != null && !plots.isEmpty()) {
                var flag = warState.flag();
                spawns.add(new Spawn(flag.world(), flag.x(), flag.y(), flag.z(), SpawnType.SIEGE_FLAG));
            }
            TownDetails details = showOnMap ? TownSnapshotFactory.createDetails(live) : TownDetails.EMPTY;
            collected.add(new TownData(id, live.getName(), mayor, nationName, neutral, ruined,
                    warState.underAttack(), warState.warStatus(), live.getNumResidents(),
                    live.getNumTownBlocks(), names, residentIds, plots, spawns, color, nation, nationalColor,
                    details));
        }
    }

    record TownData(UUID id, String name, String mayor, String nationName, boolean neutral, boolean ruined,
                    boolean underAttack, String warStatus, int residentCount, int claimedPlots,
                    List<String> residentNames, List<UUID> residentIds,
                    List<Plot> plots, List<Spawn> spawns, Integer color, Nation nation, Integer nationColor,
                    TownDetails details) {}

    public static final class Captured {
        final int cellSize;
        final boolean includeTerritories;
        @Getter
        @Accessors(fluent = true)
        final boolean full;
        final Set<UUID> changedTowns;
        final List<TownData> towns;

        Captured(int cellSize, boolean includeTerritories, boolean full, Set<UUID> changedTowns, List<TownData> towns) {
            this.cellSize = cellSize;
            this.includeTerritories = includeTerritories;
            this.full = full;
            this.changedTowns = changedTowns;
            this.towns = towns;
        }

        public int townCount() {
            return full ? towns.size() : changedTowns.size();
        }
    }
}
