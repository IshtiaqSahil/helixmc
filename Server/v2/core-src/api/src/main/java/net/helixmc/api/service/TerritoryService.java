package net.helixmc.api.service;

import net.helixmc.api.model.Clan;
import org.bukkit.Location;

import java.util.Optional;

/** Land, Barriers and safe areas. Implemented by the core. Areas are in blocks squared. */
public interface TerritoryService {

    /** The clan that holds the land at this spot, or empty if it is free land. */
    Optional<Clan> ownerAt(Location location);

    /**
     * Whether PvP loss rules are off at this spot (inside a Barrier, in the market, in the stands,
     * in the Nether mine). Dying here costs nothing.
     */
    boolean isSafe(Location location);

    /** Land the clan actually holds right now. */
    long landArea(Clan clan);

    /** Radius of the clan's round Barrier, worked out from Core health. Never below the start radius. */
    double barrierRadius(Clan clan);
}
