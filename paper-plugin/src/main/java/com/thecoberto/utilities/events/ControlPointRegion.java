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
 * The control point's temporary WorldGuard region: nobody can break or place blocks there (staff
 * with WorldGuard bypass still can). Only touched when WorldGuard is installed.
 */
final class ControlPointRegion {
	private ControlPointRegion() {
	}

	static void create(Location center, int radius) {
		RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(center.getWorld()));
		if (rm == null) return;
		int x = center.getBlockX(), y = center.getBlockY(), z = center.getBlockZ();
		ProtectedCuboidRegion region = new ProtectedCuboidRegion(ControlPoint.REGION,
				BlockVector3.at(x - radius, y - 3, z - radius), BlockVector3.at(x + radius, y + 6, z + radius));
		region.setPriority(20);
		region.setFlag(Flags.BLOCK_BREAK, StateFlag.State.DENY);
		region.setFlag(Flags.BLOCK_PLACE, StateFlag.State.DENY);
		region.setFlag(Flags.TNT, StateFlag.State.DENY);
		region.setFlag(Flags.OTHER_EXPLOSION, StateFlag.State.DENY);
		region.setFlag(Flags.CREEPER_EXPLOSION, StateFlag.State.DENY);
		region.setFlag(Flags.FIRE_SPREAD, StateFlag.State.DENY);
		region.setFlag(Flags.LAVA_FLOW, StateFlag.State.DENY);
		region.setFlag(Flags.WATER_FLOW, StateFlag.State.DENY);
		rm.addRegion(region);
	}

	static void remove(World world) {
		RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
		if (rm != null && rm.hasRegion(ControlPoint.REGION)) rm.removeRegion(ControlPoint.REGION);
	}
}
