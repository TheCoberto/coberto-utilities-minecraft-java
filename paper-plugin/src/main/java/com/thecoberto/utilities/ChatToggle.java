package com.thecoberto.utilities;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * /chattoggle (alias /deafen): hide other players' chat messages from yourself. Only player chat
 * is hidden: your own messages, private messages (/msg), broadcasts, staff and event messages
 * aren't chat events, so they still show. Saved on the player, so it lasts across logins.
 */
final class ChatToggle implements CommandExecutor, Listener {
	private final JavaPlugin plugin;
	private final NamespacedKey key;

	ChatToggle(JavaPlugin plugin) {
		this.plugin = plugin;
		this.key = new NamespacedKey(plugin, "chat_hidden");
		Bukkit.getPluginManager().registerEvents(this, plugin);
		plugin.getCommand("chattoggle").setExecutor(this);
	}

	private boolean hidden(Player player) {
		return player.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage("Only players can turn chat off.");
			return true;
		}
		boolean hide;
		if (args.length > 0 && args[0].equalsIgnoreCase("off")) hide = true;
		else if (args.length > 0 && args[0].equalsIgnoreCase("on")) hide = false;
		else hide = !hidden(player);

		if (hide) {
			player.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
			player.sendMessage(Component.text("Player chat is off for you. ", NamedTextColor.GOLD)
					.append(Component.text("Private messages, announcements and events still show. ", NamedTextColor.GRAY))
					.append(Component.text("/" + label, NamedTextColor.WHITE))
					.append(Component.text(" turns it back on.", NamedTextColor.GRAY)));
		} else {
			player.getPersistentDataContainer().remove(key);
			player.sendMessage(Component.text("Player chat is on again.", NamedTextColor.GREEN));
		}
		return true;
	}

	/** Late, so other plugins have settled who sees the message; we only take people out. */
	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onChat(AsyncChatEvent event) {
		Player sender = event.getPlayer();
		event.viewers().removeIf(viewer -> viewer instanceof Player player
				&& !player.getUniqueId().equals(sender.getUniqueId())
				&& hidden(player));
	}

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		Player player = event.getPlayer();
		if (!hidden(player)) return;
		Bukkit.getScheduler().runTaskLater(plugin, () -> {
			if (player.isOnline()) {
				player.sendMessage(Component.text("Player chat is off for you. ", NamedTextColor.GRAY)
						.append(Component.text("/chattoggle", NamedTextColor.WHITE))
						.append(Component.text(" turns it back on.", NamedTextColor.GRAY)));
			}
		}, 60L);
	}
}
