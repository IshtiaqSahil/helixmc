package net.helixmc.api.event;

import net.helixmc.api.model.Clan;
import net.helixmc.api.model.RaidResult;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** Fired by the core when the raid duel ends, or when the answer window passes with no answer. */
public final class RaidEndEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Clan attacker;
    private final Clan defender;
    private final RaidResult result;
    private final long areaLost;

    public RaidEndEvent(Clan attacker, Clan defender, RaidResult result, long areaLost) {
        this.attacker = attacker;
        this.defender = defender;
        this.result = result;
        this.areaLost = areaLost;
    }

    public Clan attacker() { return attacker; }
    public Clan defender() { return defender; }
    public RaidResult result() { return result; }
    /** Land the defender lost, in blocks squared (0 if it held). */
    public long areaLost() { return areaLost; }

    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
