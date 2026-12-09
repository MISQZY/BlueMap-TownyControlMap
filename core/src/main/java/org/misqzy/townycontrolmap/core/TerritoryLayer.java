package org.misqzy.townycontrolmap.core;

import java.util.List;
import java.util.Set;

import org.misqzy.townycontrolmap.core.TerritorySnapshot.Plot;

public record TerritoryLayer(String key, Kind kind) {
    public static final TerritoryLayer TOWNS = new TerritoryLayer("towns", Kind.TOWNS);
    public static final TerritoryLayer NATIONS = new TerritoryLayer("nations", Kind.NATIONS);
    public static final TerritoryLayer RESIDENTS = new TerritoryLayer("residents", Kind.OWNED_PLOTS);
    public static final TerritoryLayer TARGET_PLOTS = new TerritoryLayer("target-plots", Kind.PLOT_TYPES);
    public static final List<TerritoryLayer> BASIC = List.of(TOWNS, NATIONS);

    public boolean basic() {
        return kind == Kind.TOWNS || kind == Kind.NATIONS;
    }

    Group group(Plot plot, Set<String> types) {
        return switch (kind) {
            case TOWNS -> new Group("", "", "");
            case NATIONS -> null;
            case OWNED_PLOTS -> plot.owner() != null && (types.isEmpty() || types.contains(plot.type()))
                    ? new Group(plot.owner().id().toString(), plot.owner().name(), "") : null;
            case PLOT_TYPES -> types.contains(plot.type()) ? new Group(plot.type(), "", plot.type()) : null;
            case FOR_SALE -> plot.forSale() && (types.isEmpty() || types.contains(plot.type()))
                    ? new Group(plot.type() + "." + Double.doubleToLongBits(plot.price()), "", plot.type(), plot.price()) : null;
            case AT_WAR, RUINED, NEUTRAL -> new Group("", "", "");
        };
    }

    public enum Kind { TOWNS, NATIONS, OWNED_PLOTS, PLOT_TYPES, FOR_SALE, AT_WAR, RUINED, NEUTRAL }

    record Group(String id, String owner, String type, double price) {
        Group(String id, String owner, String type) {
            this(id, owner, type, -1.0);
        }
    }
}
