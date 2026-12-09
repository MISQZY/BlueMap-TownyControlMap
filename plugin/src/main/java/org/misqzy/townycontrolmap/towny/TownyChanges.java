package org.misqzy.townycontrolmap.towny;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.palmergames.bukkit.towny.event.DeleteNationEvent;
import com.palmergames.bukkit.towny.event.DeleteTownEvent;
import com.palmergames.bukkit.towny.event.NationAddEnemyEvent;
import com.palmergames.bukkit.towny.event.NationAddTownEvent;
import com.palmergames.bukkit.towny.event.NationRemoveEnemyEvent;
import com.palmergames.bukkit.towny.event.NationRemoveTownEvent;
import com.palmergames.bukkit.towny.event.NewNationEvent;
import com.palmergames.bukkit.towny.event.NewTownEvent;
import com.palmergames.bukkit.towny.event.PlotChangeTypeEvent;
import com.palmergames.bukkit.towny.event.PlotClearEvent;
import com.palmergames.bukkit.towny.event.RenameNationEvent;
import com.palmergames.bukkit.towny.event.RenameResidentEvent;
import com.palmergames.bukkit.towny.event.RenameTownEvent;
import com.palmergames.bukkit.towny.event.TownAddResidentEvent;
import com.palmergames.bukkit.towny.event.TownAddResidentRankEvent;
import com.palmergames.bukkit.towny.event.TownClaimEvent;
import com.palmergames.bukkit.towny.event.TownRemoveResidentEvent;
import com.palmergames.bukkit.towny.event.TownRemoveResidentRankEvent;
import com.palmergames.bukkit.towny.event.TownyLoadedDatabaseEvent;
import com.palmergames.bukkit.towny.event.economy.TownTransactionEvent;
import com.palmergames.bukkit.towny.event.nation.NationMergeEvent;
import com.palmergames.bukkit.towny.event.nation.NationSetSpawnEvent;
import com.palmergames.bukkit.towny.event.nation.NationTownLeaveEvent;
import com.palmergames.bukkit.towny.event.nation.toggle.NationToggleNeutralEvent;
import com.palmergames.bukkit.towny.event.plot.PlotNotForSaleEvent;
import com.palmergames.bukkit.towny.event.plot.PlotSetForSaleEvent;
import com.palmergames.bukkit.towny.event.plot.changeowner.PlotChangeOwnerEvent;
import com.palmergames.bukkit.towny.event.town.TownCedePlotEvent;
import com.palmergames.bukkit.towny.event.nation.NationKingChangeEvent;
import com.palmergames.bukkit.towny.event.town.TownMayorChangedEvent;
import com.palmergames.bukkit.towny.event.town.TownMergeEvent;
import com.palmergames.bukkit.towny.event.town.TownReclaimedEvent;
import com.palmergames.bukkit.towny.event.town.TownRuinedEvent;
import com.palmergames.bukkit.towny.event.town.TownSetOutpostSpawnEvent;
import com.palmergames.bukkit.towny.event.town.TownSetSpawnEvent;
import com.palmergames.bukkit.towny.event.town.TownTrustAddEvent;
import com.palmergames.bukkit.towny.event.town.TownTrustRemoveEvent;
import com.palmergames.bukkit.towny.event.town.TownUnclaimEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleExplosionEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleFireEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleMobsEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleNeutralEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownTogglePVPEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownTogglePublicEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleTaxPercentEvent;
import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;

public final class TownyChanges implements Listener {
    private Set<UUID> towns = new HashSet<>();
    private Set<UUID> nations = new HashSet<>();
    private List<DeferredChange> deferred = new ArrayList<>();
    private boolean fullScan = true;

    private record DeferredChange(Supplier<UUID> id, boolean nation) {}

    public record Batch(boolean full, Set<UUID> towns, Set<UUID> nations) {
        public boolean empty() {
            return !full && towns.isEmpty() && nations.isEmpty();
        }
    }

    public Batch drain(boolean fullDue) {
        Batch batch;
        List<DeferredChange> pending;
        synchronized (this) {
            batch = new Batch(fullScan || fullDue, towns, nations);
            pending = deferred;
            towns = new HashSet<>();
            nations = new HashSet<>();
            deferred = new ArrayList<>();
            fullScan = false;
        }
        if (!batch.full()) {
            pending.forEach(change -> add(change.id().get(), change.nation() ? batch.nations() : batch.towns()));
        }
        return batch;
    }

    public synchronized void requestFull() {
        fullScan = true;
    }

    public synchronized void markTown(UUID id) {
        add(id, towns);
    }

    private synchronized void record(Event event, Supplier<UUID> id, boolean nation) {
        if (event.isAsynchronous()) {
            deferred.add(new DeferredChange(id, nation));
        } else {
            add(id.get(), nation ? nations : towns);
        }
    }

    private static void add(UUID id, Set<UUID> entries) {
        if (id != null) {
            entries.add(id);
        }
    }

    private void town(Event event, Supplier<Town> supplier) {
        record(event, () -> {
            Town town = supplier.get();
            return town == null ? null : town.getUUID();
        }, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClaim(TownClaimEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUnclaim(TownUnclaimEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOwner(PlotChangeOwnerEvent event) { town(event, () -> event.getTownBlock().getTownOrNull()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onType(PlotChangeTypeEvent event) { town(event, () -> event.getTownBlock().getTownOrNull()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlotCleared(PlotClearEvent event) { town(event, () -> event.getTownBlock().getTownOrNull()); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlotSetForSale(PlotSetForSaleEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlotNotForSale(PlotNotForSaleEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMayorChanged(TownMayorChangedEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTownRuined(TownRuinedEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTownReclaimed(TownReclaimedEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownTogglePvp(TownTogglePVPEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownToggleMobs(TownToggleMobsEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownToggleExplosion(TownToggleExplosionEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownToggleFire(TownToggleFireEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownTogglePublic(TownTogglePublicEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownToggleTaxPercent(TownToggleTaxPercentEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownTrustAdd(TownTrustAddEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownTrustRemove(TownTrustRemoveEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownRankAdd(TownAddResidentRankEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownRankRemove(TownRemoveResidentRankEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownTransaction(TownTransactionEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNationAddEnemy(NationAddEnemyEvent event) {
        record(event, () -> event.getNation().getUUID(), true);
        record(event, () -> event.getEnemy().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNationRemoveEnemy(NationRemoveEnemyEvent event) {
        record(event, () -> event.getNation().getUUID(), true);
        record(event, () -> event.getEnemy().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationToggleNeutral(NationToggleNeutralEvent event) {
        record(event, () -> event.getNation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownToggleNeutral(TownToggleNeutralEvent event) {
        town(event, event::getTown);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCede(TownCedePlotEvent event) {
        town(event, event::getTownGivingPlot);
        town(event, event::getTownReceivingPlot);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownCreated(NewTownEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownDeleted(DeleteTownEvent event) { record(event, event::getTownUUID, false); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownMerged(TownMergeEvent event) {
        record(event, event::getSuccumbingTownUUID, false);
        town(event, event::getRemainingTown);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownRenamed(RenameTownEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResidentRenamed(RenameResidentEvent event) { town(event, () -> event.getResident().getTownOrNull()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResidentJoined(TownAddResidentEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResidentLeft(TownRemoveResidentEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTownSpawn(TownSetSpawnEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOutpostSpawn(TownSetOutpostSpawnEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationJoined(NationAddTownEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationRemoved(NationRemoveTownEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationLeft(NationTownLeaveEvent event) { town(event, event::getTown); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationRenamed(RenameNationEvent event) { record(event, () -> event.getNation().getUUID(), true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationCreated(NewNationEvent event) { record(event, () -> event.getNation().getUUID(), true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationLeaderChanged(NationKingChangeEvent event) { record(event, () -> event.getNation().getUUID(), true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationSpawn(NationSetSpawnEvent event) { record(event, () -> event.getNation().getUUID(), true); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationMerged(NationMergeEvent event) {
        record(event, () -> event.getNation().getUUID(), true);
        record(event, () -> event.getRemainingnation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationDeleted(DeleteNationEvent event) {
        record(event, event::getNationUUID, true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDatabaseLoaded(TownyLoadedDatabaseEvent event) { requestFull(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldLoaded(WorldLoadEvent event) { requestFull(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnloaded(WorldUnloadEvent event) { requestFull(); }
}
