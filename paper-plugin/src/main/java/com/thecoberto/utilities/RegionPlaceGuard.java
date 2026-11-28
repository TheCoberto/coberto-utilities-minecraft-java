package com.thecoberto.utilities;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;

/**
 * Stops a block placement inside a WorldGuard region the player can't build in before it starts,
 * instead of letting it happen and be cancelled. Bedrock players (through Geyser) could lose the
 * block when WorldGuard cancelled the placement, contents and all for a shulker box, and the
 * refund in {@link PlaceRefund} didn't always catch it. Refusing the right-click means the server
 * never takes the item out of the hand in the first place. Using the clicked block (opening a
 * chest at spawn, pressing a button) still works.
 *
 * Only loaded when WorldGuard is installed.
 */
final class RegionPlaceGuard implements Listener {
	private final Plugin plugin;

	RegionPlaceGuard(Plugin plugin) {
		this.plugin = plugin;
		Bukkit.getPluginManager().registerEvents(this, plugin);
	}

	@EventHandler(priority = EventPriority.LOW)
	public void onInteract(PlayerInteractEvent event) {
		if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useItemInHand() == Event.Result.DENY) return;
		ItemStack item = event.getItem();
		Block clicked = event.getClickedBlock();
		if (item == null || clicked == null || !item.getType().isBlock() || item.getType().isAir()) return;
		Player player = event.getPlayer();
		Block target = clicked.isReplaceable() ? clicked : clicked.getRelative(event.getBlockFace());
		if (canBuild(player, target)) return;

		event.setUseItemInHand(Event.Result.DENY);
		Bukkit.getScheduler().runTask(plugin, () -> {
			if (player.isOnline()) player.updateInventory();
		});
	}

	private static boolean canBuild(Player player, Block block) {
		LocalPlayer local = WorldGuardPlugin.inst().wrapPlayer(player);
		WorldGuard wg = WorldGuard.getInstance();
		if (wg.getPlatform().getSessionManager().hasBypass(local, BukkitAdapter.adapt(block.getWorld()))) return true;
		return wg.getPlatform().getRegionContainer().createQuery()
			.testBuild(BukkitAdapter.adapt(block.getLocation()), local, Flags.BLOCK_PLACE);
	}
}
