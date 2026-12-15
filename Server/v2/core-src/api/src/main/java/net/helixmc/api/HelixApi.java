package net.helixmc.api;

import net.helixmc.api.service.ClanService;
import net.helixmc.api.service.CoreService;
import net.helixmc.api.service.ShardItems;
import net.helixmc.api.service.TerritoryService;
import org.bukkit.Bukkit;

/**
 * Looks up the core's services through Bukkit's ServicesManager. Other modules should depend on the
 * HelixCore plugin (plugin.yml {@code depend: [HelixCore]}) so these are registered before they enable.
 */
public final class HelixApi {
    private HelixApi() {}

    public static ClanService clans() { return service(ClanService.class); }
    public static CoreService cores() { return service(CoreService.class); }
    public static TerritoryService territory() { return service(TerritoryService.class); }
    public static ShardItems shards() { return service(ShardItems.class); }

    private static <T> T service(Class<T> type) {
        T s = Bukkit.getServicesManager().load(type);
        if (s == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered: is HelixCore enabled?");
        }
        return s;
    }
}
