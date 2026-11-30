package com.thecoberto.utilities.events;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/**
 * Whether a player is a Fighter (PvP on in PvPManager), through PlaceholderAPI's
 * %pvpmanager_pvp_status% (a check mark when PvP is on). Peaceful players and newbies can't be hit,
 * so they don't count for PvP events like the Control Point. If PlaceholderAPI isn't there,
 * everyone counts.
 */
final class Pvp {
	private static Method setPlaceholders;
	private static boolean looked;

	private Pvp() {
	}

	static boolean isFighter(Player player) {
		if (!looked) {
			looked = true;
			if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
				try {
					Class<?> api = Class.forName("me.clip.placeholderapi.PlaceholderAPI", true,
							Bukkit.getPluginManager().getPlugin("PlaceholderAPI").getClass().getClassLoader());
					setPlaceholders = api.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
				} catch (ReflectiveOperationException | RuntimeException ignored) {
				}
			}
		}
		if (setPlaceholders == null) return true;
		try {
			String status = (String) setPlaceholders.invoke(null, player, "%pvpmanager_pvp_status%");
			return status != null && status.contains("✓");
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true;
		}
	}
}
