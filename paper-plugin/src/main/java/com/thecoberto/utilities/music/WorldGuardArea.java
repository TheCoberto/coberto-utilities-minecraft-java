package com.thecoberto.utilities.music;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import org.bukkit.ChatColor;
import org.bukkit.Location;

/**
 * The name of the WorldGuard area a spot is in: the greeting-title of the highest-priority region
 * there (parents' titles count, so a Market stall reads "Market District"). Only touched when
 * WorldGuard is installed, so the plugin still loads without it.
 */
public final class WorldGuardArea {
	private WorldGuardArea() {
	}

	public static String at(Location location) {
		String title = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery()
				.queryValue(BukkitAdapter.adapt(location), null, Flags.GREET_TITLE);
		if (title == null) return null;
		// A title can have two lines ("Title\nSubtitle"); the first is the name.
		String first = title.split("\\\\n|\n")[0];
		String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', first)).trim();
		return plain.isEmpty() ? null : plain;
	}
}
