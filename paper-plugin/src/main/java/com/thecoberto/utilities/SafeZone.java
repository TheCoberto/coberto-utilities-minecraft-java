package com.thecoberto.utilities;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import org.bukkit.Location;

/**
 * Safe zones are WorldGuard regions where mobs can't spawn (The Oasis, HQs, lounges), the same rule
 * as the server's safe_zone_mobs.sk. Only touched when WorldGuard is installed.
 */
final class SafeZone {
	private SafeZone() {
	}

	static boolean at(Location location) {
		return WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery()
				.queryState(BukkitAdapter.adapt(location), null, Flags.MOB_SPAWNING) == StateFlag.State.DENY;
	}
}
