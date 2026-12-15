package net.helixmc.core;

import net.helixmc.core.config.ConfigException;
import net.helixmc.core.config.HelixConfig;
import net.helixmc.core.storage.Storage;
import net.helixmc.core.time.GameTime;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.sql.SQLException;
import java.util.List;
import java.util.logging.Level;

public final class HelixCore extends JavaPlugin {

    private volatile HelixConfig config;
    private volatile GameTime time;
    private Storage storage;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            config = HelixConfig.load(getConfig());
        } catch (ConfigException e) {
            getLogger().severe("config.yml is invalid, disabling HelixCore: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        time = timeFor(config);

        try {
            getDataFolder().mkdirs();
            storage = Storage.open(getDataFolder().toPath().resolve("helix.db"), getLogger());
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Cannot open the database, disabling HelixCore", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        storage.ensureClans(config.clans().list().stream().map(HelixConfig.ClanDef::id).toList());

        var clans = storage.loadClans();
        var members = storage.loadMembers();
        getLogger().info("HelixCore enabled (" + config.clans().list().size() + " clans, "
                + members.size() + " members in the database, season " + config.season().lengthDays()
                + " days from " + time.seasonStart().toLocalDateTime() + ", ends " + time.seasonEnd().toLocalDateTime()
                + " " + time.zone() + "; " + clans.size() + " clan rows)");
    }

    @Override
    public void onDisable() {
        if (storage != null) {
            storage.close(); // waits for queued writes
            storage = null;
        }
    }

    private static GameTime timeFor(HelixConfig c) {
        return new GameTime(c.timezone(), c.season().start(), c.season().lengthDays(),
                c.raids().windowStart(), c.raids().windowEnd());
    }

    /** The current validated settings. Always read through this; do not keep the returned object across reloads. */
    public HelixConfig settings() {
        return config;
    }

    /** Season and raid-window clock, in the configured time zone. Rebuilt on reload. */
    public GameTime time() {
        return time;
    }

    /** The database. Writes are queued off the main thread. */
    public Storage storage() {
        return storage;
    }

    /**
     * Re-reads config.yml. If it is invalid the old settings stay in use.
     *
     * @return null on success, otherwise the reason it was refused
     */
    public String reloadSettings() {
        reloadConfig();
        try {
            HelixConfig fresh = HelixConfig.load(getConfig());
            config = fresh;
            time = timeFor(fresh);
            storage.ensureClans(fresh.clans().list().stream().map(HelixConfig.ClanDef::id).toList());
            return null;
        } catch (ConfigException e) {
            return e.getMessage();
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            String problem = reloadSettings();
            if (problem == null) {
                sender.sendMessage("HelixCore config reloaded.");
                getLogger().info("Config reloaded by " + sender.getName());
            } else {
                sender.sendMessage("Config NOT reloaded, keeping old settings. " + problem);
                getLogger().warning("Config reload refused: " + problem);
            }
            return true;
        }
        sender.sendMessage("Usage: /" + label + " reload");
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        return args.length == 1 ? List.of("reload") : List.of();
    }
}
