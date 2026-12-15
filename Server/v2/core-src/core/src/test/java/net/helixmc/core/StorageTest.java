package net.helixmc.core;

import net.helixmc.core.storage.Storage;
import net.helixmc.core.storage.Storage.LandCell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class StorageTest {
    private static final Logger LOG = Logger.getLogger("test");

    @Test
    void dataSurvivesReopen(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("helix.db");
        UUID p = UUID.randomUUID();
        try (Storage s = Storage.open(file, LOG)) {
            s.ensureClans(List.of("tower", "well"));
            s.setHealth("tower", 250);
            s.setMarketStock("well", 12);
            s.addMember(p, "Alex", "tower", 1000L);
            s.touchMember(p, "AlexRenamed", 5000L);
            s.setLand(List.of(new LandCell("world", 0, 0, "tower"), new LandCell("world", -1, 7, "well")));
            s.setMeta("season", "1");
        }
        try (Storage s = Storage.open(file, LOG)) {
            var clans = s.loadClans();
            assertEquals(2, clans.size());
            assertEquals(250, clans.stream().filter(c -> c.id().equals("tower")).findFirst().orElseThrow().health());
            assertEquals(12, clans.stream().filter(c -> c.id().equals("well")).findFirst().orElseThrow().marketStock());

            var members = s.loadMembers();
            assertEquals(1, members.size());
            assertEquals(p, members.get(0).uuid());
            assertEquals("AlexRenamed", members.get(0).name());
            assertEquals("tower", members.get(0).clanId());
            assertEquals(1000L, members.get(0).joinedMs());
            assertEquals(5000L, members.get(0).lastSeenMs());

            List<LandCell> land = new ArrayList<>();
            s.forEachLand(land::add);
            assertEquals(2, land.size());
            assertEquals("1", s.getMeta("season"));
        }
    }

    @Test
    void ensureClansKeepsExistingValues(@TempDir Path dir) throws Exception {
        try (Storage s = Storage.open(dir.resolve("helix.db"), LOG)) {
            s.ensureClans(List.of("tower"));
            s.setHealth("tower", 99);
            s.ensureClans(List.of("tower", "gate"));
            var clans = s.loadClans();
            assertEquals(2, clans.size());
            assertEquals(99, clans.stream().filter(c -> c.id().equals("tower")).findFirst().orElseThrow().health());
        }
    }

    @Test
    void addMemberNeverMovesAClan(@TempDir Path dir) throws Exception {
        UUID p = UUID.randomUUID();
        try (Storage s = Storage.open(dir.resolve("helix.db"), LOG)) {
            s.ensureClans(List.of("tower", "well"));
            s.addMember(p, "Alex", "tower", 1L);
            s.addMember(p, "Alex", "well", 2L);
            assertEquals("tower", s.loadMembers().get(0).clanId());
        }
    }

    @Test
    void landOverwriteAndDelete(@TempDir Path dir) throws Exception {
        try (Storage s = Storage.open(dir.resolve("helix.db"), LOG)) {
            s.ensureClans(List.of("tower", "well"));
            s.setLand(List.of(new LandCell("world", 3, 3, "tower")));
            s.setLand(List.of(new LandCell("world", 3, 3, "well"), new LandCell("world", 4, 4, "tower")));
            s.setLand(List.of(new LandCell("world", 4, 4, null)));
            List<LandCell> land = new ArrayList<>();
            s.forEachLand(land::add);
            assertEquals(List.of(new LandCell("world", 3, 3, "well")), land);
        }
    }

    @Test
    void bigLandBatchIsFast(@TempDir Path dir) throws Exception {
        try (Storage s = Storage.open(dir.resolve("helix.db"), LOG)) {
            s.ensureClans(List.of("tower"));
            List<LandCell> cells = new ArrayList<>();
            for (int x = 0; x < 450; x++) for (int z = 0; z < 450; z++) cells.add(new LandCell("world", x, z, "tower"));
            long t0 = System.nanoTime();
            s.setLand(cells);
            s.flush();
            long ms = (System.nanoTime() - t0) / 1_000_000;
            List<LandCell> back = new ArrayList<>();
            s.forEachLand(back::add);
            assertEquals(450 * 450, back.size());
            assertTrue(ms < 20_000, "202,500 cells took " + ms + " ms");
        }
    }

    @Test
    void refusesDatabaseFromNewerVersion(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("helix.db");
        Class.forName("org.sqlite.JDBC");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = c.createStatement()) {
            st.execute("PRAGMA user_version=99");
        }
        assertThrows(java.sql.SQLException.class, () -> Storage.open(file, LOG));
    }
}
