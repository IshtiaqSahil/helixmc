package net.helixmc.api.service;

import net.helixmc.api.model.Clan;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Which clan a player is in, and the list of clans. Implemented by the core. */
public interface ClanService {

    /** All clans, in a stable order. */
    List<Clan> clans();

    Optional<Clan> byId(String id);

    /** The clan this player belongs to, or empty if they have not picked one yet. */
    Optional<Clan> clanOf(UUID playerId);

    default Optional<Clan> clanOf(Player player) {
        return clanOf(player.getUniqueId());
    }

    /** Every member ever assigned to the clan (online or not). */
    Set<UUID> members(Clan clan);
}
