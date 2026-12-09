package org.misqzy.townycontrolmap.towny;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.palmergames.bukkit.towny.event.TownyLoadedDatabaseEvent;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.Plugin;

/**
 * Thread-safe accumulator of Towny and Bukkit territory change events.
 * <p>
 * Events fired asynchronously are queued as {@link DeferredChange} suppliers under {@code this}
 * monitor so Towny domain objects are not accessed off-thread; {@link #drain(boolean)} must be
 * called on the main server thread to resolve deferred IDs and hand off the batch.
 */
public final class TownyChanges implements Listener {
    private final TownChangeListener townListener = new TownChangeListener(this);
    private final NationChangeListener nationListener = new NationChangeListener(this);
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

    public void register(Plugin plugin) {
        var manager = plugin.getServer().getPluginManager();
        manager.registerEvents(this, plugin);
        manager.registerEvents(townListener, plugin);
        manager.registerEvents(nationListener, plugin);
    }

    public void unregister() {
        HandlerList.unregisterAll(this);
        HandlerList.unregisterAll(townListener);
        HandlerList.unregisterAll(nationListener);
    }

    /**
     * Atomically swaps out accumulated changes and resolves any deferred async suppliers
     * on the caller's (main) thread.
     */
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

    synchronized void record(Event event, Supplier<UUID> id, boolean nation) {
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

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDatabaseLoaded(TownyLoadedDatabaseEvent event) { requestFull(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldLoaded(WorldLoadEvent event) { requestFull(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnloaded(WorldUnloadEvent event) { requestFull(); }
}
