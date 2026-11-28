package com.thecoberto.utilities;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

/**
 * When a protection plugin (WorldGuard, GriefPrevention...) cancels a block placement, the
 * block should stay in the player's inventory. Sometimes it doesn't, mostly for Bedrock players
 * through Geyser: the item can vanish on the server too, and not always right away (a shulker
 * box with its contents was lost at spawn a few ticks after a refused placement).
 *
 * So for each refused placement this counts how many of that item the player has, then checks
 * again 1, 5 and 20 ticks later and gives back whatever went missing. Anything the player does
 * that could legitimately move the item away (dropping something, opening a container, placing
 * a block successfully, crafting, dying, leaving) stops the checks, so nothing is ever duplicated.
 */
final class PlaceRefund implements Listener {
	private static final long[] CHECKS = {1, 5, 20};

	private final Plugin plugin;
	private final Map<UUID, ItemStack> before = new HashMap<>();
	/** Bumped whenever the player might move items away on purpose; pending checks then stop. */
	private final Map<UUID, Integer> generation = new HashMap<>();

	PlaceRefund(Plugin plugin) {
		this.plugin = plugin;
		Bukkit.getPluginManager().registerEvents(this, plugin);
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void remember(BlockPlaceEvent event) {
		before.put(event.getPlayer().getUniqueId(), event.getItemInHand().clone());
	}

	@EventHandler(priority = EventPriority.MONITOR)
	public void refund(BlockPlaceEvent event) {
		Player player = event.getPlayer();
		ItemStack had = before.remove(player.getUniqueId());
		if (!event.isCancelled()) {
			bump(player);
			return;
		}
		if (had == null || had.isEmpty() || player.getGameMode() == GameMode.CREATIVE) return;
		EquipmentSlot hand = event.getHand();
		// The hand slot may already be shrunk at this point (Paper restores it after the event),
		// so count it as it was before the placement.
		int expected = count(player, had) - count(player.getInventory().getItem(hand), had) + had.getAmount();
		int gen = generation.getOrDefault(player.getUniqueId(), 0);
		for (long delay : CHECKS) {
			Bukkit.getScheduler().runTaskLater(plugin, () -> check(player, hand, had, expected, gen), delay);
		}
	}

	private void check(Player player, EquipmentSlot hand, ItemStack had, int expected, int gen) {
		if (!player.isOnline() || generation.getOrDefault(player.getUniqueId(), 0) != gen) return;
		int missing = expected - count(player, had);
		if (missing > 0) {
			ItemStack back = had.clone();
			back.setAmount(missing);
			PlayerInventory inventory = player.getInventory();
			ItemStack inHand = inventory.getItem(hand);
			if (inHand == null || inHand.isEmpty()) {
				inventory.setItem(hand, back);
			} else {
				inventory.addItem(back).values()
					.forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
			}
			plugin.getLogger().info("Gave back " + missing + " " + had.getType().getKey().getKey() + " to "
				+ player.getName() + ": a protected area refused the placement and the item went missing.");
		}
		player.updateInventory();
	}

	/** How many items similar to {@code like} the player has, in the inventory and on the cursor. */
	private static int count(Player player, ItemStack like) {
		int total = count(player.getItemOnCursor(), like);
		for (ItemStack stack : player.getInventory().getContents()) total += count(stack, like);
		return total;
	}

	private static int count(ItemStack stack, ItemStack like) {
		return stack != null && stack.isSimilar(like) ? stack.getAmount() : 0;
	}

	private void bump(Player player) {
		generation.merge(player.getUniqueId(), 1, Integer::sum);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void dropped(PlayerDropItemEvent event) {
		bump(event.getPlayer());
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void opened(InventoryOpenEvent event) {
		if (event.getPlayer() instanceof Player player) bump(player);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void crafted(CraftItemEvent event) {
		if (event.getWhoClicked() instanceof Player player) bump(player);
	}

	@EventHandler(priority = EventPriority.MONITOR)
	public void died(PlayerDeathEvent event) {
		bump(event.getEntity());
	}

	@EventHandler(priority = EventPriority.MONITOR)
	public void quit(PlayerQuitEvent event) {
		UUID id = event.getPlayer().getUniqueId();
		before.remove(id);
		generation.remove(id);
	}
}
