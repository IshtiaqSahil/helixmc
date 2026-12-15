package net.helixmc.api.event;

import net.helixmc.api.model.BarrierChangeCause;
import net.helixmc.api.model.Clan;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** Fired by the core after a clan's Core health has changed. Land is in blocks squared. */
public final class BarrierChangeEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Clan clan;
    private final long oldHealth;
    private final long newHealth;
    private final long oldLand;
    private final long newLand;
    private final BarrierChangeCause cause;

    public BarrierChangeEvent(Clan clan, long oldHealth, long newHealth,
                              long oldLand, long newLand, BarrierChangeCause cause) {
        this.clan = clan;
        this.oldHealth = oldHealth;
        this.newHealth = newHealth;
        this.oldLand = oldLand;
        this.newLand = newLand;
        this.cause = cause;
    }

    public Clan clan() { return clan; }
    public long oldHealth() { return oldHealth; }
    public long newHealth() { return newHealth; }
    public long oldLand() { return oldLand; }
    public long newLand() { return newLand; }
    public BarrierChangeCause cause() { return cause; }

    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
