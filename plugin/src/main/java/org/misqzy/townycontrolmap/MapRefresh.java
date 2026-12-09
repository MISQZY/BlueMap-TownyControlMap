package org.misqzy.townycontrolmap;

import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import de.bluecolored.bluemap.api.BlueMapAPI;
import lombok.Getter;
import lombok.experimental.Accessors;
import org.bukkit.plugin.java.JavaPlugin;
import org.misqzy.townycontrolmap.PluginScheduler.ScheduledTask;
import org.misqzy.townycontrolmap.bluemap.BlueMapPublisher;
import org.misqzy.townycontrolmap.bluemap.BlueMapRenderer;
import org.misqzy.townycontrolmap.towny.TownyCaptureSession;
import org.misqzy.townycontrolmap.towny.TownyTerritorySource;
import org.misqzy.townycontrolmap.towny.TownyChanges;

final class MapRefresh {
    private final JavaPlugin plugin;
    private final PluginScheduler scheduler;
    private final TownyTerritorySource source;
    private final BlueMapRenderer renderer;
    private final BlueMapPublisher publisher;
    private final boolean renderTerritories;
    private final int interval;
    private final int fullRescanInterval;
    private final int entriesPerTick;
    private final long captureBudgetNanos;
    private final TownyChanges changes = new TownyChanges();
    private final RefreshSettings settings;
    private ScheduledTask timer;
    private int ticksUntilScan;
    private int ticksUntilFull;
    private BlueMapAPI previousMap;
    private long captureNanos;
    private int captureTicks;
    private TownyCaptureSession capture;
    private boolean processing;
    private ScheduledTask pendingTask;
    @Getter
    @Accessors(fluent = true)
    private Metrics lastUpdate;
    @Getter
    @Accessors(fluent = true)
    private String lastError;

    record RefreshSettings(boolean renderTerritories, int interval, int fullRescanInterval,
                           int entriesPerTick, int budgetMillis) {}

    MapRefresh(JavaPlugin plugin, PluginScheduler scheduler, TownyTerritorySource source, BlueMapRenderer renderer,
               BlueMapPublisher publisher, RefreshSettings settings) {
        this.plugin = plugin;
        this.scheduler = scheduler;
        this.source = source;
        this.renderer = renderer;
        this.publisher = publisher;
        this.settings = settings;
        this.renderTerritories = settings.renderTerritories();
        this.interval = settings.interval();
        this.fullRescanInterval = settings.fullRescanInterval();
        this.entriesPerTick = settings.entriesPerTick();
        this.captureBudgetNanos = TimeUnit.MILLISECONDS.toNanos(settings.budgetMillis());
    }

    void start() {
        changes.register(plugin);
        timer = scheduler.runGlobalTimer(this::tick, 1, 1);
    }

    void stop() {
        changes.unregister();
        if (timer != null) {
            timer.cancel();
        }
        processing = false;
        if (pendingTask != null) {
            pendingTask.cancel();
            pendingTask = null;
        }
        capture = null;
        publisher.close();
    }

    void requestFullRescan() {
        changes.requestFull();
        ticksUntilScan = 0;
        ticksUntilFull = 0;
    }

    private void tick() {
        if (ticksUntilScan > 0) {
            ticksUntilScan--;
        }
        if (ticksUntilFull > 0) {
            ticksUntilFull--;
        }
        if (processing) {
            return;
        }

        try {
            long captureStarted = System.nanoTime();
            if (capture == null && (ticksUntilScan == 0 || ticksUntilFull == 0)) {
                ticksUntilScan = interval;
                var map = renderTerritories ? BlueMapAPI.getInstance().orElse(null) : null;
                source.activeWarTownIds().forEach(changes::markTown);
                var batch = changes.drain(ticksUntilFull == 0 || map != previousMap || source.hasActiveFlagWar());
                if (batch.full()) {
                    ticksUntilFull = fullRescanInterval;
                }
                previousMap = map;
                if (!batch.empty() && (map != null || source.hasPlaceholders())) {
                    capture = source.begin(map != null, batch);
                    captureNanos = 0;
                    captureTicks = 0;
                    if (capture == null) {
                        changes.requestFull();
                    }
                }
            }
            if (capture != null) {
                captureTicks++;
                boolean complete = capture.advance(entriesPerTick, captureStarted + captureBudgetNanos);
                captureNanos += System.nanoTime() - captureStarted;
                if (complete) {
                    var captured = capture.finish();
                    long elapsed = captureNanos;
                    int ticks = captureTicks;
                    capture = null;
                    processing = true;
                    pendingTask = scheduler.runAsync(() -> {
                        try {
                            Metrics metrics = process(captured, elapsed, ticks);
                            scheduler.runGlobal(() -> finishProcess(metrics, null));
                        } catch (Throwable failure) {
                            scheduler.runGlobal(() -> finishProcess(null, failure));
                        }
                    });
                }
            }
        } catch (RuntimeException exception) {
            capture = null;
            lastError = describeError(exception);
            changes.requestFull();
            plugin.getLogger().log(Level.WARNING, "Could not capture Towny territories", exception);
        }
    }

    private void finishProcess(Metrics metrics, Throwable failure) {
        if (!processing) {
            return;
        }
        processing = false;
        pendingTask = null;
        if (failure != null) {
            lastError = describeError(failure);
            changes.requestFull();
            plugin.getLogger().log(Level.WARNING, "Could not update Towny markers", failure);
            return;
        }
        lastError = null;
        lastUpdate = metrics;
        if (metrics.full()) {
            ticksUntilFull = fullRescanInterval;
        }
    }

    private Metrics process(TownyCaptureSession.Captured captured, long elapsed, int ticks) {
        long start = System.nanoTime();
        var prepared = source.prepare(captured);
        long preparedAt = System.nanoTime();
        long renderedAt = preparedAt;
        if (prepared.snapshot() != null) {
            var frame = renderer.render(prepared.snapshot());
            renderedAt = System.nanoTime();
            publisher.publish(frame);
        }
        long completedAt = System.nanoTime();
        return new Metrics(captured.full(), captured.townCount(), prepared.townCount(), prepared.claimedPlots(),
                ticks, elapsed, preparedAt - start, renderedAt - preparedAt, completedAt - renderedAt, completedAt);
    }

    private static String describeError(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank()
                ? failure.getClass().getSimpleName()
                : failure.getClass().getSimpleName() + ": " + message;
    }

    record Metrics(boolean full, int scannedTowns, int towns, long plots, int captureTicks, long captureNanos,
                   long prepareNanos, long renderNanos, long publishNanos, long completedAt) {}
}
