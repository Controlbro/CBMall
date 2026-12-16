package dev.controlbro.cbmall;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCProtectionRegisterEntityEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import org.bukkit.Location;
import org.bukkit.entity.Player;

final class LwcHook extends JavaModule {
    private final CBMallPlugin plugin;

    private LwcHook(CBMallPlugin plugin) {
        this.plugin = plugin;
    }

    static LwcHook register(CBMallPlugin plugin) {
        LwcHook hook = new LwcHook(plugin);
        LWC.getInstance().getModuleLoader().registerModule(plugin, hook);
        return hook;
    }

    void unregister() {
        LWC.getInstance().getModuleLoader().removeModules(plugin);
    }

    void clear(Plot plot) {
        int removed = 0;
        for (Protection protection : LWC.getInstance().getPhysicalDatabase().loadProtections(
                     plot.world, plot.minX, plot.maxX, plot.minY, plot.maxY, plot.minZ, plot.maxZ)) {
            protection.remove();
            removed++;
        }
        if (removed > 0)
            plugin.getLogger().info("Removed " + removed + " LWC protections from plot " + plot.id);
    }

    @Override
    public void onRegisterProtection(LWCProtectionRegisterEvent e) {
        if (blocked(e.getPlayer(), e.getBlock().getLocation()))
            e.setCancelled(true);
    }

    @Override
    public void onRegisterEntity(LWCProtectionRegisterEntityEvent e) {
        if (blocked(e.getPlayer(), e.getEntity().getLocation()))
            e.setCancelled(true);
    }

    private boolean blocked(Player player, Location location) {
        Plot plot = plugin.plots().at(location);
        if (plot == null || plot.mayBuild(player.getUniqueId(), player.hasPermission("cbmall.admin")))
            return false;
        plugin.send(player, "&cYou can only lock things inside your own shop.");
        return true;
    }
}
