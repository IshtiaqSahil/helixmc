package net.helixmc.api.model;

/** Why a clan's Core health (and so its Barrier) changed. */
public enum BarrierChangeCause {
    /** Shards were put into the Core. */
    DEPOSIT,
    /** A raid duel was won, or a raid went unanswered. */
    RAID,
    /** Nobody in the clan logged in for the offline limit. */
    DECAY,
    /** A staff command changed it. */
    ADMIN
}
