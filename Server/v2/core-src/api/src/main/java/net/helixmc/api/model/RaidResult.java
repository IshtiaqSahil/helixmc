package net.helixmc.api.model;

/** How a raid ended. */
public enum RaidResult {
    /** Attackers broke the arena Core (fully or partly): the defender lost area. */
    ATTACKER_WON,
    /** The duel ended (2 minutes or all attackers dead) without a full break; area lost may still be above 0. */
    DEFENDER_HELD,
    /** The defender did not start the duel within the answer window. */
    UNANSWERED
}
