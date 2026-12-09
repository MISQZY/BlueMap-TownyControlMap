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
import org.misqzy.townycontrolmap.integration.WarIntegrations.SiegeFlag;
import org.misqzy.townycontrolmap.integration.WarIntegrations.SiegeInfo;

record SiegeWarBridge(Method getSieges, Method getTown, Method getStatus, Method isActive,
                      Method getStatusName, Method getAttackerName, Method getDefenderName,
                      Method getAttackerPoints, Method getDefenderPoints,
                      Method getSessionsCompleted, Method getSessionsTotal,
                      Method getTimeRemaining, Method getFlagLocation) {
    static SiegeWarBridge open(Logger logger) {
        try {
            Class<?> controller = Class.forName("com.gmail.goosius.siegewar.SiegeController");
            Class<?> siege = Class.forName("com.gmail.goosius.siegewar.objects.Siege");
            Class<?> status = Class.forName("com.gmail.goosius.siegewar.enums.SiegeStatus");
            return new SiegeWarBridge(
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
