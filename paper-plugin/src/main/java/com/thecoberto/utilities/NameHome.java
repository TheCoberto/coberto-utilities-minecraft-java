package com.thecoberto.utilities;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /namehome: save a home where you stand, under a name you type. The Home menu's "Set Home Here"
 * button runs it. Bedrock players get a form with a text box; Java players type the name in chat
 * (the message isn't shown to anyone). Then it runs Essentials' /sethome <name> as the player, so
 * the home limit (5, VIP 20) and every Essentials rule still apply.
 */
final class NameHome implements CommandExecutor, Listener {
	private static final long WAIT_MS = 60_000;

	private final JavaPlugin plugin;
	private final boolean floodgate;
	/** Java players we're waiting on, and until when. */
	private final Map<UUID, Long> waiting = new ConcurrentHashMap<>();

	NameHome(JavaPlugin plugin) {
		this.plugin = plugin;
		this.floodgate = Bukkit.getPluginManager().isPluginEnabled("floodgate");
		Bukkit.getPluginManager().registerEvents(this, plugin);
		plugin.getCommand("namehome").setExecutor(this);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage("Only players can save a home.");
			return true;
		}
		if (args.length > 0) {
			save(player, String.join("_", args));
			return true;
		}
		if (floodgate && FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId())) {
			UUID id = player.getUniqueId();
			CustomForm form = CustomForm.builder()
					.title("Set Home Here")
					.label("Give this spot a name, like base, farm or mine.")
					.input("Home name", "base")
					.validResultHandler(response -> {
						String name = response.asInput(); // the first input (labels are skipped)
						Bukkit.getScheduler().runTask(plugin, () -> {
							Player online = Bukkit.getPlayer(id);
							if (online != null && name != null) save(online, name);
						});
					})
					.build();
			FloodgateApi.getInstance().sendForm(id, form);
			return true;
		}
		waiting.put(player.getUniqueId(), System.currentTimeMillis() + WAIT_MS);
		player.sendMessage(Component.text("Type a name for this home in chat, like ", NamedTextColor.GOLD)
				.append(Component.text("base", NamedTextColor.WHITE))
				.append(Component.text(" (or ", NamedTextColor.GOLD))
				.append(Component.text("cancel", NamedTextColor.WHITE))
				.append(Component.text("). Nobody else sees it.", NamedTextColor.GOLD)));
		return true;
	}

	/** The next chat message of a player we're waiting on is the name, and isn't sent to chat. */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onChat(AsyncChatEvent event) {
		Player player = event.getPlayer();
		Long until = waiting.remove(player.getUniqueId());
		if (until == null || until < System.currentTimeMillis()) return;
		event.setCancelled(true);
		String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
		Bukkit.getScheduler().runTask(plugin, () -> {
			if (text.equalsIgnoreCase("cancel")) {
				player.sendMessage(Component.text("No home saved.", NamedTextColor.GRAY));
				return;
			}
			save(player, text);
		});
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		waiting.remove(event.getPlayer().getUniqueId());
	}

	/** Main thread. Cleans the name up and runs /sethome as the player. */
	private void save(Player player, String raw) {
		String name = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replaceAll("[^a-z0-9_-]", "");
		if (name.length() > 16) name = name.substring(0, 16);
		if (name.isEmpty()) {
			player.sendMessage(Component.text("Use letters and numbers for the name. No home saved.", NamedTextColor.RED));
			return;
		}
		player.performCommand("sethome " + name);
	}
}
