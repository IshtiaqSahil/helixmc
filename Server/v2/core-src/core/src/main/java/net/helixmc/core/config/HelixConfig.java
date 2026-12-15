package net.helixmc.core.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Typed, validated snapshot of config.yml. Immutable: a reload builds a new one, and if the new file
 * is bad the old snapshot stays in use.
 */
public record HelixConfig(
        ZoneId timezone,
        Season season,
        Clans clans,
        Barrier barrier,
        Raids raids,
        Duel duel,
        Death death,
        Decay decay) {

    public record Season(LocalDateTime start, int lengthDays) {}

    public record ClanDef(String id, String name, String color) {}

    public record Clans(List<ClanDef> list, int capUntilAllFull, int capMax, int centreDistance) {}

    public record Barrier(double startRadius, int areaPerShard) {}

    public record Raids(LocalTime windowStart, LocalTime windowEnd, int costShards, int answerMinutes,
                        double unansweredAreaLoss, int maxPerTargetPerNight, int maxPerTargetAtOnce) {}

    public record Duel(int maxPerSide, int coreHp, int respawnSeconds, int durationSeconds,
                       double maxAreaLoss, double hitIntervalSeconds,
                       double damageSword, double damageShield, double damageBow) {}

    public record Death(int moneyLost, int killerMaxShards) {}

    public record Decay(int offlineHours, double baseLossPercentPerHour, double extraLossPercentPerHourSquared) {}

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,31}");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    /** Reads and checks every value. Throws {@link ConfigException} naming the first bad key. */
    public static HelixConfig load(FileConfiguration c) throws ConfigException {
        ZoneId tz;
        try {
            tz = ZoneId.of(str(c, "timezone"));
        } catch (DateTimeException e) {
            throw new ConfigException("timezone: unknown time zone '" + c.getString("timezone") + "'");
        }

        Season season = new Season(
                dateTime(c, "season.start"),
                intIn(c, "season.length-days", 1, 365));

        List<ClanDef> defs = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        List<Map<?, ?>> raw = c.getMapList("clans.list");
        if (raw.isEmpty()) throw new ConfigException("clans.list: needs at least one clan");
        for (int i = 0; i < raw.size(); i++) {
            Map<?, ?> m = raw.get(i);
            String where = "clans.list[" + i + "]";
            String id = mapStr(m, "id", where);
            String name = mapStr(m, "name", where);
            String color = mapStr(m, "color", where);
            if (!ID.matcher(id).matches())
                throw new ConfigException(where + ".id: '" + id + "' must be lowercase letters, digits or _ (start with a letter)");
            if (!COLOR.matcher(color).matches())
                throw new ConfigException(where + ".color: '" + color + "' must look like #rrggbb");
            if (!seenIds.add(id)) throw new ConfigException(where + ".id: duplicate id '" + id + "'");
            defs.add(new ClanDef(id, name, color));
        }
        int capFirst = intIn(c, "clans.cap-until-all-full", 1, 1000);
        int capMax = intIn(c, "clans.cap-max", capFirst, 1000);
        Clans clans = new Clans(List.copyOf(defs), capFirst, capMax, intIn(c, "clans.centre-distance", 1, 100000));

        Barrier barrier = new Barrier(
                dbl(c, "barrier.start-radius", 1, 100000),
                intIn(c, "barrier.area-per-shard", 1, 1_000_000));

        Raids raids = new Raids(
                time(c, "raids.window-start"),
                time(c, "raids.window-end"),
                intIn(c, "raids.cost-shards", 0, 100000),
                intIn(c, "raids.answer-minutes", 1, 1440),
                dbl(c, "raids.unanswered-area-loss", 0, 1),
                intIn(c, "raids.max-per-target-per-night", 1, 100),
                intIn(c, "raids.max-per-target-at-once", 1, 100));

        Duel duel = new Duel(
                intIn(c, "duel.max-per-side", 1, 100),
                intIn(c, "duel.core-hp", 1, 1_000_000),
                intIn(c, "duel.respawn-seconds", 0, 3600),
                intIn(c, "duel.duration-seconds", 1, 3600),
                dbl(c, "duel.max-area-loss", 0, 1),
                dbl(c, "duel.hit-interval-seconds", 0.05, 60),
                dbl(c, "duel.damage.sword", 0, 100000),
                dbl(c, "duel.damage.shield", 0, 100000),
                dbl(c, "duel.damage.bow", 0, 100000));

        Death death = new Death(
                intIn(c, "death.money-lost", 0, 1_000_000_000),
                intIn(c, "death.killer-max-shards", 0, 100000));

        Decay decay = new Decay(
                intIn(c, "decay.offline-hours", 1, 24 * 365),
                dbl(c, "decay.base-loss-percent-per-hour", 0, 100),
                dbl(c, "decay.extra-loss-percent-per-hour-squared", 0, 100));

        return new HelixConfig(tz, season, clans, barrier, raids, duel, death, decay);
    }

    // --- helpers: each one names the key in its error ---

    private static String str(ConfigurationSection c, String key) throws ConfigException {
        String v = c.getString(key);
        if (v == null || v.isBlank()) throw new ConfigException(key + ": missing");
        return v;
    }

    private static String mapStr(Map<?, ?> m, String key, String where) throws ConfigException {
        Object v = m.get(key);
        if (v == null || v.toString().isBlank()) throw new ConfigException(where + "." + key + ": missing");
        return v.toString();
    }

    private static int intIn(ConfigurationSection c, String key, int min, int max) throws ConfigException {
        if (!c.isInt(key)) throw new ConfigException(key + ": must be a whole number");
        int v = c.getInt(key);
        if (v < min || v > max) throw new ConfigException(key + ": " + v + " is outside " + min + " to " + max);
        return v;
    }

    private static double dbl(ConfigurationSection c, String key, double min, double max) throws ConfigException {
        if (!c.isInt(key) && !c.isDouble(key)) throw new ConfigException(key + ": must be a number");
        double v = c.getDouble(key);
        if (Double.isNaN(v) || v < min || v > max) throw new ConfigException(key + ": " + v + " is outside " + min + " to " + max);
        return v;
    }

    private static LocalTime time(ConfigurationSection c, String key) throws ConfigException {
        try {
            return LocalTime.parse(str(c, key));
        } catch (DateTimeException e) {
            throw new ConfigException(key + ": '" + c.getString(key) + "' must look like 20:00");
        }
    }

    private static LocalDateTime dateTime(ConfigurationSection c, String key) throws ConfigException {
        try {
            return LocalDateTime.parse(str(c, key));
        } catch (DateTimeException e) {
            throw new ConfigException(key + ": '" + c.getString(key) + "' must look like 2026-12-15T00:00");
        }
    }
}
