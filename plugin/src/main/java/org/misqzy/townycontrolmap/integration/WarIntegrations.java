package org.misqzy.townycontrolmap.integration;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.palmergames.bukkit.towny.object.Town;
import org.bukkit.Location;
import org.bukkit.plugin.PluginManager;

public final class WarIntegrations {
    private static final WarIntegrations DISABLED = new WarIntegrations(null, null, false, null);
    private final SiegeReader siegeReader;
    private final FlagWarReader flagWarReader;
    private final boolean townyWarActive;
    private final Logger logger;

    private WarIntegrations(SiegeReader siegeReader, FlagWarReader flagWarReader, boolean townyWarActive, Logger logger) {
        this.siegeReader = siegeReader;
        this.flagWarReader = flagWarReader;
        this.townyWarActive = townyWarActive;
        this.logger = logger;
    }

    public static WarIntegrations disabled() {
        return DISABLED;
    }

    public static WarIntegrations create(PluginManager plugins, boolean siegeWarEnabled, boolean townyWarEnabled,
                                         Logger logger) {
        SiegeReader siege = siegeWarEnabled && plugins.isPluginEnabled("SiegeWar") ? SiegeReader.open(logger) : null;
        FlagWarReader flagWar = townyWarEnabled && plugins.isPluginEnabled("FlagWar") ? FlagWarReader.open(logger) : null;
        boolean eventWar = townyWarEnabled && plugins.isPluginEnabled("EventWar");
        if (siege == null && flagWar == null && !eventWar) {
            return DISABLED;
        }
        return new WarIntegrations(siege, flagWar, eventWar, logger);
    }

    public boolean isEnabled() {
        return siegeReader != null || flagWarReader != null || townyWarActive;
    }

    public boolean hasActiveFlags() {
        if (flagWarReader == null) {
            return false;
        }
        try {
            return flagWarReader.hasAnyFlags();
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logger.log(Level.WARNING, "Could not read FlagWar active cells", exception);
            return false;
        }
    }

    public Map<UUID, SiegeInfo> activeSiegesByTown() {
        if (siegeReader == null) {
            return Map.of();
        }
        try {
            return siegeReader.readActiveSieges();
        } catch (ReflectiveOperationException | RuntimeException exception) {
            logger.log(Level.WARNING, "Could not read active SiegeWar sieges", exception);
            return Map.of();
        }
    }

    public TownWarState readTownWar(Town town, Map<UUID, SiegeInfo> activeSieges) {
        SiegeInfo siege = activeSieges.get(town.getUUID());
        int flagCount = 0;
        if (flagWarReader != null) {
            try {
                flagCount = flagWarReader.activeFlags(town);
            } catch (ReflectiveOperationException | RuntimeException exception) {
                logger.log(Level.WARNING, "Could not read FlagWar state for town " + town.getName(), exception);
            }
        }
        boolean activeWar = siege == null && flagCount == 0 && townyWarActive && town.hasActiveWar();
        if (siege == null && flagCount == 0 && !activeWar) {
            return TownWarState.NONE;
        }
        String summary;
        if (siege != null) {
            var details = new StringBuilder();
            details.append("Siege: ").append(siege.attacker()).append(" vs ").append(siege.defender())
                    .append(" (").append(siege.attackerPoints()).append(':').append(siege.defenderPoints()).append(')');
            if (!siege.status().isEmpty()) {
                details.append(" · ").append(siege.status());
            }
            if (siege.sessionsTotal() > 0) {
                details.append(" · ").append(siege.sessionsCompleted()).append('/').append(siege.sessionsTotal());
            }
            if (!siege.timeRemaining().isEmpty()) {
                details.append(" · ").append(siege.timeRemaining());
            }
            summary = details.toString();
        } else if (flagCount > 0) {
            summary = "FlagWar (" + flagCount + ")";
        } else {
            summary = "War";
        }
        return new TownWarState(true, summary, siege != null ? siege.flag() : null);
    }

    public record SiegeFlag(UUID world, double x, double y, double z) {}

    public record SiegeInfo(String attacker, String defender, int attackerPoints, int defenderPoints,
                            String status, int sessionsCompleted, int sessionsTotal, String timeRemaining,
                            SiegeFlag flag) {}

    public record TownWarState(boolean underAttack, String warStatus, SiegeFlag flag) {
        public static final TownWarState NONE = new TownWarState(false, "", null);
    }

    private record SiegeReader(Method getSieges, Method getTown, Method getStatus, Method isActive,
                               Method getStatusName, Method getAttackerName, Method getDefenderName,
                               Method getAttackerPoints, Method getDefenderPoints,
                               Method getSessionsCompleted, Method getSessionsTotal,
                               Method getTimeRemaining, Method getFlagLocation) {
        static SiegeReader open(Logger logger) {
            try {
                Class<?> controller = Class.forName("com.gmail.goosius.siegewar.SiegeController");
                Class<?> siege = Class.forName("com.gmail.goosius.siegewar.objects.Siege");
                Class<?> status = Class.forName("com.gmail.goosius.siegewar.enums.SiegeStatus");
                return new SiegeReader(
                        controller.getMethod("getSieges"),
                        siege.getMethod("getTown"),
                        siege.getMethod("getStatus"),
                        status.getMethod("isActive"),
                        optionalMethod(status, "getName"),
                        siege.getMethod("getAttackerName"),
                        siege.getMethod("getDefenderName"),
                        siege.getMethod("getAttackerBattlePoints"),
                        siege.getMethod("getDefenderBattlePoints"),
                        optionalMethod(siege, "getNumBattleSessionsCompleted"),
                        optionalClassMethod("com.gmail.goosius.siegewar.settings.SiegeWarSettings",
                                "getSiegeDurationBattleSessions"),
                        optionalMethod(siege, "getFormattedBattleTimeRemaining"),
                        optionalMethod(siege, "getFlagLocation"));
            } catch (ReflectiveOperationException exception) {
                logger.log(Level.WARNING, "Could not bind SiegeWar API", exception);
                return null;
            }
        }

        private static Method optionalMethod(Class<?> type, String name) {
            try {
                return type.getMethod(name);
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }

        private static Method optionalClassMethod(String className, String name) {
            try {
                return Class.forName(className).getMethod(name);
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        Map<UUID, SiegeInfo> readActiveSieges() throws ReflectiveOperationException {
            Object raw = getSieges.invoke(null);
            if (!(raw instanceof List<?> list) || list.isEmpty()) {
                return Map.of();
            }
            int sessionsTotal = getSessionsTotal != null && getSessionsTotal.invoke(null) instanceof Number n
                    ? n.intValue() : 0;
            Map<UUID, SiegeInfo> active = new HashMap<>();
            for (Object item : list) {
                if (item == null) {
                    continue;
                }
                Object status = getStatus.invoke(item);
                if (status == null || !Boolean.TRUE.equals(isActive.invoke(status))) {
                    continue;
                }
                Object townObj = getTown.invoke(item);
                if (townObj instanceof Town town) {
                    String attacker = String.valueOf(getAttackerName.invoke(item));
                    String defender = String.valueOf(getDefenderName.invoke(item));
                    int attackerPoints = ((Number) getAttackerPoints.invoke(item)).intValue();
                    int defenderPoints = ((Number) getDefenderPoints.invoke(item)).intValue();
                    String statusName = getStatusName != null ? String.valueOf(getStatusName.invoke(status)) : "";
                    int sessionsCompleted = getSessionsCompleted != null
                            && getSessionsCompleted.invoke(item) instanceof Number n ? n.intValue() : 0;
                    String timeRemaining = getTimeRemaining != null
                            ? String.valueOf(getTimeRemaining.invoke(item)) : "";
                    SiegeFlag flag = readFlagLocation(item);
                    active.put(town.getUUID(), new SiegeInfo(attacker, defender, attackerPoints, defenderPoints,
                            statusName, sessionsCompleted, sessionsTotal, timeRemaining, flag));
                }
            }
            return active;
        }

        private SiegeFlag readFlagLocation(Object item) throws ReflectiveOperationException {
            if (getFlagLocation == null) {
                return null;
            }
            Object locObj = getFlagLocation.invoke(item);
            if (locObj instanceof Location loc && loc.isWorldLoaded() && loc.getWorld() != null) {
                return new SiegeFlag(loc.getWorld().getUID(), loc.getX(), loc.getY(), loc.getZ());
            }
            return null;
        }
    }

    private record FlagWarReader(Method isUnderAttack, Method getCellsUnderAttack, Method getAllCellsUnderAttack) {
        static FlagWarReader open(Logger logger) {
            try {
                Class<?> api = Class.forName("io.github.townyadvanced.flagwar.FlagWarAPI");
                return new FlagWarReader(
                        api.getMethod("isUnderAttack", Town.class),
                        api.getMethod("getCellsUnderAttack", Town.class),
                        api.getMethod("getCellsUnderAttack"));
            } catch (ReflectiveOperationException exception) {
                logger.log(Level.WARNING, "Could not bind FlagWar API", exception);
                return null;
            }
        }

        boolean hasAnyFlags() throws ReflectiveOperationException {
            Object raw = getAllCellsUnderAttack.invoke(null);
            return raw instanceof List<?> list && !list.isEmpty();
        }

        int activeFlags(Town town) throws ReflectiveOperationException {
            if (!Boolean.TRUE.equals(isUnderAttack.invoke(null, town))) {
                return 0;
            }
            Object raw = getCellsUnderAttack.invoke(null, town);
            return raw instanceof List<?> list ? list.size() : 1;
        }
    }
}
