package com.thecoberto.utilities;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Like {@link RegionPlaceGuard}, for GriefPrevention claims: a block placement in a claim the player
 * isn't trusted in is refused before it starts, so the server never takes the block out of the hand
 * (Bedrock players through Geyser could lose it when GriefPrevention cancelled the placement; the
 * refund in {@link PlaceRefund} stays as a second net). The player gets a clear message above the
 * hotbar: "This land is claimed by Steve. Ask them to /trust you."
 *
 * GriefPrevention's API is used by reflection (Claim.allowBuild returns its refusal message, or null
 * when building is allowed; it already accounts for trust, /ignoreclaims and admin claims), so this
 * plugin builds and loads without it. Only started when GriefPrevention is installed.
 */
public final class ClaimPlaceGuard implements Listener {
	private static final long MESSAGE_EVERY_MS = 2000;

	private final Plugin plugin;
	private final Object dataStore;
	private final Method getClaimAt, allowBuild, getOwnerName, isAdminClaim;
	private final Map<UUID, Long> lastMessage = new HashMap<>();
	private static ClaimPlaceGuard instance;

	/** True if a GriefPrevention claim covers this spot (false if GriefPrevention isn't there). */
	public static boolean claimed(Location at) {
		if (instance == null) return false;
		try {
			return instance.getClaimAt.invoke(instance.dataStore, at, false, null) != null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true; // unsure: treat it as claimed, so nothing lands in someone's base
		}
	}

	/**
	 * Whether any claim comes within {@code buffer} blocks of the spot (sideways, any height). Checks
	 * a grid every 4 blocks, finer than the smallest claim GriefPrevention allows (5 wide).
	 */
	public static boolean claimedNear(Location at, int buffer) {
		if (instance == null) return false;
		for (int dx = -buffer; dx <= buffer; dx += 4) {
			for (int dz = -buffer; dz <= buffer; dz += 4) {
				try {
					if (instance.getClaimAt.invoke(instance.dataStore, at.clone().add(dx, 0, dz), true, null) != null) return true;
				} catch (ReflectiveOperationException | RuntimeException e) {
					return true; // unsure: treat it as claimed
				}
			}
		}
		return false;
	}

	private ClaimPlaceGuard(Plugin plugin, Object dataStore, Method getClaimAt, Method allowBuild,
			Method getOwnerName, Method isAdminClaim) {
		this.plugin = plugin;
		this.dataStore = dataStore;
		this.getClaimAt = getClaimAt;
		this.allowBuild = allowBuild;
		this.getOwnerName = getOwnerName;
		this.isAdminClaim = isAdminClaim;
		instance = this;
		Bukkit.getPluginManager().registerEvents(this, plugin);
	}

	/** Null (and a console note) if GriefPrevention's API isn't what we expect. */
	static ClaimPlaceGuard start(Plugin plugin) {
		Plugin gp = Bukkit.getPluginManager().getPlugin("GriefPrevention");
		if (gp == null || !gp.isEnabled()) return null;
		try {
			ClassLoader loader = gp.getClass().getClassLoader();
			Class<?> gpClass = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention", true, loader);
			Class<?> claimClass = Class.forName("me.ryanhamshire.GriefPrevention.Claim", true, loader);
			Object instance = gpClass.getField("instance").get(null);
			Field dataStoreField = gpClass.getField("dataStore");
			Object dataStore = dataStoreField.get(instance);
			Method getClaimAt = dataStore.getClass().getMethod("getClaimAt", Location.class, boolean.class, claimClass);
			Method allowBuild = claimClass.getMethod("allowBuild", Player.class, Material.class);
			Method getOwnerName = claimClass.getMethod("getOwnerName");
			Method isAdminClaim = claimClass.getMethod("isAdminClaim");
			plugin.getLogger().info("Claim place guard: refusing placements in claims before they start.");
			return new ClaimPlaceGuard(plugin, dataStore, getClaimAt, allowBuild, getOwnerName, isAdminClaim);
		} catch (ReflectiveOperationException | RuntimeException e) {
			plugin.getLogger().warning("Claim place guard is off: GriefPrevention's API changed (" + e + ").");
			return null;
		}
	}

	@EventHandler(priority = EventPriority.LOW)
	public void onInteract(PlayerInteractEvent event) {
		if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useItemInHand() == Event.Result.DENY) return;
		ItemStack item = event.getItem();
		Block clicked = event.getClickedBlock();
		if (item == null || clicked == null || !item.getType().isBlock() || item.getType().isAir()) return;
		Player player = event.getPlayer();
		Block target = clicked.isReplaceable() ? clicked : clicked.getRelative(event.getBlockFace());

		String denial;
		Object claim;
		try {
			claim = getClaimAt.invoke(dataStore, target.getLocation(), false, null);
			if (claim == null) return; // wilderness: GriefPrevention doesn't stop it
			denial = (String) allowBuild.invoke(claim, player, item.getType());
		} catch (ReflectiveOperationException | RuntimeException e) {
			return; // never block a placement because of a problem here
		}
		if (denial == null) return; // trusted, their own claim, or /ignoreclaims

		event.setUseItemInHand(Event.Result.DENY);
		Bukkit.getScheduler().runTask(plugin, () -> {
			if (player.isOnline()) player.updateInventory();
		});
		long now = System.currentTimeMillis();
		Long last = lastMessage.get(player.getUniqueId());
		if (last != null && now - last < MESSAGE_EVERY_MS) return;
		lastMessage.put(player.getUniqueId(), now);
		player.sendActionBar(message(claim));
	}

	private Component message(Object claim) {
		try {
			if ((boolean) isAdminClaim.invoke(claim)) {
				return Component.text("This area is protected. You can't build here.", NamedTextColor.RED);
			}
			String owner = (String) getOwnerName.invoke(claim);
			return Component.text("This land is claimed by ", NamedTextColor.RED)
					.append(Component.text(owner, NamedTextColor.YELLOW))
					.append(Component.text(". Ask them to ", NamedTextColor.RED))
					.append(Component.text("/trust", NamedTextColor.WHITE))
					.append(Component.text(" you.", NamedTextColor.RED));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Component.text("This land is claimed. You can't build here.", NamedTextColor.RED);
		}
	}
}
