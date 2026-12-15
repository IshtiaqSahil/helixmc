package net.helixmc.api.model;

/**
 * A clan. Identity is the {@code id}; {@code displayName} is only for showing to players
 * (clan names and colours are placeholders: Tower, Well, Gate).
 *
 * @param id stable lowercase id, e.g. "tower". Used in config and the database.
 * @param displayName shown to players, e.g. "Tower"
 */
public record Clan(String id, String displayName) {}
