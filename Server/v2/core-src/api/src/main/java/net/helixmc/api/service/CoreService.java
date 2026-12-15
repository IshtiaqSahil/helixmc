package net.helixmc.api.service;

import net.helixmc.api.model.Clan;
import net.helixmc.api.model.DepositResult;
import org.bukkit.entity.Player;

/**
 * Core health and the clan's shard stock for the market. Implemented by the core.
 *
 * <p>Health is counted in shards. Barrier size is worked out from health and is not stored
 * (see {@link TerritoryService#barrierRadius}).
 */
public interface CoreService {

    /** Current Core health of the clan. */
    long health(Clan clan);

    /**
     * Take {@code amount} shards from the player's inventory and add them to their own clan's Core.
     * Fires {@code ShardDepositEvent} first; if that is cancelled nothing is taken.
     * Must be called on the main server thread.
     */
    DepositResult deposit(Player player, int amount);

    /** Shards the clan's market stock holds right now (players buy these with money). */
    int marketStock(Clan clan);

    /** Add shards to the clan's market stock (for example when a clan quest is finished). */
    void addToMarketStock(Clan clan, int amount);

    /**
     * Take shards out of the market stock.
     *
     * @return true if the whole amount was available and has been taken, false (nothing taken) otherwise
     */
    boolean takeFromMarketStock(Clan clan, int amount);
}
