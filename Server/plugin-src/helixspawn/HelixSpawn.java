package helixspawn;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import com.sun.net.httpserver.HttpServer;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

public class HelixSpawn extends JavaPlugin implements Listener {
    // ---- The hub (second version). It is an hourglass tower: base plate y=0..13, body, and a top plate y=146..159
    //      with an open centre. Spawn is the emerald block at -7, 169, 30; you stand on it (y=170), centred on the
    //      block, facing NORTH (-Z) at the portal arch 58 blocks away across the top plate.
    private static final double SPAWN_X = -6.5, SPAWN_Y = 170, SPAWN_Z = 30.5;
    private static final float SPAWN_YAW = 180f;
    private static final float END_PITCH = -3f;
    private static final double EYE = 1.62;

    // ---- Portal arch: a pointed gate in the plane z=-30..-28, x=-10..10, y=160..188; its opening faces south (+Z).
    private static final double ARCH_X = 0.5, ARCH_Y = 174;       // centre of the opening, to aim at
    private static final double ARCH_FRONT_Z = -28, ARCH_BACK_Z = -30;

    // ---- Phase 1: approach, then ascent. The camera starts far south of the hub, high up so the whole build is in
    //      view (at a 70 degree field of view, from z=220 and y=104 it sees y=-50..258; the hub is y=0..208; the
    //      server view distance must be big enough for the hub to be sent from that far: view-distance=16), then
    //      dives north to doorway height, in through the entrance in the south wall (open at x=-9..10, y=14..19,
    //      z~32) to the centre. There it pulls up in a smooth arc and climbs the open centre of the hourglass to
    //      the top plate, then swings out to your spawn and levels off facing the arch. It never turns: it faces
    //      north the whole way.
    //      (Nothing stands south of the hub, the line x=0.5 is clear at doorway height from there to the centre,
    //      and the axis is clear from y=14 to the top, so the flight never touches a block.)
    private static final double AXIS_X = 0.5, AXIS_Z = 0.5;
    private static final double APPROACH_Z = 220;    // where the camera starts, far south of the hub
    private static final double APPROACH_HIGH_Y = 104; // starting height: halfway up the build
    private static final double LEVEL_Z = 50;        // the dive ends here: level at the entrance height from then on
    private static final double DIVE_PITCH_FACTOR = 0.30; // how much of the dive's slope the view tilts down by
    private static final double APPROACH_Y = 16.8;   // eye height: the middle of the entrance (open y=14..19)
    private static final double BEND_R = 12;         // radius of the pull-up from level flight to straight up
    private static final int APPROACH_TICKS = 110;   // dive + fly in + pull-up, from rest (fewer ticks = faster flight)
    // The speed at the end of the pull-up (blocks per tick). The climb starts at exactly this speed.
    private static final double LINE_LEN = APPROACH_Z - (AXIS_Z + BEND_R);
    private static final double BEND_LEN = BEND_R * Math.PI / 2;
    private static final double V_ARC_END = (LINE_LEN + BEND_LEN) * (Math.PI / 2) / APPROACH_TICKS;
    // The climb starts at that speed, speeds up by CLIMB_BOOST (blocks/tick) in the middle, and slows to
    // CLIMB_EXIT_SPEED as it reaches EXIT_Y, just above the top plate (surface y=159), where the swing out to the
    // spawn begins, leaving at that speed and gliding to a stop. A bigger boost = a faster climb.
    private static final double EXIT_Y = 158;
    private static final double CLIMB_EXIT_SPEED = 0.70;
    private static final double CLIMB_BOOST = 1.10;
    private static final double CLIMB_FROM_Y = APPROACH_Y + BEND_R;
    private static final double CLIMB_LEN = EXIT_Y - CLIMB_FROM_Y;
    private static final int CLIMB_TICKS = (int) Math.round(CLIMB_LEN
            / (V_ARC_END + (CLIMB_EXIT_SPEED - V_ARC_END) / 2 + 2 * CLIMB_BOOST / Math.PI));
    private static final int SWING_TICKS = 45;
    private static final int DESCENT_TICKS = APPROACH_TICKS + CLIMB_TICKS + SWING_TICKS; // (the phase is still called DESCENT)

    // ---- Phase 2: pull back from the player's eyes to a front view. The menu camera looks due north (-Z) from the
    //      south-west of the spawn (offset -1.7, +1.6, +2.4), close enough that the player fills about half the
    //      screen height, about 78% across. Behind them: the top plate, and the arch far off.
    private static final int PAN_TICKS = 36;
    private static final double MENU_X = SPAWN_X - 1.7, MENU_Y = SPAWN_Y + 1.6, MENU_Z = SPAWN_Z + 2.4;
    private static final float MENU_YAW = 180f, MENU_PITCH = 0f;

    // ---- Phase 3: ease back to the player's eyes, then dolly north across the plate and through the arch.
    private static final int DOLLY_TICKS = 90;
    // The camera runs through the arch (plane z=-30..-28) and stops just past it, at z=-31.5.
    private static final double DOLLY_END_X = ARCH_X, DOLLY_END_Y = 172.5, DOLLY_END_Z = ARCH_BACK_Z - 1.5;
    // The white builds only as the camera reaches the arch: starting 11 blocks before the front face, fully white
    // at the face itself. Converted to a point in the run by uAtZ() below, since the run eases in and out.
    private static final double BLOOM_START_Z = ARCH_FRONT_Z + 11, BLOOM_FULL_Z = ARCH_FRONT_Z;
    private static final double ARCH_LOOK_MIN = 6.0; // stop re-aiming at the arch once we are this close (avoids a flip)
    private static final int HOLD_TICKS = 18;       // full white before the reveal; +10 ticks (0.5s) later than before
    private static final int RELEASE_TICKS = 40;

    // ---- Menu wall: image panels hung in the air WALL_D blocks in front of the menu camera.
    //      u = blocks right of the wall centre, v = blocks above it. Sizes are in blocks.
    //      The floor is at v = -1.6, so nothing may reach below about -1.5.
    private static final double WALL_D = 2.6;
    private static final double WALL_CX = MENU_X, WALL_CY = MENU_Y, WALL_CZ = MENU_Z - WALL_D;
    private static final double BTN_U = -1.15, BTN_W = 2.6, BTN_H = 0.58;
    private static final String PACK_NAMESPACE = "helixmc";
    private static final long ATTACH_DELAY_TICKS = 8L;

    /** A menu panel. selectable panels have a hover model and can be chosen with W/S. */
    private record PanelDef(String id, String model, String hoverModel, double u, double v, double w, double h) {
        boolean selectable() { return hoverModel != null; }
    }

    private static final List<PanelDef> PANELS = List.of(
            new PanelDef("play", "btn_play", "btn_play_hover", BTN_U, 0.80, BTN_W, BTN_H),
            new PanelDef("discord", "btn_discord", "btn_discord_hover", BTN_U, 0.08, BTN_W, BTN_H),
            new PanelDef("website", "btn_website", "btn_website_hover", BTN_U, -0.64, BTN_W, BTN_H),
            new PanelDef("disconnect", "btn_disconnect", "btn_disconnect_hover", BTN_U - BTN_W / 2 + 0.21, -1.28, 0.42, 0.42),
            new PanelDef("wordmark", "wordmark", null, 0.00, 1.55, 1.50, 0.45),
            new PanelDef("logo", "logo", null, 2.20, 1.20, 0.85, 1.15));

    private static final String HINT = "W / S  Choose     |     Space or Click  Select";

    // ---- Menu camera motion: the camera drifts toward whichever button is highlighted. It is a damped spring,
    //      so it overshoots a touch and settles.
    //      The camera only MOVES here, it never turns. Minecraft sends an entity's rotation in steps of 1.4
    //      degrees, so small turns come out as jerky jumps, while positions are sent in fine steps and stay smooth.
    private static final double CAM_SHIFT_X = 0.16, CAM_SHIFT_Y = 0.12; // blocks of drift per block the button is off-centre
    private static final double SPRING_K = 0.08, SPRING_DAMP = 0.82;
    private static final double NUDGE_Y = 0.014, NUDGE_PUSH = 0.012;   // kick when the highlight moves (blocks per tick)
    private static final double SWAY = 0.012;                          // idle breathing, blocks

    // ---- Menu links. Leave empty until they exist.
    private static final String DISCORD_URL = "";
    private static final String WEBSITE_URL = "";

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("helixmc-resource-pack".getBytes());
    private static final UUID SKY_ID = UUID.nameUUIDFromBytes("helixmc-sky-pack".getBytes());
    private static final long PACK_TIMEOUT_TICKS = 400L;

    private final Map<UUID, Sequence> sequences = new HashMap<>();
    private boolean introEnabled = false;

    // ---- Resource pack (menu art), served by a tiny built-in web server.
    private byte[] packBytes;
    private byte[] packHash;
    private byte[] skyBytes;     // purple nebula sky: optional, separate from the menu pack
    private byte[] skyHash;
    private HttpServer packServer;
    private int packPort = 8123;
    private final Map<UUID, Set<UUID>> awaitingPack = new HashMap<>();   // player -> pack ids still loading
    private final Set<UUID> packLoaded = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        // The camera sequence is built around the old hub's geometry (shaft, menu wall, arch). Off until it is redone.
        introEnabled = getConfig().getBoolean("intro.enabled", false);
        startPackServer();
        if (!introEnabled) getLogger().info("Intro is off (intro.enabled: false). Players just spawn.");
        Bukkit.getScheduler().runTask(this, this::placeOriginBlock);
        if (introEnabled) Bukkit.getScheduler().runTask(this, this::pinHubChunks);
    }

    /**
     * Keep the hub's chunks loaded. The intro flies the camera 100+ blocks across the hub in seconds, and teleporting
     * the camera into unloaded chunks would stall the server loading them from disk one at a time.
     */
    private void pinHubChunks() {
        World w = hub();
        if (w == null) return;
        int n = 0;
        for (int cx = -5; cx <= 4; cx++) {           // x -80 .. 79: the hub is +-66
            for (int cz = -4; cz <= 14; cz++) {       // z -64 .. 239: the hub is +-61, the camera starts at z=220
                w.addPluginChunkTicket(cx, cz, this);
                n++;
            }
        }
        getLogger().info("Pinned " + n + " hub chunks in memory for the intro.");
    }

    /**
     * One-shot: if plugins/HelixSpawn/place-origin-block exists, put a single stone block at 0,0,0 in the End and
     * delete the file. Used after wiping the End so it is empty apart from that one block.
     */
    private void placeOriginBlock() {
        Path flag = getDataFolder().toPath().resolve("place-origin-block");
        if (!Files.exists(flag)) return;
        World w = hub();
        if (w == null) return;
        w.getBlockAt(0, 0, 0).setType(Material.STONE);
        try {
            Files.delete(flag);
        } catch (IOException e) {
            getLogger().warning("Could not delete " + flag + ": " + e);
        }
        getLogger().info("Placed the origin block (stone) at 0,0,0 in the End");
    }

    @Override
    public void onDisable() {
        for (Sequence s : new HashMap<>(sequences).values()) s.abort();
        if (packServer != null) packServer.stop(0);
    }

    private void startPackServer() {
        try {
            Path menu = getDataFolder().toPath().resolve("resourcepack.zip");
            if (introEnabled && Files.isRegularFile(menu)) {
                packBytes = Files.readAllBytes(menu);
                packHash = MessageDigest.getInstance("SHA-1").digest(packBytes);
            } else if (introEnabled) {
                getLogger().warning("No resourcepack.zip in " + getDataFolder() + " - menu will use the plain dialog.");
            }
            Path sky = getDataFolder().toPath().resolve("skypack.zip");
            if (Files.isRegularFile(sky)) {
                skyBytes = Files.readAllBytes(sky);
                skyHash = MessageDigest.getInstance("SHA-1").digest(skyBytes);
            }
            if (packBytes == null && skyBytes == null) return;
            packPort = getConfig().getInt("pack.port", 8123);
            packServer = HttpServer.create(new InetSocketAddress(packPort), 0);
            if (packBytes != null) serve("/pack.zip", packBytes);
            if (skyBytes != null) serve("/sky.zip", skyBytes);
            packServer.setExecutor(Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "HelixSpawn-pack");
                t.setDaemon(true);
                return t;
            }));
            packServer.start();
            getLogger().info("Resource packs served on port " + packPort + " (menu " + (packBytes == null ? 0 : packBytes.length)
                    + " bytes, sky " + (skyBytes == null ? 0 : skyBytes.length) + " bytes)");
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            getLogger().severe("Could not start the resource pack server: " + e);
            packBytes = null;
            packHash = null;
            skyBytes = null;
            skyHash = null;
        }
    }

    private void serve(String path, byte[] data) {
        packServer.createContext(path, ex -> {
            ex.getResponseHeaders().add("Content-Type", "application/zip");
            ex.sendResponseHeaders(200, data.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(data);
            }
        });
    }

    /** URL the player should download the pack from: the configured one, or the address they joined with. */
    private String packUrl(Player p) { return packUrl(p, "pack.url", "/pack.zip"); }

    private String packUrl(Player p, String key, String path) {
        String configured = getConfig().getString(key, "");
        if (configured != null && !configured.isBlank()) return configured;
        InetSocketAddress vh = p.getVirtualHost();
        String host = vh != null ? vh.getHostString() : "localhost";
        return "http://" + host + ":" + packPort + path;
    }

    private World hub() {
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == World.Environment.THE_END) return w;
        }
        return null;
    }

    private Location spawn() {
        World w = hub();
        return w == null ? null : new Location(w, SPAWN_X, SPAWN_Y, SPAWN_Z, SPAWN_YAW, 0f);
    }

    // ================================================================= events
    @EventHandler
    public void onSpawn(AsyncPlayerSpawnLocationEvent e) {
        Location l = spawn();
        if (l != null) e.setSpawnLocation(l);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Location l = spawn();
        if (l != null) e.setRespawnLocation(l);
    }

    @EventHandler
    public void onDragon(EntitySpawnEvent e) {
        if (e.getEntityType() == EntityType.ENDER_DRAGON) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // Earlier versions of this plugin froze players by setting their fly speed to 0, and a /save-all during the
        // menu stored that in their player data. The menu no longer touches it, so always start from the default.
        p.setFlySpeed(0.1f);
        Set<UUID> pending = new HashSet<>();
        if (introEnabled && packBytes != null) {
            p.setResourcePack(PACK_ID, packUrl(p), packHash, Component.text("HelixMC menu art"), false);
            pending.add(PACK_ID);
        }
        if (skyBytes != null) {
            p.addResourcePack(SKY_ID, packUrl(p, "pack.sky-url", "/sky.zip"), skyHash, "HelixMC night sky", false);
            pending.add(SKY_ID);
        }
        if (!introEnabled) return;
        if (pending.isEmpty()) {
            // Give the client a moment to finish loading terrain before the camera starts.
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (p.isOnline()) play(p);
            }, 30L);
            return;
        }
        // Every pack reloads the client's resources, which would disturb a running camera, so wait until all of them
        // have loaded (or failed); fall back to the plain dialog menu.
        awaitingPack.put(p.getUniqueId(), pending);
        Bukkit.getScheduler().runTaskLater(this, () -> packsDone(p), PACK_TIMEOUT_TICKS);
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent e) {
        Player p = e.getPlayer();
        UUID id = e.getID();
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> {
                if (PACK_ID.equals(id)) packLoaded.add(p.getUniqueId());
                packSettled(p, id);
            }
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> packSettled(p, id);
            default -> { /* accepted / downloaded: keep waiting */ }
        }
    }

    private void packSettled(Player p, UUID id) {
        Set<UUID> pending = awaitingPack.get(p.getUniqueId());
        if (pending == null) return;
        pending.remove(id);
        if (pending.isEmpty()) packsDone(p);
    }

    /** All packs loaded or definitively failed (or we timed out): start the sequence once. */
    private void packsDone(Player p) {
        if (awaitingPack.remove(p.getUniqueId()) == null) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline()) play(p);
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        awaitingPack.remove(e.getPlayer().getUniqueId());
        packLoaded.remove(e.getPlayer().getUniqueId());
        Sequence s = sequences.get(e.getPlayer().getUniqueId());
        if (s != null) s.abort();
    }

    // Sneaking while spectating an entity fires this. It skips the descent; anywhere else it is ignored.
    @EventHandler
    public void onStopSpectating(PlayerStopSpectatingEntityEvent e) {
        Sequence s = sequences.get(e.getPlayer().getUniqueId());
        // Our own releases of the camera fire this too; only a real sneak should be treated as "skip".
        if (s == null || s.releasingCamera) return;
        e.setCancelled(true);
        s.skipDescent();
    }

    // In spectator mode a left-click on an entity tries to "spectate" it. The click pad turns that into "Select".
    @EventHandler
    public void onStartSpectating(PlayerStartSpectatingEntityEvent e) {
        Sequence s = sequences.get(e.getPlayer().getUniqueId());
        if (s == null || s.isCamera(e.getNewSpectatorTarget())) return;
        e.setCancelled(true);
        s.clicked(e.getNewSpectatorTarget());
    }

    // W / S / Space. The client sends key presses even while its view is locked to the camera.
    @EventHandler
    public void onInput(PlayerInputEvent e) {
        Sequence s = sequences.get(e.getPlayer().getUniqueId());
        if (s != null) s.input(e.getInput());
    }

    // Spare click signals, in case the client sends a swing/use while on the menu.
    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        Sequence s = sequences.get(e.getPlayer().getUniqueId());
        if (s != null) s.select();
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Sequence s = sequences.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        e.setCancelled(true);
        s.select();
    }

    // The spectator hotbar can teleport you to other players; not while the menu is up.
    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE && sequences.containsKey(e.getPlayer().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command c, String label, String[] args) {
        if (c.getName().equalsIgnoreCase("play")) {
            Sequence s = sender instanceof Player pl ? sequences.get(pl.getUniqueId()) : null;
            if (s == null || !s.press("play")) sender.sendMessage("Nothing to start right now.");
            return true;
        }
        if (!introEnabled) {
            sender.sendMessage("The intro is turned off (intro.enabled in plugins/HelixSpawn/config.yml).");
            return true;
        }
        Player target = args.length > 0 ? Bukkit.getPlayerExact(args[0]) : (sender instanceof Player pl ? pl : null);
        if (target == null) {
            sender.sendMessage("Usage: /intro [player]");
            return true;
        }
        play(target);
        return true;
    }

    private void play(Player p) {
        if (sequences.containsKey(p.getUniqueId())) return;
        Location sp = spawn();
        if (sp == null) return;
        new Sequence(p, sp).runTaskTimer(this, 0L, 1L);
    }

    // ================================================================= helpers
    private static double sine(double u) { return 0.5 * (1 - Math.cos(Math.PI * u)); }

    private static double smoother(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * u * (u * (6 * u - 15) + 10);
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    private static float pitchTo(double dy, double horizontal) { return (float) -Math.toDegrees(Math.atan2(dy, horizontal)); }

    private static Transformation scaled(double sx, double sy) {
        return new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f((float) sx, (float) sy, 1f), new AxisAngle4f());
    }

    private static ItemStack modelItem(String model) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey(PACK_NAMESPACE, model));
        it.setItemMeta(meta);
        return it;
    }

    // ---- The player's model hovers, with lights circling it along tilted orbits.
    private static final double FLOAT_BASE = 0.30, BOB = 0.09;
    private static final int ORBITS = 3;

    private enum Phase { DESCENT, PAN, MENU, DOLLY, HOLD, RELEASE }

    /** One image on the menu wall. */
    private static final class Panel {
        final PanelDef def;
        ItemDisplay display;

        Panel(PanelDef def) { this.def = def; }
    }

    // ================================================================= the per-player show
    private final class Sequence extends BukkitRunnable {
        private final Player p;
        private final Location spawn;
        private final GameMode previous;
        private final ArmorStand cam;

        private Mannequin mannequin;
        private int auraTick = 0;
        private TextDisplay overlay;

        // world menu
        private boolean worldMenu = false;
        private final List<Panel> panels = new ArrayList<>();
        private final List<Panel> choices = new ArrayList<>();
        private Interaction clickPad;
        private int selected = 0;
        private int hintTicks = 0;
        private boolean lastForward, lastBackward, lastJump;

        // menu camera spring: current offsets from the menu pose (blocks), and their velocities
        private double offX, offY, offZ;
        private double velX, velY, velZ;
        // where the camera was when Play was pressed, so the swing back starts without a jump
        private double fromX = MENU_X, fromY = MENU_Y, fromZ = MENU_Z;
        private float fromYaw = MENU_YAW, fromPitch = MENU_PITCH;

        private Phase phase = Phase.DESCENT;
        private long phaseStart = System.nanoTime();
        private boolean done = false;
        private boolean attached = false;   // the player's view is locked to the camera (set a few ticks after creation)
        private boolean launched = false;
        private boolean hinted = false;
        private long lastPress = 0;
        volatile boolean releasingCamera = false;

        // Last camera pose, used to place the white overlay in front of the lens.
        private double cx = SPAWN_X, cy = SPAWN_Y + EYE, cz = SPAWN_Z;
        private float cyaw = SPAWN_YAW, cpitch = END_PITCH;

        Sequence(Player p, Location spawn) {
            this.p = p;
            this.spawn = spawn;
            this.previous = p.getGameMode() == GameMode.SPECTATOR ? Bukkit.getDefaultGameMode() : p.getGameMode();
            Location start = new Location(spawn.getWorld(), AXIS_X, APPROACH_HIGH_Y, APPROACH_Z, SPAWN_YAW, 0f);
            this.cam = spawn.getWorld().spawn(start, ArmorStand.class, a -> {
                a.setInvisible(true);
                a.setMarker(true);
                a.setGravity(false);
                a.setInvulnerable(true);
                a.setPersistent(false);
            });
            sequences.put(p.getUniqueId(), this);
            p.setGameMode(GameMode.SPECTATOR);
            // A client only learns about an entity within roughly 64 blocks of it, and the camera starts ~70 blocks
            // from the spawn. So first move the player to the start (the stand is then in range, and the chunks
            // there begin streaming), and only attach a few ticks later, once the client has the entity.
            p.teleport(start);
            Bukkit.getScheduler().runTaskLater(HelixSpawn.this, this::attach, ATTACH_DELAY_TICKS);
        }

        /** Lock the player's view to the camera and start the animation clock. */
        private void attach() {
            if (done || !p.isOnline()) return;
            p.setSpectatorTarget(cam);
            attached = true;
            phaseStart = System.nanoTime();
        }

        boolean isCamera(Entity e) { return e != null && e.getUniqueId().equals(cam.getUniqueId()); }

        private double elapsed() { return (System.nanoTime() - phaseStart) / 50_000_000.0; }

        private void enter(Phase next) {
            phase = next;
            phaseStart = System.nanoTime();
        }

        /** Move the camera so its eye sits at (x, eyeY, z). */
        private void pose(double x, double eyeY, double z, float yaw, float pitch) {
            cx = x; cy = eyeY; cz = z; cyaw = yaw; cpitch = pitch;
            // The camera sits at the entity's eye position, so offset by its eye height.
            cam.teleport(new Location(spawn.getWorld(), x, eyeY - cam.getEyeHeight(), z, yaw, pitch));
        }

        /** Detach the player from the cinematic camera without our own skip handler cancelling it. */
        private void releaseCamera() {
            releasingCamera = true;
            try {
                p.setSpectatorTarget(null);
            } finally {
                releasingCamera = false;
            }
        }

        @Override
        public void run() {
            if (done) return;
            if (!p.isOnline()) {
                abort();
                return;
            }
            if (!attached) return;   // waiting for the client to learn about the camera entity
            aura();
            double t = elapsed();
            try {
                switch (phase) {
                    case DESCENT -> descent(t);
                    case PAN -> pan(t);
                    case MENU -> menuTick(t);
                    case DOLLY -> dolly(t);
                    case HOLD -> hold(t);
                    case RELEASE -> release(t);
                }
            } catch (RuntimeException ex) {
                // Never leave a player stuck in the cinematic camera.
                getLogger().severe("Intro failed in phase " + phase + " for " + p.getName() + ": " + ex);
                ex.printStackTrace();
                abort();
            }
        }

        /** Hover and lights around the player's model. Runs every tick while the model exists. */
        private void aura() {
            if (mannequin == null || !mannequin.isValid()) return;
            World w = spawn.getWorld();
            auraTick++;
            double t = auraTick;
            double bob = FLOAT_BASE + BOB * Math.sin(t * 0.075);
            mannequin.teleport(new Location(w, SPAWN_X, SPAWN_Y + bob, SPAWN_Z, 0f, 0f));
            if (t < 12) return;

            // Lights circling the body on tilted orbits, so they sweep diagonally round the player: each orbit is a
            // circle in a plane leaning over by its own angle, turned to its own heading, and run at its own speed.
            double cx = SPAWN_X, cy = SPAWN_Y + bob + 0.95, cz = SPAWN_Z;
            Particle.DustOptions violet = new Particle.DustOptions(Color.fromRGB(190, 130, 255), 0.9f);
            Particle.DustOptions pink = new Particle.DustOptions(Color.fromRGB(255, 150, 220), 0.7f);
            for (int i = 0; i < ORBITS; i++) {
                double tilt = Math.toRadians(35 + 12 * i);                 // how far the orbit leans from flat
                double head = i * (Math.PI * 2 / ORBITS) + t * 0.004;      // which way it leans, drifting slowly
                double speed = (0.07 + 0.015 * i) * (i % 2 == 0 ? 1 : -1);
                double r = 1.05 + 0.10 * i;
                for (int k = 0; k < 4; k++) {                              // the head and a short tail behind it
                    double a = t * speed - k * 0.16 * Math.signum(speed) + i * 2.1;
                    double lx = r * Math.cos(a), ly = r * Math.sin(a);     // a point on the flat circle
                    // lean the circle about the x axis, then turn it about the vertical axis
                    double y1 = ly * Math.sin(tilt), z1 = ly * Math.cos(tilt);
                    double x = lx * Math.cos(head) - z1 * Math.sin(head);
                    double z = lx * Math.sin(head) + z1 * Math.cos(head);
                    if (k == 0) p.spawnParticle(Particle.END_ROD, cx + x, cy + y1, cz + z, 0, 0, 0, 0, 0);
                    p.spawnParticle(Particle.DUST, cx + x, cy + y1, cz + z, 1, 0, 0, 0, 0, k < 2 ? violet : pink);
                }
            }
        }

        /** A burst of light spreading out from the player: the selection changed, or Play was pressed. */
        private void flare(int sparks) {
            double cy = SPAWN_Y + FLOAT_BASE + 0.9;
            for (int i = 0; i < sparks; i++) {
                double a = Math.PI * 2 * i / sparks;
                p.spawnParticle(Particle.END_ROD, SPAWN_X + 0.5 * Math.cos(a), cy, SPAWN_Z + 0.5 * Math.sin(a),
                        0, Math.cos(a), 0.2, Math.sin(a), 0.12);
            }
        }

        /** Distance covered by fraction s (0..1) of the climb, in arbitrary units; its slope is the speed profile. */
        private double climbShape(double s) {
            double ease = s * s * s * s * (2.5 - 3 * s + s * s);   // integral of smoother(s): s^6 - 3 s^5 + 2.5 s^4
            return V_ARC_END * s + (CLIMB_EXIT_SPEED - V_ARC_END) * ease + CLIMB_BOOST * (1 - Math.cos(Math.PI * s)) / Math.PI;
        }

        // ---------------------------------------------------------------- descent
        private void descent(double t) {
            if (!hinted) {
                hinted = true;
                p.sendActionBar(Component.text("Sneak to skip"));
            }
            if (t >= DESCENT_TICKS) {
                startPan();
                return;
            }
            // Always facing north: the camera never turns, only tilts.
            double x, y, z;
            float pitch;
            if (t < APPROACH_TICKS) {
                // Level flight north toward the entrance, then a quarter-circle pull-up into a vertical climb.
                // The distance covered eases in from rest, so it reaches full speed exactly at the end of the arc.
                double s = (LINE_LEN + BEND_LEN) * (1 - Math.cos(t / APPROACH_TICKS * Math.PI / 2));
                x = AXIS_X;
                if (s <= LINE_LEN) {
                    // Dive from the high start down to doorway height by LEVEL_Z, flat at both ends of the dive.
                    double diveLen = APPROACH_Z - LEVEL_Z;
                    double u = Math.min(1.0, s / diveLen);
                    z = APPROACH_Z - s;
                    y = APPROACH_Y + (APPROACH_HIGH_Y - APPROACH_Y) * (1 - smoother(u));
                    double slope = (APPROACH_HIGH_Y - APPROACH_Y) * 30 * u * u * (1 - u) * (1 - u) / diveLen;
                    pitch = (float) (Math.toDegrees(Math.atan(slope)) * DIVE_PITCH_FACTOR);
                } else {
                    double th = (s - LINE_LEN) / BEND_R;              // 0 .. pi/2 around the bend
                    z = (AXIS_Z + BEND_R) - BEND_R * Math.sin(th);
                    y = APPROACH_Y + BEND_R * (1 - Math.cos(th));
                    pitch = (float) -Math.toDegrees(th);              // tilts from level to straight up
                }
            } else if (t < APPROACH_TICKS + CLIMB_TICKS) {
                // Climb the open centre, looking straight up. The speed starts at the speed the arc ended with,
                // swells by CLIMB_BOOST in the middle, and falls to CLIMB_EXIT_SPEED. The shape is normalised so the
                // climb lands exactly on EXIT_Y after a whole number of ticks.
                double cs = (t - APPROACH_TICKS) / CLIMB_TICKS;
                x = AXIS_X;
                z = AXIS_Z;
                y = CLIMB_FROM_Y + CLIMB_LEN * climbShape(cs) / climbShape(1.0);
                pitch = -90f;
            } else {
                // Swing out to the spawn on one smooth curve: it leaves the top of the shaft heading straight up at
                // CLIMB_EXIT_SPEED and glides to rest at your eyes, tilting level as it goes (Hermite spline).
                double s = (t - APPROACH_TICKS - CLIMB_TICKS) / SWING_TICKS;
                double h00 = 2 * s * s * s - 3 * s * s + 1, h10 = s * s * s - 2 * s * s + s;
                double h01 = -2 * s * s * s + 3 * s * s;
                double endY = SPAWN_Y + EYE;
                x = h00 * AXIS_X + h01 * SPAWN_X;
                y = h00 * EXIT_Y + h10 * (CLIMB_EXIT_SPEED * SWING_TICKS) + h01 * endY;
                z = h00 * AXIS_Z + h01 * SPAWN_Z;
                pitch = (float) lerp(-90, END_PITCH, smoother(s));
            }
            pose(x, y, z, SPAWN_YAW, pitch);
        }

        void skipDescent() {
            if (attached && phase == Phase.DESCENT) startPan();
        }

        // ---------------------------------------------------------------- pan to the player
        private void startPan() {
            pose(SPAWN_X, SPAWN_Y + EYE, SPAWN_Z, SPAWN_YAW, END_PITCH);
            p.sendActionBar(Component.empty());
            // Faces SOUTH, toward the menu camera (which sits south of the spawn and looks north).
            Location standing = spawn.clone();
            standing.setYaw(0f);
            mannequin = spawn.getWorld().spawn(standing, Mannequin.class, m -> {
                m.setVisibleByDefault(false);
                m.setProfile(ResolvableProfile.resolvableProfile(p.getPlayerProfile()));
                try {
                    m.setDescription(null);
                } catch (RuntimeException ex) {
                    m.setDescription(Component.empty());
                }
                m.setGravity(false);
                m.setInvulnerable(true);
                m.setSilent(true);
                m.setImmovable(true);
                m.setPersistent(false);
            });
            p.showEntity(HelixSpawn.this, mannequin);
            enter(Phase.PAN);
        }

        private void pan(double t) {
            if (t >= PAN_TICKS) {
                pose(MENU_X, MENU_Y, MENU_Z, MENU_YAW, MENU_PITCH);
                enter(Phase.MENU);
                startMenu();
                return;
            }
            double s = smoother(t / PAN_TICKS);
            pose(lerp(SPAWN_X, MENU_X, s), lerp(SPAWN_Y + EYE, MENU_Y, s), lerp(SPAWN_Z, MENU_Z, s),
                    (float) lerp(SPAWN_YAW, MENU_YAW, s), (float) lerp(END_PITCH, MENU_PITCH, s));
        }

        // ---------------------------------------------------------------- menu
        private void startMenu() {
            if (!packLoaded.contains(p.getUniqueId())) {
                p.showDialog(fallbackDialog());
                return;
            }
            worldMenu = true;
            p.showTitle(Title.title(Component.empty(),
                    Component.text("Welcome back, " + p.getName(), NamedTextColor.WHITE),
                    Title.Times.times(Duration.ofMillis(500), Duration.ofMillis(2200), Duration.ofMillis(800))));
            spawnPanels();
        }

        private void spawnPanels() {
            World w = spawn.getWorld();
            int order = 0;
            for (PanelDef def : PANELS) {
                Panel panel = new Panel(def);
                Location at = new Location(w, WALL_CX + def.u(), WALL_CY + def.v(), WALL_CZ);
                panel.display = w.spawn(at, ItemDisplay.class, o -> {
                    o.setVisibleByDefault(false);
                    o.setItemStack(modelItem(def.model()));
                    o.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    o.setBrightness(new Display.Brightness(15, 15));
                    o.setBillboard(Display.Billboard.FIXED);
                    o.setViewRange(2f);
                    o.setPersistent(false);
                    o.setTransformation(scaled(0.001, 0.001));
                });
                p.showEntity(HelixSpawn.this, panel.display);
                panels.add(panel);
                if (def.selectable()) choices.add(panel);

                // Pop each panel in, one after another.
                long delay = 3L + 2L * order++;
                Bukkit.getScheduler().runTaskLater(HelixSpawn.this, () -> {
                    if (panel.display == null || !panel.display.isValid()) return;
                    panel.display.setInterpolationDelay(0);
                    panel.display.setInterpolationDuration(10);
                    panel.display.setTransformation(scaled(def.w(), def.h()));
                }, delay);
            }
            applySelection();

            // One pad dead ahead of the locked camera: any left-click lands on it, and arrives as "spectate this".
            // Generous, because the camera drifts a little: 2 wide x 1.6 tall around the wall centre.
            clickPad = w.spawn(new Location(w, WALL_CX, WALL_CY - 0.8, WALL_CZ), Interaction.class, o -> {
                o.setVisibleByDefault(false);
                o.setInteractionWidth(2.0f);
                o.setInteractionHeight(1.6f);
                o.setPersistent(false);
            });
            p.showEntity(HelixSpawn.this, clickPad);
        }

        private void applySelection() {
            for (int i = 0; i < choices.size(); i++) {
                Panel panel = choices.get(i);
                if (panel.display == null || !panel.display.isValid()) continue;
                panel.display.setItemStack(modelItem(i == selected ? panel.def.hoverModel() : panel.def.model()));
            }
        }

        private void menuTick(double t) {
            if (!worldMenu || launched) return;
            // Re-send the hint every 10 ticks. The action bar only lingers about 3 seconds and then fades, so a slower
            // refresh (or one keyed to a rounded timer) lets it fade out and back in. Cleared when Play is pressed.
            if (hintTicks++ % 10 == 0) p.sendActionBar(Component.text(HINT, NamedTextColor.GRAY));
            if (choices.isEmpty()) return;

            // Ease the camera toward the highlighted button, with a faint idle sway on top. Position only.
            PanelDef sel = choices.get(selected).def;
            double tX = sel.u() * CAM_SHIFT_X + Math.sin(t * 0.045) * SWAY;
            double tY = sel.v() * CAM_SHIFT_Y + Math.cos(t * 0.037) * SWAY;

            velX = velX * SPRING_DAMP + (tX - offX) * SPRING_K;
            velY = velY * SPRING_DAMP + (tY - offY) * SPRING_K;
            velZ = velZ * SPRING_DAMP + (0 - offZ) * SPRING_K;
            offX += velX;
            offY += velY;
            offZ += velZ;

            pose(MENU_X + offX, MENU_Y + offY, MENU_Z + offZ, MENU_YAW, MENU_PITCH);
        }

        /** Key presses from the client: W up, S down, Space select. Only the moment a key goes down counts. */
        void input(Input in) {
            boolean forward = in.isForward(), backward = in.isBackward(), jump = in.isJump();
            boolean up = forward && !lastForward, downKey = backward && !lastBackward, space = jump && !lastJump;
            lastForward = forward;
            lastBackward = backward;
            lastJump = jump;
            if (!worldMenu || phase != Phase.MENU || launched || choices.isEmpty()) return;
            if (up || downKey) {
                selected = Math.floorMod(selected + (up ? -1 : 1), choices.size());
                applySelection();
                // A small kick in the direction of travel plus a tiny push-in; the spring settles it.
                velY += up ? NUDGE_Y : -NUDGE_Y;
                velZ -= NUDGE_PUSH;
                flare(10);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
            } else if (space) {
                select();
            }
        }

        /** A left-click on the pad in front of the camera. */
        void clicked(Entity target) {
            if (clickPad != null && target != null && target.getUniqueId().equals(clickPad.getUniqueId())) select();
        }

        /** Confirm whichever button is highlighted. */
        void select() {
            if (!worldMenu || phase != Phase.MENU || launched || choices.isEmpty()) return;
            press(choices.get(selected).def.id());
        }

        boolean press(String id) {
            if (done || phase != Phase.MENU || launched) return false;
            long now = System.nanoTime();
            if (now - lastPress < 250_000_000L) return true; // debounce: one click can arrive as several events
            lastPress = now;
            switch (id) {
                case "play" -> launch();
                case "discord" -> comingSoon("Discord", DISCORD_URL);
                case "website" -> comingSoon("Website", WEBSITE_URL);
                case "disconnect" -> p.kick(Component.text("You left HelixMC. See you soon!"));
                default -> { return false; }
            }
            return true;
        }

        private void comingSoon(String name, String url) {
            if (url.isEmpty()) {
                p.sendActionBar(Component.text(name + " is coming soon", NamedTextColor.GRAY));
            } else {
                p.sendMessage(Component.text(name + ": " + url, NamedTextColor.LIGHT_PURPLE).clickEvent(ClickEvent.openUrl(url)));
            }
        }

        /** Plain vanilla dialog for players who declined (or failed to load) the resource pack. */
        private Dialog fallbackDialog() {
            ClickCallback.Options many = ClickCallback.Options.builder()
                    .uses(ClickCallback.UNLIMITED_USES).lifetime(Duration.ofMinutes(30)).build();
            List<ActionButton> buttons = new ArrayList<>();
            for (String[] b : new String[][]{{"play", "Play"}, {"discord", "Discord"}, {"website", "Website"}, {"disconnect", "Disconnect"}}) {
                String id = b[0];
                buttons.add(ActionButton.builder(Component.text(b[1], NamedTextColor.WHITE, TextDecoration.BOLD))
                        .width(200)
                        .action(DialogAction.customClick((view, audience) ->
                                Bukkit.getScheduler().runTask(HelixSpawn.this, () -> press(id)), many))
                        .build());
            }
            return Dialog.create(f -> f.empty()
                    .base(DialogBase.builder(Component.text("HELIXMC", NamedTextColor.WHITE, TextDecoration.BOLD))
                            .canCloseWithEscape(false)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.NONE)
                            .body(List.of(DialogBody.plainMessage(
                                    Component.text("Welcome back, " + p.getName(), NamedTextColor.GRAY), 200)))
                            .build())
                    .type(DialogType.multiAction(buttons).columns(1).build()));
        }

        private void launch() {
            launched = true;
            fromX = cx; fromY = cy; fromZ = cz; fromYaw = cyaw; fromPitch = cpitch;
            p.closeDialog();
            p.clearTitle();
            p.sendActionBar(Component.empty());
            dismissPanels(true);
            flare(28);
            // Straight to the portal: the run starts from the menu camera's own position (it already faces north).
            overlay = spawnOverlay();
            enter(Phase.DOLLY);
        }

        private void dismissPanels(boolean animate) {
            List<Panel> old = new ArrayList<>(panels);
            panels.clear();
            choices.clear();
            if (clickPad != null) clickPad.remove();
            clickPad = null;
            for (Panel panel : old) {
                if (animate && panel.display != null && panel.display.isValid()) {
                    panel.display.setInterpolationDelay(0);
                    panel.display.setInterpolationDuration(6);
                    panel.display.setTransformation(scaled(0.001, 0.001));
                }
            }
            Runnable remove = () -> {
                for (Panel panel : old) {
                    if (panel.display != null) panel.display.remove();
                }
            };
            if (animate) Bukkit.getScheduler().runTaskLater(HelixSpawn.this, remove, 8L);
            else remove.run();
        }

        // ---------------------------------------------------------------- run through the arch
        private void dolly(double t) {
            if (t >= DOLLY_TICKS) {
                setAlpha(255);
                finishCamera();
                enter(Phase.HOLD);
                return;
            }
            double u = t / DOLLY_TICKS;
            double e = sine(u);
            double x = lerp(fromX, DOLLY_END_X, e);
            double y = lerp(fromY, DOLLY_END_Y, e);
            double z = lerp(fromZ, DOLLY_END_Z, e);
            // Keep the arch opening centred as we approach. Past ARCH_LOOK_MIN blocks out, hold the aim: the arch
            // is no longer "ahead" once we are inside it. Heading is fixed due north; only the pitch changes.
            float aim = pitchTo(ARCH_Y - y, Math.max(ARCH_LOOK_MIN, z - ARCH_FRONT_Z));
            // Ease the aim in over the first 12 ticks so the view doesn't snap from the menu's level pitch.
            float pitch = (float) lerp(fromPitch, aim, smoother(t / 12.0));
            pose(x, y, z, SPAWN_YAW, pitch);
            // The player's model stays where it stood; drop it once the camera has flown past.
            if (mannequin != null && z < SPAWN_Z - 4) {
                mannequin.remove();
                mannequin = null;
            }
            followCamera();
            double bloomStart = uAtZ(BLOOM_START_Z), bloomFull = uAtZ(BLOOM_FULL_Z);
            setAlpha((int) Math.round(255 * smoother((u - bloomStart) / (bloomFull - bloomStart))));
        }

        /** How far along the run (0..1) the camera is when it reaches z, given the ease-in/out of dolly(). */
        private double uAtZ(double z) {
            double s = (fromZ - z) / (fromZ - DOLLY_END_Z);       // share of the distance covered
            s = Math.max(0, Math.min(1, s));
            return Math.acos(1 - 2 * s) / Math.PI;                // inverse of sine(u) = 0.5 * (1 - cos(pi u))
        }

        // ---------------------------------------------------------------- white flash, then hand control back
        private void hold(double t) {
            followPlayer();
            if (t >= HOLD_TICKS) enter(Phase.RELEASE);
        }

        private void release(double t) {
            if (t >= RELEASE_TICKS) {
                finish();
                return;
            }
            followPlayer();
            setAlpha((int) Math.round(255 * (1 - smoother(t / RELEASE_TICKS))));
        }

        /** Switch from the cinematic camera to normal play, hidden under the white screen. */
        private void finishCamera() {
            releaseCamera();
            p.setGameMode(previous);
            p.teleport(new Location(spawn.getWorld(), SPAWN_X, SPAWN_Y, SPAWN_Z, SPAWN_YAW, END_PITCH));
            cam.remove();
        }

        // ---------------------------------------------------------------- white overlay
        // A huge white text-display background held half a block in front of the lens.
        private TextDisplay spawnOverlay() {
            Location at = overlayLocation(cx, cy, cz, cyaw, cpitch);
            TextDisplay d = spawn.getWorld().spawn(at, TextDisplay.class, o -> {
                o.setVisibleByDefault(false);
                o.text(Component.text(" "));
                o.setBillboard(Display.Billboard.CENTER);
                o.setDefaultBackground(false);
                o.setBackgroundColor(Color.fromARGB(0, 255, 255, 255));
                o.setBrightness(new Display.Brightness(15, 15));
                o.setShadowed(false);
                o.setSeeThrough(false);
                o.setViewRange(2f);
                o.setTeleportDuration(2);
                o.setPersistent(false);
                o.setTransformation(new Transformation(
                        new Vector3f(0f, -4f, 0f), new AxisAngle4f(),
                        new Vector3f(60f, 30f, 1f), new AxisAngle4f()));
            });
            p.showEntity(HelixSpawn.this, d);
            return d;
        }

        private Location overlayLocation(double x, double y, double z, float yaw, float pitch) {
            double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
            double d = 0.5;
            return new Location(spawn.getWorld(),
                    x - Math.sin(yr) * Math.cos(pr) * d,
                    y - Math.sin(pr) * d,
                    z + Math.cos(yr) * Math.cos(pr) * d);
        }

        private void followCamera() {
            if (overlay != null) overlay.teleport(overlayLocation(cx, cy, cz, cyaw, cpitch));
        }

        private void followPlayer() {
            if (overlay == null) return;
            Location eye = p.getEyeLocation();
            overlay.teleport(overlayLocation(eye.getX(), eye.getY(), eye.getZ(), eye.getYaw(), eye.getPitch()));
        }

        private void setAlpha(int a) {
            if (overlay != null) overlay.setBackgroundColor(Color.fromARGB(Math.max(0, Math.min(255, a)), 255, 255, 255));
        }

        // ---------------------------------------------------------------- end states
        private void removeEntities() {
            dismissPanels(false);
            if (overlay != null) overlay.remove();
            if (mannequin != null) mannequin.remove();
            if (cam.isValid()) cam.remove();
        }

        private void finish() {
            if (done) return;
            done = true;
            cancel();
            sequences.remove(p.getUniqueId());
            removeEntities();
        }

        /** Disconnects, shutdowns and errors: put the player somewhere sane and clean up. */
        void abort() {
            if (done) return;
            done = true;
            cancel();
            sequences.remove(p.getUniqueId());
            if (p.isOnline()) {
                p.closeDialog();
                p.clearTitle();
                releaseCamera();
                p.setGameMode(previous);
                p.teleport(new Location(spawn.getWorld(), SPAWN_X, SPAWN_Y, SPAWN_Z, SPAWN_YAW, END_PITCH));
                p.sendActionBar(Component.empty());
            }
            removeEntities();
        }
    }
}
