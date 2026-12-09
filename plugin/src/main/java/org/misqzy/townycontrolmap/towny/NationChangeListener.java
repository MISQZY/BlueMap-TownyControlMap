package org.misqzy.townycontrolmap.towny;

import com.palmergames.bukkit.towny.event.DeleteNationEvent;
import com.palmergames.bukkit.towny.event.NationAddEnemyEvent;
import com.palmergames.bukkit.towny.event.NationAddTownEvent;
import com.palmergames.bukkit.towny.event.NationRemoveEnemyEvent;
import com.palmergames.bukkit.towny.event.NationRemoveTownEvent;
import com.palmergames.bukkit.towny.event.NewNationEvent;
import com.palmergames.bukkit.towny.event.RenameNationEvent;
import com.palmergames.bukkit.towny.event.nation.NationKingChangeEvent;
import com.palmergames.bukkit.towny.event.nation.NationMergeEvent;
import com.palmergames.bukkit.towny.event.nation.NationSetSpawnEvent;
import com.palmergames.bukkit.towny.event.nation.NationTownLeaveEvent;
import com.palmergames.bukkit.towny.event.nation.toggle.NationToggleNeutralEvent;
import lombok.RequiredArgsConstructor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

@RequiredArgsConstructor
final class NationChangeListener implements Listener {
    private final TownyChanges changes;

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNationAddEnemy(NationAddEnemyEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
        changes.record(event, () -> event.getEnemy().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNationRemoveEnemy(NationRemoveEnemyEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
        changes.record(event, () -> event.getEnemy().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationToggleNeutral(NationToggleNeutralEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationJoined(NationAddTownEvent event) {
        changes.record(event, () -> event.getTown() == null ? null : event.getTown().getUUID(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationRemoved(NationRemoveTownEvent event) {
        changes.record(event, () -> event.getTown() == null ? null : event.getTown().getUUID(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationLeft(NationTownLeaveEvent event) {
        changes.record(event, () -> event.getTown() == null ? null : event.getTown().getUUID(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationRenamed(RenameNationEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationCreated(NewNationEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationLeaderChanged(NationKingChangeEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationSpawn(NationSetSpawnEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationMerged(NationMergeEvent event) {
        changes.record(event, () -> event.getNation().getUUID(), true);
        changes.record(event, () -> event.getRemainingnation().getUUID(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNationDeleted(DeleteNationEvent event) {
        changes.record(event, event::getNationUUID, true);
    }
}
