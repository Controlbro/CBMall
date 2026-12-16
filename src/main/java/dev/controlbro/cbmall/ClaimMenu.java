package dev.controlbro.cbmall;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class ClaimMenu implements Listener {
    private static final int SIZE = 54;
    private static final int PAGE_SIZE = 45;
    private static final int PREVIOUS = 45;
    private static final int CLAIM_PAGE = 48;
    private static final int INFO = 49;
    private static final int CLAIM_ALL = 50;
    private static final int NEXT = 53;

    private final CBMallPlugin plugin;

    ClaimMenu(CBMallPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player, int page) {
        List<ItemStack> items = plugin.plots().recovery(player.getUniqueId());
        if (items.isEmpty()) {
            plugin.send(player, "&7You have no unclaimed items.");
            return;
        }
        Holder holder = new Holder(player.getUniqueId(), page);
        holder.inventory = plugin.getServer().createInventory(
                holder, SIZE, plugin.text("&8Unclaimed shop items"));
        render(holder, items);
        player.openInventory(holder.inventory);
    }

    public void claimAll(Player player) {
        List<ItemStack> items = plugin.plots().recovery(player.getUniqueId());
        if (items.isEmpty()) {
            plugin.send(player, "&7You have no unclaimed items.");
            return;
        }
        report(player, claim(player, items, 0, items.size()), true);
    }

    public void remind(Player player) {
        int count = count(player.getUniqueId());
        if (count == 0)
            return;
        Component button = plugin.text("&6&l[Claim]")
                .clickEvent(ClickEvent.runCommand("/mallclaim"))
                .hoverEvent(HoverEvent.showText(plugin.text("&7Open the claim menu")));
        player.sendMessage(plugin.text(plugin.prefix() + "&eYou have &6" + count + " &eunclaimed "
                + plural(count, "item") + " from your old shop. ").append(button));
    }

    private int count(UUID player) {
        return plugin.plots().recovery(player).stream().mapToInt(ItemStack::getAmount).sum();
    }

    private void render(Holder holder, List<ItemStack> items) {
        int pages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        holder.page = Math.clamp(holder.page, 0, pages - 1);
        Inventory inv = holder.inventory;
        inv.clear();

        int start = holder.page * PAGE_SIZE;
        for (int slot = 0; slot < PAGE_SIZE && start + slot < items.size(); slot++)
            inv.setItem(slot, preview(items.get(start + slot)));

        ItemStack filler = button(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int slot = PAGE_SIZE; slot < SIZE; slot++)
            inv.setItem(slot, filler);

        if (holder.page > 0)
            inv.setItem(PREVIOUS, button(Material.ARROW, "&ePrevious page"));
        if (holder.page < pages - 1)
            inv.setItem(NEXT, button(Material.ARROW, "&eNext page"));
        inv.setItem(CLAIM_PAGE, button(Material.CHEST, "&aClaim this page",
                "&7Moves everything shown here", "&7into your inventory."));
        inv.setItem(CLAIM_ALL, button(Material.ENDER_CHEST, "&aClaim everything",
                "&7Takes as much as your", "&7inventory can hold."));
        int count = count(holder.owner);
        inv.setItem(INFO, button(Material.BOOK, "&6" + count + " " + plural(count, "item") + " waiting",
                "&7Page " + (holder.page + 1) + " of " + pages, "",
                "&eShift-click &7an item to claim it."));
    }

    private ItemStack preview(ItemStack stored) {
        ItemStack item = stored.clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return item;
        List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.empty());
        lore.add(plugin.itemText("&eShift-click to claim"));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(plugin.itemText(name));
        if (lore.length > 0) {
            List<Component> lines = new ArrayList<>();
            for (String line : lore)
                lines.add(plugin.itemText(line));
            meta.lore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    private Result claim(Player player, List<ItemStack> items, int from, int to) {
        int moved = 0;
        boolean full = false;
        for (int i = from; i < to; i++) {
            ItemStack stored = items.get(i);
            int amount = stored.getAmount();
            Map<Integer, ItemStack> left = player.getInventory().addItem(stored.clone());
            int remaining = left.values().stream().mapToInt(ItemStack::getAmount).sum();
            moved += amount - remaining;
            stored.setAmount(remaining);
            if (remaining > 0) {
                full = true;
                break;
            }
        }
        items.removeIf(item -> item.getAmount() <= 0 || item.getType().isAir());
        if (moved > 0) {
            plugin.plots().save();
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1f);
        }
        return new Result(moved, full, items.isEmpty());
    }

    private void report(Player player, Result result, boolean always) {
        if (result.done())
            plugin.send(player, "&aYou've collected all of your items.");
        else if (result.moved() == 0)
            plugin.send(player, "&cYour inventory is full.");
        else if (result.full())
            plugin.send(player, "&eClaimed " + result.moved() + " " + plural(result.moved(), "item")
                    + ". Make some room to take the rest.");
        else if (always)
            plugin.send(player, "&aClaimed " + result.moved() + " " + plural(result.moved(), "item") + ".");
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder holder))
            return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player) || !holder.owner.equals(player.getUniqueId()))
            return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= SIZE)
            return;

        List<ItemStack> items = plugin.plots().recovery(player.getUniqueId());
        int start = holder.page * PAGE_SIZE;
        Result result;
        switch (slot) {
            case PREVIOUS -> {
                if (holder.page > 0) {
                    holder.page--;
                    render(holder, items);
                }
                return;
            }
            case NEXT -> {
                if (start + PAGE_SIZE < items.size()) {
                    holder.page++;
                    render(holder, items);
                }
                return;
            }
            case CLAIM_PAGE -> result = claim(player, items, start, Math.min(items.size(), start + PAGE_SIZE));
            case CLAIM_ALL -> result = claim(player, items, 0, items.size());
            default -> {
                if (slot >= PAGE_SIZE || !e.isShiftClick() || start + slot >= items.size())
                    return;
                result = claim(player, items, start + slot, start + slot + 1);
            }
        }

        boolean bulk = slot == CLAIM_PAGE || slot == CLAIM_ALL;
        report(player, result, bulk);
        if (result.done())
            plugin.getServer().getScheduler().runTask(plugin, () -> player.closeInventory());
        else
            render(holder, items);
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder
                && e.getRawSlots().stream().anyMatch(slot -> slot < SIZE))
            e.setCancelled(true);
    }

    private static String plural(int count, String word) {
        return count == 1 ? word : word + "s";
    }

    private record Result(int moved, boolean full, boolean done) {}

    static final class Holder implements InventoryHolder {
        final UUID owner;
        int page;
        Inventory inventory;

        Holder(UUID owner, int page) {
            this.owner = owner;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
