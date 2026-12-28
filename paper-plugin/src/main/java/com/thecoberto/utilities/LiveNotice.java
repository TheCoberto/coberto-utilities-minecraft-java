package com.thecoberto.utilities;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.SoundCategory;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * Live Notice: tells everyone online when the Twitch channel goes live, then again every so many
 * minutes until the stream ends. Checks once a minute through decapi.me, which answers in plain
 * text without a Twitch key. Settings are in live-notice.yml; {@link LiveTracker} decides when.
 */
final class LiveNotice implements TabExecutor {
	private static final long CHECK_TICKS = 20L * 60;

	private final JavaPlugin plugin;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private Store store;
	private LiveTracker tracker = new LiveTracker();
	private LiveTracker.Check last;
	private boolean checking;

	LiveNotice(JavaPlugin plugin) {
		this.plugin = plugin;
		load();
		plugin.getCommand("livenotice").setExecutor(this);
		plugin.getCommand("livenotice").setTabCompleter(this);
		Bukkit.getScheduler().runTaskTimer(plugin, this::check, 20L * 15, CHECK_TICKS);
	}

	private void load() {
		store = new Store(plugin, "live-notice.yml");
		var y = store.yaml;
		y.addDefault("enabled", true);
		y.addDefault("channel", "crobuslive");
		y.addDefault("every-minutes", 10);
		y.addDefault("started", "&d&lCrobus just went live on Twitch!&r &7Come hang out:");
		y.addDefault("reminder", "&dCrobus is live on Twitch!&r &7Come hang out:");
		y.addDefault("sound", "minecraft:block.note_block.chime"); // only when the stream starts; "" for none
		y.addDefault("check-url", "https://decapi.me/twitch/uptime/{channel}");
		y.options().copyDefaults(true);
		store.save();
	}

	// Read without a fallback here: getString(path, fallback) would skip the defaults set in load()
	private String channel() {
		return store.yaml.getString("channel").trim();
	}

	private long everyMs() {
		return Math.max(1, store.yaml.getInt("every-minutes")) * 60_000L;
	}

	// ---------- Checking ----------

	private void check() {
		if (!store.yaml.getBoolean("enabled") || checking) return;
		HttpRequest request;
		try {
			if (!channel().matches("\\w{1,25}")) throw new IllegalArgumentException("\"" + channel() + "\" isn't a Twitch channel name");
			request = HttpRequest.newBuilder(URI.create(store.yaml.getString("check-url").replace("{channel}", channel().toLowerCase(Locale.ROOT))))
					.timeout(Duration.ofSeconds(15)).header("User-Agent", "CobertoUtilities").build();
		} catch (IllegalArgumentException e) {
			if (last == null) plugin.getLogger().warning("Live Notice can't check: " + e.getMessage() + " (live-notice.yml)");
			last = new LiveTracker.Check(LiveTracker.State.UNKNOWN, -1);
			return;
		}
		checking = true;
		LiveTracker asked = tracker;
		http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
				.handle((response, error) -> error != null ? LiveTracker.read(0, null) : LiveTracker.read(response.statusCode(), response.body()))
				.thenAccept(result -> {
					// Back to the server thread, unless the server is stopping
					if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> checked(asked, result));
				});
	}

	private void checked(LiveTracker asked, LiveTracker.Check result) {
		checking = false;
		if (asked != tracker || !store.yaml.getBoolean("enabled")) return; // turned off or reloaded meanwhile
		last = result;
		boolean wasLive = tracker.live();
		LiveTracker.Notice notice = tracker.next(result, System.currentTimeMillis(), everyMs());
		if (wasLive != tracker.live()) plugin.getLogger().info("Live Notice: " + channel() + (tracker.live() ? " is live." : " went offline."));
		if (notice != LiveTracker.Notice.NONE) for (Player player : Bukkit.getOnlinePlayers()) send(player, notice);
	}

	private void send(CommandSender to, LiveTracker.Notice notice) {
		boolean started = notice == LiveTracker.Notice.STARTED;
		String address = "twitch.tv/" + channel();
		// The address is written out: Bedrock players can't click chat links
		to.sendMessage(Msg.legacy(store.yaml.getString(started ? "started" : "reminder")).append(Component.text(" "))
				.append(Component.text(address, NamedTextColor.AQUA)
						.clickEvent(ClickEvent.openUrl("https://" + address))
						.hoverEvent(HoverEvent.showText(Component.text("Open the stream")))));
		String sound = store.yaml.getString("sound");
		if (started && to instanceof Player player && !sound.isBlank()) player.playSound(player.getLocation(), sound, SoundCategory.MASTER, 1f, 1f);
	}

	// ---------- /livenotice [status|on|off|test|reload] ----------

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		switch (args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT)) {
			case "status" -> sender.sendMessage(Msg.prefix("Live Notice:", NamedTextColor.LIGHT_PURPLE).append(Component.text(status(), NamedTextColor.GRAY)));
			case "on", "off" -> {
				boolean on = args[0].equalsIgnoreCase("on");
				store.yaml.set("enabled", on);
				store.save();
				restart();
				sender.sendMessage(Component.text("Live Notice is " + (on ? "on." : "off."), on ? NamedTextColor.GREEN : NamedTextColor.GOLD));
			}
			case "test" -> { // only to whoever asked
				send(sender, LiveTracker.Notice.STARTED);
				send(sender, LiveTracker.Notice.REMINDER);
			}
			case "reload" -> {
				load();
				restart();
				sender.sendMessage(Component.text("Live Notice settings reloaded.", NamedTextColor.GREEN));
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private void restart() {
		tracker = new LiveTracker();
		last = null;
	}

	private String status() {
		if (!store.yaml.getBoolean("enabled")) return "off";
		String now = last == null ? "not checked yet" : switch (last.state()) {
			case LIVE -> "live for " + Msg.plural(last.uptimeSeconds() / 60, "minute");
			case OFFLINE -> "offline";
			case UNKNOWN -> "the last check failed";
		};
		return "on, " + channel() + " is " + (last != null && last.state() == LiveTracker.State.UNKNOWN ? "unknown (" + now + ")" : now)
				+ ", reminder every " + Msg.plural(everyMs() / 60_000, "minute");
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		return args.length == 1 ? Msg.matching(List.of("status", "on", "off", "test", "reload"), args[0]) : List.of();
	}
}
