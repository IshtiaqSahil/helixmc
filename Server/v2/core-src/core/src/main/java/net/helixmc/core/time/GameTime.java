package net.helixmc.core.time;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * All the game's clock rules in one place, in the configured time zone (Asia/Kuala_Lumpur).
 * Immutable and free of Bukkit, so it can be tested on its own.
 *
 * <p>Season: starts at {@code start}, runs {@code lengthDays} full days, and ends at 24:00 on the last day
 * (that is, the start of the day after it).
 */
public final class GameTime {

    private final ZoneId zone;
    private final ZonedDateTime seasonStart;
    private final ZonedDateTime seasonEnd;
    private final LocalTime raidStart;
    private final LocalTime raidEnd;

    public GameTime(ZoneId zone, LocalDateTime start, int lengthDays, LocalTime raidStart, LocalTime raidEnd) {
        this.zone = zone;
        this.seasonStart = start.atZone(zone);
        // Last day = the start's date + (lengthDays - 1); it ends at 24:00, which is the next midnight.
        this.seasonEnd = start.toLocalDate().plusDays(lengthDays).atStartOfDay(zone);
        this.raidStart = raidStart;
        this.raidEnd = raidEnd;
    }

    public ZoneId zone() { return zone; }
    public ZonedDateTime seasonStart() { return seasonStart; }
    /** The moment the season ends and the winner is counted. */
    public ZonedDateTime seasonEnd() { return seasonEnd; }

    public boolean seasonHasStarted(Instant now) { return !now.isBefore(seasonStart.toInstant()); }
    public boolean seasonHasEnded(Instant now) { return !now.isBefore(seasonEnd.toInstant()); }
    public boolean seasonRunning(Instant now) { return seasonHasStarted(now) && !seasonHasEnded(now); }

    /** Season day number, 1-based. 0 before the season starts, and lengthDays+1 or more after it ends. */
    public int seasonDay(Instant now) {
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate first = seasonStart.toLocalDate();
        if (now.isBefore(seasonStart.toInstant())) return 0;
        return (int) (today.toEpochDay() - first.toEpochDay()) + 1;
    }

    /** Whether a raid can be started right now. The window may cross midnight (e.g. 22:00 to 02:00). */
    public boolean inRaidWindow(Instant now) {
        LocalTime t = now.atZone(zone).toLocalTime();
        if (raidStart.equals(raidEnd)) return false;
        if (raidStart.isBefore(raidEnd)) {
            return !t.isBefore(raidStart) && t.isBefore(raidEnd);
        }
        return !t.isBefore(raidStart) || t.isBefore(raidEnd);
    }

    /**
     * The "night" a moment belongs to, as the date the raid window opened on. 21:00 on the 3rd and 01:00 on the
     * 4th (window 20:00 to 02:00) are both night "the 3rd". Used for the once-per-target-per-night limit.
     */
    public LocalDate nightOf(Instant moment) {
        ZonedDateTime z = moment.atZone(zone);
        if (raidStart.isAfter(raidEnd) && z.toLocalTime().isBefore(raidEnd)) {
            return z.toLocalDate().minusDays(1);
        }
        return z.toLocalDate();
    }

    /** Time left until the season ends (zero or negative once it has ended). */
    public Duration untilSeasonEnd(Instant now) {
        return Duration.between(now, seasonEnd.toInstant());
    }
}
