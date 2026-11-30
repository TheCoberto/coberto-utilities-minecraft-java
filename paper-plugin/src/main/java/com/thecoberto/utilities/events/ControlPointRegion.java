package com.thecoberto.utilities.events;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * A Control Point's permanent WorldGuard region: nobody can break, place, blow up or burn
 * anything there (staff with WorldGuard bypass still can). Only touched when WorldGuard is installed.
 */
final class ControlPointRegion {
	private ControlPointRegion() {
	}

	static void create(String id, Location center, int radius) {
		RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(center.getWorld()));
		if (rm == null) return;
		int x = center.getBlockX(), y = center.getBlockY(), z = center.getBlockZ();
		ProtectedCuboidRegion region = new ProtectedCuboidRegion(id,
				BlockVector3.at(x - radius, y - 14, z - radius), BlockVector3.at(x + radius, y + 10, z + radius));
		region.setPriority(20);
		region.setFlag(Flags.BLOCK_BREAK, StateFlag.State.DENY);
		region.setFlag(Flags.BLOCK_PLACE, StateFlag.State.DENY);
		region.setFlag(Flags.TNT, StateFlag.State.DENY);
		region.setFlag(Flags.OTHER_EXPLOSION, StateFlag.State.DENY);
		region.setFlag(Flags.CREEPER_EXPLOSION, StateFlag.State.DENY);
		region.setFlag(Flags.FIRE_SPREAD, StateFlag.State.DENY);
		region.setFlag(Flags.LAVA_FLOW, StateFlag.State.DENY);
		region.setFlag(Flags.WATER_FLOW, StateFlag.State.DENY);
		region.setFlag(Flags.ENDER_BUILD, StateFlag.State.DENY);
		region.setFlag(Flags.GREET_TITLE, "§6" + id.substring(3).replace('_', ' ').toUpperCase(java.util.Locale.ROOT));
		rm.addRegion(region);
	}

	static void remove(String id, World world) {
		RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
		if (rm != null && rm.hasRegion(id)) rm.removeRegion(id);
	}
}
