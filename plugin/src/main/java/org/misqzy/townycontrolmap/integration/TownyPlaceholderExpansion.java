package org.misqzy.townycontrolmap.integration;

import java.util.Locale;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.java.JavaPlugin;
import org.misqzy.townycontrolmap.towny.TownPlaceholderData;

public final class TownyPlaceholderExpansion extends PlaceholderExpansion {
    private final JavaPlugin plugin;
    private final TownPlaceholderData data;

    private TownyPlaceholderExpansion(JavaPlugin plugin, TownPlaceholderData data) {
        this.plugin = plugin;
        this.data = data;
    }

    public static Runnable start(JavaPlugin plugin, TownPlaceholderData data) {
        var expansion = new TownyPlaceholderExpansion(plugin, data);
        if (!expansion.register()) {
            plugin.getLogger().warning("Could not register the townycontrolmap PlaceholderAPI expansion");
            return null;
        }
        return expansion::unregister;
    }

    @Override
    public String getIdentifier() {
        return "townycontrolmap";
    }

    @Override
    public String getAuthor() {
        return plugin.getName();
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String parameter) {
        if (player == null) {
            return null;
        }
        var town = data.get(player.getUniqueId());
        return switch (parameter.toLowerCase(Locale.ROOT)) {
            case "town" -> town.town();
            case "nation" -> town.nation();
            case "mayor" -> town.mayor();
            case "king" -> town.king();
            case "resident_count" -> Integer.toString(town.residentCount());
            case "claimed_plots" -> Integer.toString(town.claimedPlots());
            case "enemies_count" -> Integer.toString(town.enemiesCount());
            case "at_war" -> Boolean.toString(town.atWar());
            default -> null;
        };
    }
}
