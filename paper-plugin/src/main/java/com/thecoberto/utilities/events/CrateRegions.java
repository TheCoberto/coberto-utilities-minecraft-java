package com.thecoberto.utilities.events;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import org.bukkit.block.Block;

import java.util.Collection;
import java.util.Locale;

/**
 * Keeps Crate Drop crates out of WorldGuard regions (faction HQs, the Market, arenas...) and a
 * buffer around them, except the regions listed as allowed. Only touched when WorldGuard is installed.
 */
final class CrateRegions {
	private CrateRegions() {
	}

	/** True if a region other than __global__ and the allowed ones is within buffer blocks of the block. */
	static boolean blocked(Block spot, int buffer, Collection<String> allowed) {
		RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(spot.getWorld()));
		if (rm == null) return false;
		int x = spot.getX(), z = spot.getZ();
		ProtectedCuboidRegion area = new ProtectedCuboidRegion("__crate_check__",
				BlockVector3.at(x - buffer, spot.getWorld().getMinHeight(), z - buffer),
				BlockVector3.at(x + buffer, spot.getWorld().getMaxHeight() - 1, z + buffer));
		for (ProtectedRegion r : rm.getApplicableRegions(area)) {
			String id = r.getId().toLowerCase(Locale.ROOT);
			if (id.equals(ProtectedRegion.GLOBAL_REGION) || allowed.contains(id)) continue;
			return true;
		}
		return false;
	}
}
