package org.misqzy.townycontrolmap.integration;

import java.lang.reflect.Method;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.palmergames.bukkit.towny.object.Town;

record FlagWarBridge(Method isUnderAttack, Method getCellsUnderAttack, Method getAllCellsUnderAttack) {
    static FlagWarBridge open(Logger logger) {
        try {
            Class<?> api = Class.forName("io.github.townyadvanced.flagwar.FlagWarAPI");
            return new FlagWarBridge(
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
