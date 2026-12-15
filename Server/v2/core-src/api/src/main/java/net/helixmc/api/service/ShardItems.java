package net.helixmc.api.service;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Shard items. A shard is an item tagged {@code helixmc:shard} (PersistentDataContainer).
 * Only the core creates shards: other modules (for example the Nether mine) call {@link #create}
 * and must not build shard items themselves.
 */
public interface ShardItems {

    /** A stack of {@code amount} shards (1 to the item's max stack size). */
    ItemStack create(int amount);

    boolean isShard(ItemStack item);

    /** Total shards the player carries (inventory and cursor). */
    int count(Player player);
}
