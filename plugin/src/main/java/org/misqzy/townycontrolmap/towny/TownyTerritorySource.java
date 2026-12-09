package org.misqzy.townycontrolmap.towny;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import com.palmergames.bukkit.towny.Towny;
import com.palmergames.bukkit.towny.TownyAPI;
import com.palmergames.bukkit.towny.TownyEconomyHandler;
import com.palmergames.bukkit.towny.TownyFormatter;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownyObject;
import com.palmergames.bukkit.towny.object.TownyWorld;
import org.bukkit.Location;
import org.bukkit.World;
import org.misqzy.townycontrolmap.core.TerritorySnapshot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Cell;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Nation;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Owner;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Spawn;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.SpawnType;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.Town;
import org.misqzy.townycontrolmap.core.TerritorySnapshot.TownDetails;
import org.misqzy.townycontrolmap.integration.WarIntegrations;

public final class TownyTerritorySource {
    private static final Pattern MAP_COLOR = Pattern.compile("#?[0-9a-fA-F]{6}");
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

    public Capture begin(boolean includeTerritories, TownyChanges.Batch changes) {
        return Towny.getPlugin().isError() ? null : new Capture(includeTerritories, changes);
    }

    public final class Capture {
        private final boolean includeTerritories;
        private final boolean full;
        private final Set<UUID> changedTowns;
        private final int cellSize = TownySettings.getTownBlockSize();
        private final Iterator<com.palmergames.bukkit.towny.object.Town> towns;
        private final Map<TownyWorld, Optional<UUID>> worlds = new IdentityHashMap<>();
        private final Map<Resident, Owner> owners = new IdentityHashMap<>();
        private final Map<String, String> typeNames = new HashMap<>();
        private final Map<UUID, Nation> nations = new HashMap<>();
        private final Map<UUID, WarIntegrations.SiegeInfo> activeSieges = warIntegrations.activeSiegesByTown();
        private final List<TownData> collected = new ArrayList<>();
        private TownCursor town;

        private Capture(boolean includeTerritories, TownyChanges.Batch changes) {
            this.includeTerritories = includeTerritories;
            full = changes.full();
            var api = TownyAPI.getInstance();
            if (full) {
                changedTowns = Set.of();
                towns = api.getTowns().iterator();
            } else {
                changedTowns = new HashSet<>(changes.towns());
                if (!changes.nations().isEmpty()) {
                    for (UUID id : changes.nations()) {
                        var nation = api.getNation(id);
                        if (nation != null) {
                            nation.getTowns().forEach(member -> changedTowns.add(member.getUUID()));
                        }
                        changedTowns.addAll(nationTownIds.getOrDefault(id, Set.of()));
                    }
                }
                towns = changedTowns.stream().map(api::getTown).iterator();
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
            private final com.palmergames.bukkit.towny.object.Town live;
            private final Resident[] residents;
            private TownBlock[] blocks;
            private final List<String> names;
            private final List<UUID> residentIds;
            private final List<Plot> plots;
            private int residentIndex;
            private int blockIndex;

            private final boolean showOnMap;

            private TownCursor(com.palmergames.bukkit.towny.object.Town live) {
                this.live = live;
                this.showOnMap = includeTerritories
                        && (minTownBlocks <= 0 || live.getNumTownBlocks() >= minTownBlocks)
                        && (minResidents <= 0 || live.getNumResidents() >= minResidents);
                boolean needNames = showOnMap && includeResidentNames;
                boolean needResidents = needNames || placeholders != null;
                // Towny exposes live collections. Keep stable reference lists for the ticks of this capture.
                residents = needResidents ? live.getResidents().toArray(Resident[]::new) : new Resident[0];
                names = needNames ? new ArrayList<>(residents.length) : List.of();
                residentIds = placeholders != null ? new ArrayList<>(residents.length) : List.of();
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
                if (placeholders != null && resident.getUUID() != null) {
                    residentIds.add(resident.getUUID());
                }
            }

            private void readBlock() {
                TownBlock block = blocks[blockIndex++];
                if (block.getTownOrNull() != live) {
                    return;
                }
                var world = worlds.computeIfAbsent(block.getWorld(), Capture.this::worldId);
                if (world.isPresent()) {
                    Resident resident = block.getResidentOrNull();
                    Owner owner = resident == null ? null : owners.computeIfAbsent(resident, TownyTerritorySource::owner);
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
                    addSpawn(spawns, live.getSpawnOrNull(), SpawnType.TOWN);
                    live.getAllOutpostSpawns().forEach(location -> addSpawn(spawns, location, SpawnType.OUTPOST));
                    color = mapColor(live.getMapColorHexCode());
                    if (liveNation != null) {
                        nation = nations.computeIfAbsent(liveNation.getUUID(), key -> {
                            String king = liveNation.hasKing() ? liveNation.getKing().getName() : "";
                            boolean nationNeutral = liveNation.isNeutral();
                            List<String> enemies = liveNation.getEnemies().stream()
                                    .map(com.palmergames.bukkit.towny.object.Nation::getName).toList();
                            return new Nation(key, nationName, king, mapColor(liveNation.getMapColorHexCode()),
                                    spawn(liveNation.getSpawnOrNull(), SpawnType.NATION), nationNeutral, enemies);
                        });
                        nationalColor = mapColor(live.getNationMapColorHexCode());
                    }
                }
                WarIntegrations.TownWarState warState = warIntegrations.readTownWar(live, activeSieges);
                if (showOnMap && warState.flag() != null && !plots.isEmpty()) {
                    var flag = warState.flag();
                    spawns.add(new Spawn(flag.world(), flag.x(), flag.y(), flag.z(), SpawnType.SIEGE_FLAG));
                }
                TownDetails details = showOnMap ? readDetails(live) : TownDetails.EMPTY;
                collected.add(new TownData(id, live.getName(), mayor, nationName, neutral, ruined,
                        warState.underAttack(), warState.warStatus(), live.getNumResidents(),
                        live.getNumTownBlocks(), names, residentIds, plots, spawns, color, nation, nationalColor,
                        details));
            }
        }
    }

    private static TownDetails readDetails(com.palmergames.bukkit.towny.object.Town live) {
        String bank = "";
        String tax = "";
        if (TownySettings.isUsingEconomy() && TownyEconomyHandler.isActive()) {
            tax = live.isTaxPercentage()
                    ? live.getTaxes() + "%"
                    : TownyEconomyHandler.getFormattedBalance(live.getTaxes());
            var account = live.getAccount();
            if (account != null) {
                bank = TownyEconomyHandler.getFormattedBalance(account.getCachedBalance());
            }
        }
        String founded = live.getRegistered() != 0
                ? TownyFormatter.registeredFormat.format(live.getRegistered())
                : "";
        String board = live.getBoard() == null ? "" : live.getBoard();
        List<String> assistants = live.getRank("assistant").stream()
                .map(TownyObject::getName)
                .sorted()
                .toList();
        List<String> trusted = live.getTrustedResidents().stream()
                .map(TownyObject::getName)
                .sorted()
                .toList();
        return new TownDetails(bank, tax, founded, board, assistants, trusted, live.isCapital(),
                live.isPVP(), live.hasMobs(), live.isExplosion(), live.isFire(), live.isPublic(), live.hasUpkeep());
    }

    private record TownData(UUID id, String name, String mayor, String nationName, boolean neutral, boolean ruined,
                            boolean underAttack, String warStatus, int residentCount, int claimedPlots,
                            List<String> residentNames, List<UUID> residentIds,
                            List<Plot> plots, List<Spawn> spawns, Integer color, Nation nation, Integer nationColor,
                            TownDetails details) {}

    public static final class Captured {
        private final int cellSize;
        private final boolean includeTerritories;
        private final boolean full;
        private final Set<UUID> changedTowns;
        private final List<TownData> towns;

        private Captured(int cellSize, boolean includeTerritories, boolean full, Set<UUID> changedTowns, List<TownData> towns) {
            this.cellSize = cellSize;
            this.includeTerritories = includeTerritories;
            this.full = full;
            this.changedTowns = changedTowns;
            this.towns = towns;
        }

        public boolean full() {
            return full;
        }

        public int townCount() {
            return full ? towns.size() : changedTowns.size();
        }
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

    private static Integer mapColor(String value) {
        return value != null && MAP_COLOR.matcher(value).matches()
                ? Integer.parseInt(value.startsWith("#") ? value.substring(1) : value, 16) : null;
    }

    private static void addSpawn(List<Spawn> spawns, Location location, SpawnType type) {
        Spawn spawn = spawn(location, type);
        if (spawn != null) {
            spawns.add(spawn);
        }
    }

    private static Spawn spawn(Location location, SpawnType type) {
        if (location != null && location.isWorldLoaded()) {
            var world = location.getWorld();
            if (world != null) {
                return new Spawn(world.getUID(), location.getX(), location.getY(), location.getZ(), type);
            }
        }
        return null;
    }

    private static Owner owner(Resident resident) {
        String name = resident.getName();
        UUID id = resident.getUUID();
        if (id == null) {
            // Towny may have residents without a stored UUID, including NPCs.
            byte[] key = ("towny:" + name.toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8);
            id = UUID.nameUUIDFromBytes(key);
        }
        return new Owner(id, name);
    }
}
