package dev.controlbro.cbmall;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class CBMallPlugin extends JavaPlugin {
    private static final long TICKS_PER_MINUTE = 20L * 60L;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private PlotManager plots;
    private ClaimMenu claimMenu;
    private LwcHook lwc;
    private NamespacedKey wandKey;
    private final Map<UUID, Selection> selections = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        wandKey = new NamespacedKey(this, "selection_wand");
        plots = new PlotManager(this);
        claimMenu = new ClaimMenu(this);
        MallCommands commands = new MallCommands(this);
        for (String name : List.of("mall", "malladmin", "mallclaim")) {
            Objects.requireNonNull(getCommand(name)).setExecutor(commands);
            Objects.requireNonNull(getCommand(name)).setTabCompleter(commands);
        }
        getServer().getPluginManager().registerEvents(new MallListener(this), this);
        getServer().getPluginManager().registerEvents(claimMenu, this);
        if (getServer().getPluginManager().isPluginEnabled("LWC")) {
            lwc = LwcHook.register(this);
            getLogger().info("Hooked into LWC.");
        } else {
            getLogger().warning("LWC not found. Chests, doors and other blocks in shops will not be locked.");
        }
        getServer().getScheduler().runTaskTimer(this, this::drawSelections, 10, 10);
        long interval = Math.max(1, getConfig().getLong("inactivity.check-interval-minutes", 60))
                * TICKS_PER_MINUTE;
        getServer().getScheduler().runTaskTimer(this, this::expireInactive, interval, interval);
    }

    @Override
    public void onDisable() {
        if (lwc != null)
            lwc.unregister();
        if (plots != null)
            plots.save();
    }

    public PlotManager plots() {
        return plots;
    }

    public ClaimMenu claimMenu() {
        return claimMenu;
    }

    public void clearLocks(Plot plot) {
        if (lwc != null)
            lwc.clear(plot);
    }

    public Map<UUID, Selection> selections() {
        return selections;
    }

    public NamespacedKey wandKey() {
        return wandKey;
    }

    public String prefix() {
        return getConfig().getString("messages.prefix", "&6[CBMall] &r");
    }

    public Component text(String value) {
        return LEGACY.deserialize(value);
    }

    public Component itemText(String value) {
        return text(value).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public void send(CommandSender to, String message) {
        to.sendMessage(text(prefix() + message));
    }

    public void showPlot(Player player, Plot p) {
        String message;
        if (p.owner == null) {
            message = getConfig()
                    .getString("messages.unclaimed-actionbar",
                            "&6Shop available &8| &fUse &e/mall claim %plot% &fto claim it")
                    .replace("%plot%", String.valueOf(p.id));
        } else {
            String owner = Optional.ofNullable(Bukkit.getOfflinePlayer(p.owner).getName())
                    .orElse("Unknown");
            message = getConfig()
                    .getString("messages.claimed-subtitle", "&7Owner: &f%owner%")
                    .replace("%owner%", owner);
        }
        player.sendActionBar(text(message));
    }

    public void showBorder(Player player, Plot plot) {
        if (plot.getWorld() == null) {
            send(player, "&cPlot world is not loaded.");
            return;
        }
        for (int i = 0; i < 6; i++) {
            getServer().getScheduler().runTaskLater(
                    this, () -> drawPlotBorder(player, plot), i * 10L);
        }
    }

    private void expireInactive() {
        if (!getConfig().getBoolean("inactivity.enabled", true))
            return;
        long cutoff = System.currentTimeMillis()
                - getConfig().getLong("inactivity.days", 30) * 86_400_000L;
        for (Plot p : new ArrayList<>(plots.all()))
            if (p.owner != null && p.lastActive > 0 && p.lastActive < cutoff) {
                getLogger().info("Resetting inactive plot " + p.id);
                UUID owner = p.owner;
                plots.reset(p, getConfig().getBoolean("inactivity.return-items", true));
                Player online = Bukkit.getPlayer(owner);
                if (online != null)
                    claimMenu.remind(online);
            }
    }

    private void drawSelections() {
        for (var entry : selections.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            Selection s = entry.getValue();
            if (p == null || !s.complete())
                continue;
            drawBorder(p, s.first.getWorld(), s.first.getBlockX(), s.first.getBlockY(),
                    s.first.getBlockZ(), s.second.getBlockX(), s.second.getBlockY(),
                    s.second.getBlockZ());
        }
    }

    private void drawPlotBorder(Player player, Plot plot) {
        World world = plot.getWorld();
        if (world == null || !world.equals(player.getWorld()))
            return;
        drawBorder(player, world, plot.minX, plot.minY, plot.minZ, plot.maxX, plot.maxY,
                plot.maxZ);
    }

    private void drawBorder(Player p, World world, int firstX, int firstY, int firstZ, int secondX,
            int secondY, int secondZ) {
        if (!world.equals(p.getWorld()))
            return;
        double minX = Math.min(firstX, secondX), maxX = Math.max(firstX, secondX) + 1,
               minY = Math.min(firstY, secondY), maxY = Math.max(firstY, secondY) + 1,
               minZ = Math.min(firstZ, secondZ), maxZ = Math.max(firstZ, secondZ) + 1;
        for (double t = 0; t <= 1; t += 0.08) {
            particle(p, minX + (maxX - minX) * t, minY, minZ);
            particle(p, minX + (maxX - minX) * t, maxY, minZ);
            particle(p, minX + (maxX - minX) * t, minY, maxZ);
            particle(p, minX + (maxX - minX) * t, maxY, maxZ);
            particle(p, minX, minY + (maxY - minY) * t, minZ);
            particle(p, maxX, minY + (maxY - minY) * t, minZ);
            particle(p, minX, minY + (maxY - minY) * t, maxZ);
            particle(p, maxX, minY + (maxY - minY) * t, maxZ);
            particle(p, minX, minY, minZ + (maxZ - minZ) * t);
            particle(p, maxX, minY, minZ + (maxZ - minZ) * t);
            particle(p, minX, maxY, minZ + (maxZ - minZ) * t);
            particle(p, maxX, maxY, minZ + (maxZ - minZ) * t);
        }
    }

    private void particle(Player p, double x, double y, double z) {
        p.spawnParticle(Particle.END_ROD, x, y, z, 1, 0, 0, 0, 0);
    }
}
