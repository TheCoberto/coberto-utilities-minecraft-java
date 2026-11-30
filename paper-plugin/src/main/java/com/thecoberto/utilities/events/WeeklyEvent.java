package com.thecoberto.utilities.events;

import com.thecoberto.utilities.ClaimPlaceGuard;
import com.thecoberto.utilities.Crates;
import com.thecoberto.utilities.Money;
import com.thecoberto.utilities.Msg;
import com.thecoberto.utilities.SpecialBlocks;
import com.thecoberto.utilities.discord.Json;
import com.thecoberto.utilities.discord.Webhook;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.milkbowl.vault.chat.Chat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Weekly Event: once a week (Saturday 8 PM Eastern by default) a different event, picked at random
 * from the rotation (never the same as last week): Crate Hunt, Minigame Tournament, Race Night or
 * Control Point. It runs itself:
 * <ul>
 *   <li>the next event is picked as soon as the last one ends;</li>
 *   <li>24 hours before: an announcement on Discord (the announcements webhook, with the ping role)
 *       and in game; 15 minutes before: a reminder; at the start and at the end too, with results;</li>
 *   <li>Crate Hunt places fresh crates at random spots (never in a claim) and clears the unopened ones
 *       at the end, so every hunt starts new;</li>
 *   <li>prizes are paid automatically (top 3; Control Point pays every online member of the winning
 *       faction).</li>
 * </ul>
 * Scores come from the games: Skript runs {@code /weeklyevent win <player> <game>} when someone wins
 * a minigame and {@code /weeklyevent time <player> <seconds> <game>} when a race finishes; crates and
 * kills are counted here. Settings in weekly-event.yml; state in weekly-event-data.yml.
 * {@code /weeklyevent} shows what's next or the live standings; staff: start, stop, skip, next, webhook.
 */
public final class WeeklyEvent implements TabExecutor, Listener {
	public static final String ADMIN = SpecialBlocks.ADMIN;

	enum Type {
		CRATE_HUNT("crate_hunt"), MINIGAME_TOURNAMENT("minigame_tournament"), RACE_NIGHT("race_night"),
		CONTROL_POINT("control_point");

		final String id;

		Type(String id) {
			this.id = id;
		}

		static Type of(String id) {
			for (Type t : values()) if (t.id.equalsIgnoreCase(id)) return t;
			return null;
		}
	}

	private final JavaPlugin plugin;
	private final SpecialBlocks blocks;
	private final File settingsFile, dataFile;
	private YamlConfiguration settings, data;

	// The current or next event.
	private Type type;
	private String game = "";
	private long start; // epoch seconds
	private boolean announced, reminded, running;
	/** Player (or faction) -> points; for races, best time in seconds (lower is better). */
	private final Map<String, Double> scores = new LinkedHashMap<>();
	private final Set<String> huntCrates = new HashSet<>();
	/** The permanent Control Points (control-point.points in weekly-event.yml). */
	private final List<ControlPoint> points = new ArrayList<>();
	private final FactionBattle battle;
	private int pointTicks;

	public WeeklyEvent(JavaPlugin plugin, SpecialBlocks blocks) {
		this.plugin = plugin;
		this.blocks = blocks;
		settingsFile = new File(plugin.getDataFolder(), "weekly-event.yml");
		dataFile = new File(plugin.getDataFolder(), "weekly-event-data.yml");
		if (!settingsFile.exists()) plugin.saveResource("weekly-event.yml", false);
		battle = new FactionBattle(WeeklyEvent::factionOf);
		load();
		Bukkit.getPluginManager().registerEvents(this, plugin);
		plugin.getCommand("weeklyevent").setExecutor(this);
		plugin.getCommand("weeklyevent").setTabCompleter(this);
		Crates.onOpen = this::onCrateOpen;
		// Faction switching was locked by an event that's no longer running (a restart mid-event): unlock.
		if (!running && data.getBoolean("factions-locked")) lockFactions(false);
		// Once the worlds are loaded: build any Control Point arena that hasn't been built yet.
		Bukkit.getScheduler().runTaskLater(plugin, this::buildMissingPoints, 20L * 15);
		Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L * 20, 20L * 30);
		Bukkit.getScheduler().runTaskTimer(plugin, this::pointTick, 20L * 25, 20L);
	}

	/** Every second while a Control Point event runs: the holder scores a point. */
	private void pointTick() {
		if (!running || type != Type.CONTROL_POINT) return;
		// Every point held scores for its faction, so holding 2 of 3 scores twice as fast.
		for (ControlPoint cp : points) {
			String owner = cp.tick();
			if (!owner.isEmpty()) scores.merge(owner, 1.0, Double::sum);
		}
		if (++pointTicks % 10 == 0) save();
	}

	// ---------------------------------------------------------------- saving

	private void load() {
		settings = YamlConfiguration.loadConfiguration(settingsFile);
		data = YamlConfiguration.loadConfiguration(dataFile);
		type = Type.of(data.getString("type", ""));
		game = data.getString("game", "");
		start = data.getLong("start");
		announced = data.getBoolean("announced");
		reminded = data.getBoolean("reminded");
		running = data.getBoolean("running");
		scores.clear();
		for (String line : data.getStringList("scores")) {
			String[] p = line.split("\t", 2);
			try {
				if (p.length == 2) scores.put(p[1], Double.parseDouble(p[0]));
			} catch (NumberFormatException ignored) {
			}
		}
		huntCrates.clear();
		huntCrates.addAll(data.getStringList("hunt-crates"));
		loadPoints();
		battle.load(data.getConfigurationSection("battle"));
	}

	private void save() {
		data.set("type", type == null ? null : type.id);
		data.set("game", game);
		data.set("start", start);
		data.set("announced", announced);
		data.set("reminded", reminded);
		data.set("running", running);
		// A list, not a section: Bedrock names start with "." which YAML paths can't hold.
		List<String> list = new ArrayList<>();
		scores.forEach((name, score) -> list.add(score + "\t" + name));
		data.set("scores", list);
		data.set("hunt-crates", new ArrayList<>(huntCrates));
		for (ControlPoint cp : points) {
			data.set("points." + cp.regionId() + ".center", key(cp.center()));
			data.set("points." + cp.regionId() + ".owner", cp.owner());
		}
		battle.save(data.createSection("battle"));
		try {
			data.save(dataFile);
		} catch (IOException e) {
			plugin.getLogger().warning("Weekly Event: couldn't save weekly-event-data.yml: " + e);
		}
	}

	// ---------------------------------------------------------------- the clock

	private ZoneId zone() {
		try {
			return ZoneId.of(settings.getString("timezone", "America/New_York"));
		} catch (RuntimeException e) {
			return ZoneId.systemDefault();
		}
	}

	private long durationSeconds() {
		return Math.max(10, settings.getInt("duration-minutes", 60)) * 60L;
	}

	/** The next weekly start at or after now. */
	private long nextStart(long now) {
		DayOfWeek day;
		LocalTime time;
		try {
			day = DayOfWeek.valueOf(settings.getString("day", "SATURDAY").toUpperCase(Locale.ROOT));
			time = LocalTime.parse(settings.getString("time", "20:00"));
		} catch (RuntimeException e) {
			day = DayOfWeek.SATURDAY;
			time = LocalTime.of(20, 0);
		}
		ZonedDateTime at = ZonedDateTime.ofInstant(Instant.ofEpochSecond(now), zone())
				.with(TemporalAdjusters.nextOrSame(day)).with(time);
		if (at.toEpochSecond() <= now) at = at.plusWeeks(1);
		return at.toEpochSecond();
	}

	/** Every 30 seconds. */
	private void tick() {
		if (!settings.getBoolean("enabled", true)) return;
		long now = Instant.now().getEpochSecond();
		battle.sample();
		if (running) {
			if (now >= start + durationSeconds()) finish();
			return;
		}
		if (type == null || start == 0 || now > start + durationSeconds()) {
			schedule(now, null);
			return;
		}
		long announceAt = start - Math.max(1, settings.getInt("announce-hours-before", 24)) * 3600L;
		long remindAt = start - Math.max(1, settings.getInt("reminder-minutes-before", 15)) * 60L;
		if (!announced && now >= announceAt) {
			announced = true;
			save();
			announce();
		}
		if (!reminded && now >= remindAt && now < start) {
			reminded = true;
			save();
			remind();
		}
		if (now >= start) {
			concludeBattle(); // the week-long Faction Battle ends when the weekly event starts
			begin();
		}
	}

	/** Ends this week's Faction Battle (pays the winners) and starts next week's in the other mode. */
	private void concludeBattle() {
		String title = battle.title();
		String results = battle.conclude(settings.getDouble("faction-battle.reward", 1500),
				settings.getDouble("faction-battle.top-player-bonus", 2500), WeeklyEvent::factionName);
		battle.resync();
		Bukkit.broadcast(prefix().append(Component.text(title + " is over!", NamedTextColor.GOLD)));
		for (String line : results.split("\n")) {
			if (!line.isBlank()) Bukkit.broadcast(Component.text(" " + line.replace("**", ""), NamedTextColor.WHITE));
		}
		discord("🏁 " + title + ": results", results, 0x9B59B6, false);
		addHistory(title, results);
		battle.startNew();
		save();
		discord("📣 New this week: " + battle.title(), battle.howToPlay() + "\nIt runs until next week's event. The winning faction's members who helped get "
				+ Money.format(settings.getDouble("faction-battle.reward", 1500)) + " each, and the top player gets "
				+ Money.format(settings.getDouble("faction-battle.top-player-bonus", 2500)) + " more.", 0x9B59B6, false);
		Bukkit.broadcast(prefix().append(Component.text("New this week: " + battle.title() + ". ", NamedTextColor.YELLOW))
				.append(Component.text(battle.howToPlay(), NamedTextColor.WHITE)));
	}

	/** Picks the next event (never the same as last week's unless forced) and its game. */
	private void schedule(long now, Type force) {
		List<Type> rotation = new ArrayList<>();
		for (String id : settings.getStringList("rotation")) {
			Type t = Type.of(id);
			if (t != null) rotation.add(t);
		}
		if (rotation.isEmpty()) rotation.addAll(List.of(Type.values()));
		Type last = Type.of(data.getString("last-type", ""));
		if (rotation.size() > 1) rotation.remove(last);
		type = force != null ? force : rotation.get(ThreadLocalRandom.current().nextInt(rotation.size()));
		game = pickGame(type);
		start = nextStart(now);
		announced = reminded = running = false;
		scores.clear();
		save();
		plugin.getLogger().info("Weekly Event: next is " + title() + " on " + when() + ".");
		updateBoard();
	}

	private String pickGame(Type t) {
		List<String> games = switch (t) {
			case MINIGAME_TOURNAMENT -> settings.getStringList("tournament-games");
			case RACE_NIGHT -> settings.getStringList("race-games");
			default -> List.of();
		};
		return games.isEmpty() ? "" : games.get(ThreadLocalRandom.current().nextInt(games.size()));
	}

	// ---------------------------------------------------------------- the event

	private void begin() {
		running = true;
		scores.clear();
		save();
		if (type == Type.CRATE_HUNT) placeCrates();
		if (type == Type.CONTROL_POINT) lockFactions(true);
		if (type == Type.CONTROL_POINT) points.forEach(ControlPoint::reset);
		Component msg = prefix().append(Component.text(title() + " has started! ", NamedTextColor.GREEN))
				.append(Component.text(howToPlay(), NamedTextColor.WHITE));
		Bukkit.broadcast(msg);
		Title t = Title.title(Component.text(title(), NamedTextColor.GOLD), Component.text("The Weekly Event has started!", NamedTextColor.WHITE),
				Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofSeconds(1)));
		for (Player p : Bukkit.getOnlinePlayers()) p.showTitle(t);
		discord("🎉 " + title() + " has started!", howToPlay() + "\nIt runs for **" + (durationSeconds() / 60) + " minutes**. Hop on!", 0x2ECC71, true);
	}

	private void finish() {
		running = false;
		if (type == Type.CRATE_HUNT) clearCrates();
		if (type == Type.CONTROL_POINT) points.forEach(ControlPoint::reset);
		lockFactions(false);
		List<Map.Entry<String, Double>> ranked = ranked();
		StringBuilder results = new StringBuilder();
		List<Double> prizes = new ArrayList<>();
		for (Object o : settings.getList("prizes", List.of(3000, 1500, 750))) {
			if (o instanceof Number n) prizes.add(n.doubleValue());
		}
		String[] medals = {"🥇", "🥈", "🥉"};
		if (type == Type.CONTROL_POINT) {
			if (ranked.isEmpty()) {
				results.append("No faction scored this time.");
			} else {
				String winner = ranked.get(0).getKey();
				double prize = settings.getDouble("control-point.prize", 1000);
				int paid = 0;
				for (Player p : Bukkit.getOnlinePlayers()) {
					if (winner.equals(factionOf(p))) {
						Money.give(p, prize);
						paid++;
					}
				}
				for (int i = 0; i < ranked.size() && i < 3; i++) {
					results.append(medals[i]).append(" **").append(factionName(ranked.get(i).getKey())).append("**: ")
							.append(score(ranked.get(i).getValue())).append('\n');
				}
				results.append("\n").append(factionName(winner)).append(" wins! ").append(paid)
						.append(paid == 1 ? " member" : " members").append(" online got **").append(Money.format(prize)).append("** each.");
			}
		} else if (ranked.isEmpty()) {
			results.append("Nobody scored this time. Next week!");
		} else {
			for (int i = 0; i < ranked.size() && i < 3; i++) {
				String name = ranked.get(i).getKey();
				double prize = i < prizes.size() ? prizes.get(i) : 0;
				OfflinePlayer player = Bukkit.getOfflinePlayerIfCached(name);
				if (player != null && prize > 0) Money.give(player, prize);
				results.append(medals[i]).append(" **").append(name).append("**: ").append(score(ranked.get(i).getValue()))
						.append(prize > 0 ? " · " + Money.format(prize) : "").append('\n');
			}
		}
		Bukkit.broadcast(prefix().append(Component.text(title() + " is over!", NamedTextColor.GOLD)));
		for (String line : results.toString().split("\n")) {
			if (!line.isBlank()) Bukkit.broadcast(Component.text(" " + line.replace("**", ""), NamedTextColor.WHITE));
		}
		discord("🏁 " + title() + ": results", results.toString(), 0xF1C40F, false);
		addHistory(title(), results.toString());
		battle.resync(); // prize money isn't "earned" for the Faction Battle
		data.set("last-type", type.id);
		data.set("last-results", results.toString());
		long now = Instant.now().getEpochSecond();
		schedule(now + 60, null);
	}

	private void announce() {
		discord("📅 This week's event: " + title(), "**" + when() + "**\n" + howToPlay() + "\n\n🏆 " + prizeText(), 0x3498DB, true);
		Bukkit.broadcast(prefix().append(Component.text("This week: " + title() + ", " + when() + ". ", NamedTextColor.YELLOW))
				.append(Component.text("/weeklyevent for details.", NamedTextColor.GRAY)));
	}

	private void remind() {
		discord("⏰ " + title() + " starts in " + settings.getInt("reminder-minutes-before", 15) + " minutes!", howToPlay(), 0xE67E22, false);
		Bukkit.broadcast(prefix().append(Component.text(title() + " starts in " + settings.getInt("reminder-minutes-before", 15)
				+ " minutes!", NamedTextColor.YELLOW)));
	}

	// ---------------------------------------------------------------- text

	private String title() {
		if (type == null) return "The Weekly Event";
		return switch (type) {
			case CRATE_HUNT -> "🎁 Crate Hunt";
			case MINIGAME_TOURNAMENT -> "🏆 " + game + " Tournament";
			case RACE_NIGHT -> "🏁 Race Night: " + game;
			case CONTROL_POINT -> "🚩 Control Point";
		};
	}

	private String howToPlay() {
		if (type == null) return "";
		return switch (type) {
			case CRATE_HUNT -> "Fresh crates are hidden around the map near The Oasis. Open the most crates to win (Holiday Crates count double)!";
			case MINIGAME_TOURNAMENT -> "Play " + game + " (`/minigames`). Most wins in the hour takes the prize!";
			case RACE_NIGHT -> "Race " + game + " (`/minigames`). The fastest time in the hour wins!";
			case CONTROL_POINT -> "Capture the Control Points: " + pointList() + ". They start neutral. Fighters, stand in a point's ring with your faction (outnumber the others) to capture it, then hold it. Every point your faction holds scores every second. Peaceful players can't capture. The winning faction's online members all get paid!";
		};
	}

	private String prizeText() {
		if (type == Type.CONTROL_POINT) return "Every online member of the winning faction gets " + Money.format(settings.getDouble("control-point.prize", 1000)) + ".";
		List<String> parts = new ArrayList<>();
		String[] places = {"1st", "2nd", "3rd"};
		List<?> prizes = settings.getList("prizes", List.of(3000, 1500, 750));
		for (int i = 0; i < prizes.size() && i < 3; i++) {
			if (prizes.get(i) instanceof Number n) parts.add(places[i] + " " + Money.format(n.doubleValue()));
		}
		return "Prizes: " + String.join(", ", parts) + ".";
	}

	private String when() {
		ZonedDateTime at = ZonedDateTime.ofInstant(Instant.ofEpochSecond(start), zone());
		return at.format(DateTimeFormatter.ofPattern("EEEE, MMMM d 'at' h:mm a", Locale.US)) + " Eastern";
	}

	private String score(double v) {
		if (type == Type.RACE_NIGHT) return String.format(Locale.US, "%.1fs", v);
		long n = Math.round(v);
		return n + (type == Type.CRATE_HUNT ? (n == 1 ? " crate" : " crates") : type == Type.MINIGAME_TOURNAMENT ? (n == 1 ? " win" : " wins") : " pts");
	}

	private static Component prefix() {
		return Component.text("[Weekly Event] ", NamedTextColor.GOLD);
	}

	private List<Map.Entry<String, Double>> ranked() {
		List<Map.Entry<String, Double>> list = new ArrayList<>(scores.entrySet());
		if (type == Type.RACE_NIGHT) list.sort(Map.Entry.comparingByValue());
		else list.sort(Map.Entry.<String, Double>comparingByValue().reversed());
		return list;
	}

	// ---------------------------------------------------------------- Discord

	/** Off the main thread. ping: mention the role (announcement and start). */
	private void discord(String heading, String text, int color, boolean ping) {
		String url = data.getString("webhook-url", "");
		if (!Webhook.looksValid(url)) return;
		String role = settings.getString("ping-role-id", "");
		Map<String, Object> embed = new LinkedHashMap<>();
		embed.put("title", heading);
		embed.put("description", text);
		embed.put("color", color);
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("username", settings.getString("webhook-name", "Kingdom Events"));
		boolean mention = ping && role != null && !role.isBlank();
		body.put("content", mention ? "<@&" + role.trim() + ">" : "");
		body.put("embeds", List.of(embed));
		body.put("allowed_mentions", mention ? Map.of("roles", List.of(role.trim())) : Map.of("parse", List.of()));
		String json = Json.write(body);
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			try {
				Webhook.Result r = new Webhook(url).post(json, null);
				if (!r.ok()) plugin.getLogger().warning("Weekly Event: Discord said " + r.status() + ": " + r.body());
			} catch (Exception e) {
				plugin.getLogger().warning("Weekly Event: couldn't reach Discord: " + e);
			}
		});
	}

	// ---------------------------------------------------------------- Control Point

	/**
	 * The points from control-point.points ("Name|theme|world,x,z"). Where one has been built, its
	 * real center (on the ground) and owner come from weekly-event-data.yml.
	 */
	private void loadPoints() {
		points.clear();
		for (String line : settings.getStringList("control-point.points")) {
			String[] parts = line.split("\\|");
			if (parts.length < 3) continue;
			String[] p = parts[2].split(",");
			World w = Bukkit.getWorld(p[0].trim());
			if (w == null) continue;
			try {
				Location at = new Location(w, Integer.parseInt(p[1].trim()) + 0.5, 64, Integer.parseInt(p[2].trim()) + 0.5);
				ControlPoint cp = new ControlPoint(parts[0].trim(), parts[1].trim(), at, plugin, WeeklyEvent::factionOf, WeeklyEvent::factionName);
				cp.captureSeconds = settings.getInt("control-point.capture-seconds", 10);
				String saved = data.getString("points." + cp.regionId() + ".center");
				if (saved != null) {
					ControlPoint built = new ControlPoint(cp.name, cp.themeId, location(saved, at), plugin, WeeklyEvent::factionOf, WeeklyEvent::factionName);
					built.captureSeconds = cp.captureSeconds;
					built.owner(data.getString("points." + cp.regionId() + ".owner", ""));
					cp = built;
				}
				points.add(cp);
			} catch (NumberFormatException ignored) {
			}
		}
	}

	/** Builds (once) each arena that hasn't been built yet. */
	private void buildMissingPoints() {
		boolean any = false;
		for (ControlPoint cp : points) {
			if (data.getString("points." + cp.regionId() + ".center") != null) continue;
			cp.build();
			data.set("points." + cp.regionId() + ".center", key(cp.center()));
			plugin.getLogger().info("Weekly Event: built the Control Point arena " + cp.label() + ".");
			any = true;
		}
		if (any) save();
	}

	/** "Oasis Point (190, -530), Wild Point (500, -200) and Far Point (-580, -784)". */
	private String pointList() {
		List<String> labels = new ArrayList<>();
		for (ControlPoint cp : points) labels.add("**" + cp.label() + "**");
		if (labels.isEmpty()) return "(none set up)";
		if (labels.size() == 1) return labels.get(0);
		return String.join(", ", labels.subList(0, labels.size() - 1)) + " and " + labels.get(labels.size() - 1);
	}

	private static String key(Location l) {
		return l.getWorld().getName() + "," + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ();
	}

	private static Location location(String key, Location fallback) {
		String[] p = key.split(",");
		World w = Bukkit.getWorld(p[0]);
		if (w == null || p.length < 4) return fallback;
		try {
			return new Location(w, Integer.parseInt(p[1]) + 0.5, Integer.parseInt(p[2]), Integer.parseInt(p[3]) + 0.5);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	// ---------------------------------------------------------------- history

	/** Keeps the last 10 results, and edits (or posts) the Event History board on Discord. */
	private void addHistory(String title, String results) {
		List<String> history = new ArrayList<>(data.getStringList("history"));
		String date = ZonedDateTime.now(zone()).format(DateTimeFormatter.ofPattern("MMM d", Locale.US));
		String winner = results.split("\n")[0].replace("🥇 ", "");
		history.add(0, "**" + date + "** · " + title + ": " + winner);
		while (history.size() > 10) history.remove(history.size() - 1);
		data.set("history", history);
		save();
		updateBoard();
	}

	private void updateBoard() {
		String url = data.getString("webhook-url", "");
		if (!Webhook.looksValid(url)) return;
		List<String> history = data.getStringList("history");
		Map<String, Object> embed = new LinkedHashMap<>();
		embed.put("title", "🏆 Event History");
		embed.put("description", (history.isEmpty() ? "*No events yet.*" : String.join("\n", history))
				+ "\n\n**Next:** " + title() + ", " + when() + "\n**This week:** " + battle.title());
		embed.put("color", 0xF1C40F);
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("username", settings.getString("webhook-name", "Kingdom Events"));
		body.put("embeds", List.of(embed));
		body.put("allowed_mentions", Map.of("parse", List.of()));
		String json = Json.write(body);
		String id = data.getString("board-message-id", "");
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			try {
				Webhook webhook = new Webhook(url);
				if (!id.isBlank() && webhook.edit(id, json).ok()) return;
				Webhook.Result posted = webhook.post(json, null);
				if (posted.ok() && posted.messageId() != null) {
					Bukkit.getScheduler().runTask(plugin, () -> {
						data.set("board-message-id", posted.messageId());
						save();
					});
				}
			} catch (Exception e) {
				plugin.getLogger().warning("Weekly Event: couldn't update the Event History board: " + e);
			}
		});
	}

	// ---------------------------------------------------------------- Crate Hunt

	private void placeCrates() {
		clearCrates();
		List<int[]> areas = new ArrayList<>();
		String worldName = "world";
		for (String line : settings.getStringList("crate-hunt.areas")) {
			String[] p = line.split(",");
			try {
				worldName = p[0].trim();
				areas.add(new int[] {Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()), Integer.parseInt(p[3].trim()), Integer.parseInt(p[4].trim())});
			} catch (RuntimeException ignored) {
			}
		}
		World world = Bukkit.getWorld(worldName);
		if (world == null || areas.isEmpty()) {
			plugin.getLogger().warning("Weekly Event: no Crate Hunt areas (crate-hunt.areas in weekly-event.yml).");
			return;
		}
		SpecialBlocks.Kind normal = blocks.kinds().get("crate"), holiday = blocks.kinds().get("holiday_crate");
		int crates = settings.getInt("crate-hunt.crates", 12), holidays = settings.getInt("crate-hunt.holiday-crates", 3);
		int placed = 0;
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (int tries = 0; tries < 600 && placed < crates + holidays; tries++) {
			int[] a = areas.get(random.nextInt(areas.size()));
			int x = a[0] + random.nextInt(Math.max(1, a[2] - a[0] + 1));
			int z = a[1] + random.nextInt(Math.max(1, a[3] - a[1] + 1));
			Block top = world.getHighestBlockAt(x, z);
			Material m = top.getType();
			if (!m.isSolid() || Tag.LEAVES.isTagged(m) || m.name().contains("GLASS") || m == Material.ICE || m == Material.PACKED_ICE) continue;
			if (top.getY() < 55 || top.getY() > 140) continue;
			Block spot = top.getRelative(0, 1, 0);
			if (!spot.getType().isAir() || ClaimPlaceGuard.claimed(spot.getLocation())) continue;
			SpecialBlocks.Kind kind = placed < holidays ? holiday : normal;
			if (kind == null) continue;
			blocks.placeAt(kind, spot);
			huntCrates.add(SpecialBlocks.key(spot));
			placed++;
		}
		save();
		plugin.getLogger().info("Weekly Event: Crate Hunt placed " + placed + " crates.");
	}

	/** Takes away the hunt's unopened crates, so the next hunt starts fresh. */
	private void clearCrates() {
		for (String key : huntCrates) {
			Block b = SpecialBlocks.block(key);
			if (b == null) continue;
			if (blocks.kindAt(b) != null) {
				b.setType(Material.AIR);
				blocks.remove(b);
			}
		}
		huntCrates.clear();
		save();
	}

	private void onCrateOpen(Player player, Block block) {
		if (!running || type != Type.CRATE_HUNT) return;
		String key = SpecialBlocks.key(block);
		if (!huntCrates.remove(key)) return;
		boolean isHoliday = blocks.kindAt(block) != null && "holiday_crate".equals(blocks.kindAt(block).id());
		double points = isHoliday ? 2 : 1;
		scores.merge(player.getName(), points, Double::sum);
		save();
		player.sendMessage(prefix().append(Component.text("+" + Math.round(points) + " for the Crate Hunt! You have "
				+ score(scores.get(player.getName())) + ". " + huntCrates.size() + " left out there.", NamedTextColor.GREEN)));
	}

	// ---------------------------------------------------------------- factions

	/**
	 * Locks (or unlocks) faction switching during a faction event, so nobody hops to the winning side:
	 * takes factions.select off the LuckPerms default group (the faction menus need it; see
	 * faction_change.sk). Remembered in weekly-event-data.yml so a restart mid-event unlocks it.
	 */
	private void lockFactions(boolean lock) {
		if (lock == data.getBoolean("factions-locked")) return;
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), lock
				? "lp group default permission unset factions.select"
				: "lp group default permission set factions.select true");
		data.set("factions-locked", lock);
		save();
		if (lock) Bukkit.broadcast(prefix().append(Component.text("Faction switching is locked until the event ends.", NamedTextColor.GRAY)));
		else Bukkit.broadcast(prefix().append(Component.text("Faction switching is open again.", NamedTextColor.GRAY)));
	}

	/** Kills count for the week-long Faction Battle (kills weeks). */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onDeath(PlayerDeathEvent event) {
		Player victim = event.getPlayer(), killer = victim.getKiller();
		if (killer == null || killer.equals(victim)) return;
		battle.kill(killer, victim);
	}

	/** "azure", "verdant", "crimson" or "" (the LuckPerms "faction" meta, through Vault). */
	private static String factionOf(Player p) {
		RegisteredServiceProvider<Chat> rsp = Bukkit.getServicesManager().getRegistration(Chat.class);
		if (rsp == null) return "";
		String meta = rsp.getProvider().getPlayerInfoString(p, "faction", "").toLowerCase(Locale.ROOT);
		for (String f : List.of("azure", "verdant", "crimson")) if (meta.contains(f)) return f;
		return "";
	}

	private static String factionName(String id) {
		return switch (id) {
			case "azure" -> "🔵 Azure Order";
			case "verdant" -> "🟢 Verdant Syndicate";
			case "crimson" -> "🔴 Crimson Dominion";
			default -> id;
		};
	}

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		battle.joined(event.getPlayer());
		if (!announced && !running) return;
		Player p = event.getPlayer();
		Bukkit.getScheduler().runTaskLater(plugin, () -> {
			if (!p.isOnline()) return;
			if (running) p.sendMessage(prefix().append(Component.text(title() + " is on right now! ", NamedTextColor.GREEN))
					.append(Component.text(howToPlay(), NamedTextColor.WHITE)));
			else p.sendMessage(prefix().append(Component.text("This week: " + title() + ", " + when() + ". /weeklyevent", NamedTextColor.YELLOW)));
		}, 100L);
	}

	// ---------------------------------------------------------------- commands

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
		boolean admin = sender.hasPermission(ADMIN);
		switch (sub) {
			case "" -> status(sender);
			// From Skript (console): a minigame win, or a race time.
			case "win" -> {
				if (!admin || args.length < 3) return true;
				String name = args[1], won = String.join(" ", List.of(args).subList(2, args.length)).replaceFirst("(?i)^the ", "");
				if (!running) return true;
				if (type == Type.MINIGAME_TOURNAMENT && won.equalsIgnoreCase(game)) {
					scores.merge(name, 1.0, Double::sum);
					save();
					Player p = Bukkit.getPlayerExact(name);
					if (p != null) p.sendMessage(prefix().append(Component.text("+1 win in the " + game + " Tournament! You have "
							+ score(scores.get(name)) + ".", NamedTextColor.GREEN)));
				}
			}
			case "time" -> {
				if (!admin || args.length < 4 || !running || type != Type.RACE_NIGHT) return true;
				String raced = String.join(" ", List.of(args).subList(3, args.length)).replaceFirst("(?i)^the ", "");
				if (!raced.equalsIgnoreCase(game)) return true;
				double secs;
				try {
					secs = Double.parseDouble(args[2]);
				} catch (NumberFormatException e) {
					return true;
				}
				Double best = scores.get(args[1]);
				if (best == null || secs < best) {
					scores.put(args[1], secs);
					save();
					Player p = Bukkit.getPlayerExact(args[1]);
					if (p != null) p.sendMessage(prefix().append(Component.text("New Race Night best: " + score(secs) + "!", NamedTextColor.GREEN)));
				}
			}
			case "start", "stop", "skip", "next", "webhook", "reload", "points", "rebuildpoint", "board" -> {
				if (!admin) {
					Msg.error(sender, "Only staff can do that.");
					return true;
				}
				admin(sender, sub, args);
			}
			default -> status(sender);
		}
		return true;
	}

	private void admin(CommandSender sender, String sub, String[] args) {
		long now = Instant.now().getEpochSecond();
		switch (sub) {
			case "start" -> {
				if (running) {
					Msg.error(sender, title() + " is already running.");
					return;
				}
				if (args.length > 1) {
					Type t = Type.of(args[1]);
					if (t == null) {
						Msg.error(sender, "Types: crate_hunt, minigame_tournament, race_night, faction_war");
						return;
					}
					type = t;
					game = pickGame(t);
				}
				if (type == null) schedule(now, null);
				start = now;
				announced = reminded = true;
				begin();
				sender.sendMessage(Component.text("Started " + title() + " (ends in " + (durationSeconds() / 60) + " minutes).", NamedTextColor.GREEN));
			}
			case "stop" -> {
				if (!running) {
					Msg.error(sender, "No event is running.");
					return;
				}
				finish();
				sender.sendMessage(Component.text("Ended it and paid out. Next: " + title() + ", " + when() + ".", NamedTextColor.GREEN));
			}
			case "skip" -> {
				if (running) {
					Msg.error(sender, "It's running: use /weeklyevent stop.");
					return;
				}
				schedule(now, null);
				sender.sendMessage(Component.text("Rerolled. Next: " + title() + ", " + when() + ".", NamedTextColor.GREEN));
			}
			case "next" -> {
				Type t = args.length > 1 ? Type.of(args[1]) : null;
				if (t == null || running) {
					Msg.error(sender, "Usage: /weeklyevent next <crate_hunt|minigame_tournament|race_night|control_point> (not while one is running)");
					return;
				}
				schedule(now, t);
				sender.sendMessage(Component.text("Next: " + title() + ", " + when() + ".", NamedTextColor.GREEN));
			}
			case "webhook" -> {
				if (args.length < 2 || !Webhook.looksValid(args[1])) {
					Msg.error(sender, "Usage: /weeklyevent webhook <Discord webhook URL>");
					return;
				}
				data.set("webhook-url", args[1]);
				save();
				sender.sendMessage(Component.text("Webhook saved.", NamedTextColor.GREEN));
			}
			case "reload" -> {
				settings = YamlConfiguration.loadConfiguration(settingsFile);
				sender.sendMessage(Component.text("weekly-event.yml reloaded.", NamedTextColor.GREEN));
			}
			case "points" -> {
				if (points.isEmpty()) sender.sendMessage(Component.text("No Control Points (control-point.points in weekly-event.yml).", NamedTextColor.GRAY));
				for (ControlPoint cp : points) {
					boolean built = data.getString("points." + cp.regionId() + ".center") != null;
					sender.sendMessage(Component.text(" " + cp.label() + " y " + cp.center().getBlockY() + ", " + cp.themeId + ", region " + cp.regionId()
							+ (built ? "" : " (not built yet)") + (cp.owner().isEmpty() ? ", neutral" : ", held by " + factionName(cp.owner())), NamedTextColor.WHITE));
				}
			}
			case "rebuildpoint" -> {
				String name = args.length > 1 ? String.join(" ", List.of(args).subList(1, args.length)) : "";
				ControlPoint found = null;
				for (ControlPoint cp : points) if (cp.name.equalsIgnoreCase(name)) found = cp;
				if (found == null) {
					Msg.error(sender, "Usage: /weeklyevent rebuildpoint <name> (see /weeklyevent points)");
					return;
				}
				found.build();
				data.set("points." + found.regionId() + ".center", key(found.center()));
				save();
				sender.sendMessage(Component.text("Rebuilt " + found.label() + ".", NamedTextColor.GREEN));
			}
			case "board" -> {
				data.set("board-message-id", null);
				save();
				updateBoard();
				sender.sendMessage(Component.text("Posting a new Event History board (pin it).", NamedTextColor.GREEN));
			}
			default -> { }
		}
	}

	private void status(CommandSender sender) {
		sender.sendMessage(prefix().append(Component.text(battle.title() + " (all week): ", NamedTextColor.LIGHT_PURPLE))
				.append(Component.text(battle.howToPlay(), NamedTextColor.WHITE)));
		battle.factionTotals().entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
				.forEach(e -> sender.sendMessage(Component.text("  " + factionName(e.getKey()) + ": " + battle.amount(e.getValue()), NamedTextColor.GRAY)));
		if (type == null) {
			sender.sendMessage(prefix().append(Component.text("No event scheduled yet.", NamedTextColor.GRAY)));
			return;
		}
		if (!running) {
			sender.sendMessage(prefix().append(Component.text("Next: " + title() + ", " + when() + ".", NamedTextColor.YELLOW)));
			sender.sendMessage(Component.text(howToPlay(), NamedTextColor.WHITE));
			sender.sendMessage(Component.text(prizeText(), NamedTextColor.GRAY));
			return;
		}
		long left = Math.max(0, start + durationSeconds() - Instant.now().getEpochSecond());
		sender.sendMessage(prefix().append(Component.text(title() + " is on! " + (left / 60) + " minutes left.", NamedTextColor.GREEN)));
		sender.sendMessage(Component.text(howToPlay(), NamedTextColor.WHITE));
		List<Map.Entry<String, Double>> ranked = ranked();
		for (int i = 0; i < ranked.size() && i < 5; i++) {
			String who = type == Type.CONTROL_POINT ? factionName(ranked.get(i).getKey()) : ranked.get(i).getKey();
			sender.sendMessage(Component.text(" " + (i + 1) + ". " + who + ": " + score(ranked.get(i).getValue()), NamedTextColor.WHITE));
		}
		if (ranked.isEmpty()) sender.sendMessage(Component.text(" Nobody has scored yet.", NamedTextColor.GRAY));
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (!sender.hasPermission(ADMIN)) return List.of();
		if (args.length == 1) return Msg.matching(List.of("start", "stop", "skip", "next", "webhook", "reload", "points", "rebuildpoint", "board"), args[0]);
		if (args.length == 2 && (args[0].equalsIgnoreCase("start") || args[0].equalsIgnoreCase("next"))) {
			return Msg.matching(List.of("crate_hunt", "minigame_tournament", "race_night", "control_point"), args[1]);
		}
		return List.of();
	}
}
