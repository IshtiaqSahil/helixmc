package net.helixmc.core.config;

/** A config value is missing or out of range. The message names the key, so it can be shown to staff. */
public final class ConfigException extends Exception {
    public ConfigException(String message) {
        super(message);
    }
}
