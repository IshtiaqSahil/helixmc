package net.helixmc.api.event;

import net.helixmc.api.model.Clan;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;
import java.util.UUID;

/** Fired by the core when a raid starts and the cost has been paid. */
public final class RaidStartEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Clan attacker;
    private final Clan defender;
    private final UUID startedBy;
    private final Instant time;

    public RaidStartEvent(Clan attacker, Clan defender, UUID startedBy, Instant time) {
        this.attacker = attacker;
        this.defender = defender;
        this.startedBy = startedBy;
        this.time = time;
    }

    public Clan attacker() { return attacker; }
    public Clan defender() { return defender; }
    /** The player who hit the wall and started the raid. */
    public UUID startedBy() { return startedBy; }
    public Instant time() { return time; }

    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
