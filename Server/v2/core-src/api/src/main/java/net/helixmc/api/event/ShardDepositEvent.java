package net.helixmc.api.event;

import net.helixmc.api.model.Clan;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** Fired by the core before shards go into a Core. Cancel it to stop the deposit. */
public final class ShardDepositEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final Clan clan;
    private final int amount;
    private boolean cancelled;

    public ShardDepositEvent(Player player, Clan clan, int amount) {
        this.player = player;
        this.clan = clan;
        this.amount = amount;
    }

    public Player player() { return player; }
    public Clan clan() { return clan; }
    public int amount() { return amount; }

    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
