package net.helixmc.core;

import net.helixmc.core.time.GameTime;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class GameTimeTest {
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private static GameTime test() {
        return new GameTime(KL, LocalDateTime.parse("2026-12-15T00:00"), 14, LocalTime.of(20, 0), LocalTime.of(23, 0));
    }

    private static Instant at(String local) {
        return LocalDateTime.parse(local).atZone(KL).toInstant();
    }

    @Test
    void seasonEndsAtMidnightAfterTheLastDay() {
        GameTime t = test();
        assertEquals(LocalDateTime.parse("2026-12-29T00:00").atZone(KL), t.seasonEnd());
        assertTrue(t.seasonRunning(at("2026-12-28T23:59:59")));
        assertFalse(t.seasonRunning(at("2026-12-29T00:00")));
        assertTrue(t.seasonHasEnded(at("2026-12-29T00:00")));
    }

    @Test
    void notRunningBeforeStart() {
        GameTime t = test();
        assertFalse(t.seasonRunning(at("2026-12-14T23:59")));
        assertEquals(0, t.seasonDay(at("2026-12-14T23:59")));
    }

    @Test
    void seasonDaysAreOneBased() {
        GameTime t = test();
        assertEquals(1, t.seasonDay(at("2026-12-15T00:00")));
        assertEquals(1, t.seasonDay(at("2026-12-15T23:59")));
        assertEquals(2, t.seasonDay(at("2026-12-16T00:00")));
        assertEquals(14, t.seasonDay(at("2026-12-28T12:00")));
    }

    @Test
    void raidWindowIsStartInclusiveEndExclusive() {
        GameTime t = test();
        assertFalse(t.inRaidWindow(at("2026-12-16T19:59:59")));
        assertTrue(t.inRaidWindow(at("2026-12-16T20:00")));
        assertTrue(t.inRaidWindow(at("2026-12-16T22:59:59")));
        assertFalse(t.inRaidWindow(at("2026-12-16T23:00")));
    }

    @Test
    void raidWindowUsesMalaysiaTimeNotUtc() {
        GameTime t = test();
        // 13:00 UTC is 21:00 in Kuala Lumpur: inside the window.
        assertTrue(t.inRaidWindow(Instant.parse("2026-12-16T13:00:00Z")));
        // 20:00 UTC is 04:00 next day in Kuala Lumpur: outside.
        assertFalse(t.inRaidWindow(Instant.parse("2026-12-16T20:00:00Z")));
    }

    @Test
    void windowCrossingMidnightWorksAndNightBelongsToTheOpeningDate() {
        GameTime t = new GameTime(KL, LocalDateTime.parse("2026-12-15T00:00"), 14, LocalTime.of(22, 0), LocalTime.of(2, 0));
        assertTrue(t.inRaidWindow(at("2026-12-16T23:30")));
        assertTrue(t.inRaidWindow(at("2026-12-17T01:30")));
        assertFalse(t.inRaidWindow(at("2026-12-17T02:00")));
        assertFalse(t.inRaidWindow(at("2026-12-17T12:00")));
        assertEquals(LocalDate.parse("2026-12-16"), t.nightOf(at("2026-12-16T23:30")));
        assertEquals(LocalDate.parse("2026-12-16"), t.nightOf(at("2026-12-17T01:30")));
    }

    @Test
    void sameDayWindowNightIsTheSameDate() {
        GameTime t = test();
        assertEquals(LocalDate.parse("2026-12-16"), t.nightOf(at("2026-12-16T21:00")));
    }
}
