package org.misqzy.townycontrolmap;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

interface PluginScheduler {
    ScheduledTask runGlobal(Runnable task);

    ScheduledTask runGlobalTimer(Runnable task, long delayTicks, long periodTicks);

    ScheduledTask runAsync(Runnable task);

    @FunctionalInterface
    interface ScheduledTask {
        void cancel();
    }

    static PluginScheduler create(JavaPlugin plugin) {
        try {
            Object global = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
            Object async = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
            return new FoliaScheduler(plugin, global, async);
        } catch (ReflectiveOperationException exception) {
            return new BukkitFallbackScheduler(plugin);
        }
    }

    final class BukkitFallbackScheduler implements PluginScheduler {
        private final JavaPlugin plugin;

        private BukkitFallbackScheduler(JavaPlugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public ScheduledTask runGlobal(Runnable task) {
            return plugin.getServer().getScheduler().runTask(plugin, task)::cancel;
        }

        @Override
        public ScheduledTask runGlobalTimer(Runnable task, long delayTicks, long periodTicks) {
            return plugin.getServer().getScheduler().runTaskTimer(plugin, task, delayTicks, periodTicks)::cancel;
        }

        @Override
        public ScheduledTask runAsync(Runnable task) {
            return plugin.getServer().getScheduler().runTaskAsynchronously(plugin, task)::cancel;
        }
    }

    final class FoliaScheduler implements PluginScheduler {
        private final JavaPlugin plugin;
        private final Object global;
        private final Object async;
        private final Method runGlobal;
        private final Method runGlobalTimer;
        private final Method runAsync;

        private FoliaScheduler(JavaPlugin plugin, Object global, Object async) throws NoSuchMethodException {
            this.plugin = plugin;
            this.global = global;
            this.async = async;
            this.runGlobal = global.getClass().getMethod("run", Plugin.class, Consumer.class);
            this.runGlobalTimer = global.getClass().getMethod("runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class);
            this.runAsync = async.getClass().getMethod("runNow", Plugin.class, Consumer.class);
        }

        @Override
        public ScheduledTask runGlobal(Runnable task) {
            return invoke(runGlobal, global, plugin, (Consumer<Object>) ignored -> task.run());
        }

        @Override
        public ScheduledTask runGlobalTimer(Runnable task, long delayTicks, long periodTicks) {
            return invoke(runGlobalTimer, global, plugin, (Consumer<Object>) ignored -> task.run(),
                    Math.max(1L, delayTicks), Math.max(1L, periodTicks));
        }

        @Override
        public ScheduledTask runAsync(Runnable task) {
            return invoke(runAsync, async, plugin, (Consumer<Object>) ignored -> task.run());
        }

        private static ScheduledTask invoke(Method method, Object target, Object... args) {
            try {
                Object handle = method.invoke(target, args);
                Method cancel = handle.getClass().getMethod("cancel");
                return () -> {
                    try {
                        cancel.invoke(handle);
                    } catch (ReflectiveOperationException ignored) {
                    }
                };
            } catch (IllegalAccessException | InvocationTargetException | NoSuchMethodException exception) {
                throw new IllegalStateException("Could not schedule Folia task", exception);
            }
        }
    }
}
