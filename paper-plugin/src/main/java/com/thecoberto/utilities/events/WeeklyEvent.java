package com.thecoberto.utilities.events;

import com.thecoberto.utilities.Crates;
import com.thecoberto.utilities.Msg;
import com.thecoberto.utilities.market.Spending;
import com.thecoberto.utilities.Money;
import com.thecoberto.utilities.SpecialBlocks;
import com.thecoberto.utilities.discord.Json;
import com.thecoberto.utilities.discord.Webhook;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.milkbowl.vault.chat.Chat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The weekly events, each on its own schedule and each can be turned on or off (weekly-event.yml,
 * or {@code /weeklyevent <system> on|off}):
 * <ul>
 *   <li>{@link FactionWar}: a week-long faction battle (2 days of prep, 5 days of battle) scored on
 *       kills, money earned and the three permanent Control Points; rewards by faction place.</li>
 *   <li>{@link CrateDrop}: once a week, fresh crates hidden around the world.</li>
 *   <li>Minigame Tournament and Race Night ({@link HourEvent}): 1-hour events on set nights.</li>
 * </ul>
 * Everything posts to the #events webhook (with the @Events ping) and keeps an Event History board
 * there (one message, edited). Skript reports minigame wins ({@code /weeklyevent win}) and race
 * times ({@code /weeklyevent time}). Settings in weekly-event.yml, state in weekly-event-data.yml.
 */
public final class WeeklyEvent implements TabExecutor, Listener, Host {
	public static final String ADMIN = SpecialBlocks.ADMIN;
	private static final List<String> SYSTEMS = List.of("war", "crates", "tournament", "race");

	private static WeeklyEvent instance;

	private final JavaPlugin plugin;
	private final File settingsFile, dataFile, recordsFile;
	private final WarStats records = new WarStats();
	private YamlConfiguration settings, data;

	private final List<ControlPoint> points = new ArrayList<>();
	private final FactionWar war;
	private final CrateDrop crates;
	private final HourEvent tournament, race;
	private int boardTicks;
	/** The board as last sent, so an unchanged board isn't edited again. */
	private String lastBoardJson;

	public WeeklyEvent(JavaPlugin plugin, SpecialBlocks blocks) {
		instance = this;
		this.plugin = plugin;
		settingsFile = new File(plugin.getDataFolder(), "weekly-event.yml");
		dataFile = new File(plugin.getDataFolder(), "weekly-event-data.yml");
		if (!settingsFile.exists()) plugin.saveResource("weekly-event.yml", false);
		settings = YamlConfiguration.loadConfiguration(settingsFile);
		data = YamlConfiguration.loadConfiguration(dataFile);
		recordsFile = new File(plugin.getDataFolder(), "faction-war-stats.yml");
		records.load(recordsFile);
		loadPoints();
		war = new FactionWar(this, points, WeeklyEvent::factionOf, WeeklyEvent::factionName);
		crates = new CrateDrop(this, blocks);
		tournament = new HourEvent(HourEvent.Kind.TOURNAMENT, "tournament", this);
		race = new HourEvent(HourEvent.Kind.RACE, "race-night", this);
		war.load(data.getConfigurationSection("war"));
		crates.load(data.getConfigurationSection("crates"));
		tournament.load(data.getConfigurationSection("tournament"));
		race.load(data.getConfigurationSection("race"));
		long now = Instant.now().getEpochSecond();
		boolean repairedTournament = tournament.repairLegacySchedule(data.getConfigurationSection("tournament"), data.getStringList("history"), now);
		boolean repairedRace = race.repairLegacySchedule(data.getConfigurationSection("race"), data.getStringList("history"), now);
		if (repairedTournament || repairedRace) save();

		if (Spending.get() != null) Spending.get().onPurchase(this::onBet);
		Bukkit.getPluginManager().registerEvents(this, plugin);
		plugin.getCommand("weeklyevent").setExecutor(this);
		plugin.getCommand("weeklyevent").setTabCompleter(this);
		Crates.onOpen = crates::opened;
		// Locked by a battle that isn't on any more (turned off, or a restart at the wrong time): unlock.
		if (!war.battling() && data.getBoolean("factions-locked")) lockFactions(false);
		Bukkit.getScheduler().runTaskLater(plugin, this::buildMissingPoints, 20L * 15);
		Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L * 20, 20L * 30);
		Bukkit.getScheduler().runTaskTimer(plugin, war::pointTick, 20L * 25, 20L);
	}

	/** Every 30 seconds. */
	private void tick() {
		long now = Instant.now().getEpochSecond();
		war.tick(now);
		crates.tick(now);
		tournament.tick(now);
		race.tick(now);
		// Keep the board's "Coming up" (crates left, war standings, points held) fresh: every 2 minutes,
		// and only edited on Discord when it changed.
		if (++boardTicks % 4 == 0) updateBoard();
	}

	// ---------------------------------------------------------------- Host

	@Override public JavaPlugin plugin() { return plugin; }

	@Override public Player onlinePlayer(String name) { return Bukkit.getPlayerExact(name); }

	@Override
	public ConfigurationSection settings(String path) {
		ConfigurationSection s = settings.getConfigurationSection(path);
		return s != null ? s : new MemoryConfiguration();
	}

	@Override
	public ZoneId zone() {
		try {
			return ZoneId.of(settings.getString("timezone", "America/New_York"));
		} catch (RuntimeException e) {
			return ZoneId.systemDefault();
		}
	}

	@Override
	public void broadcast(Component message) {
		Bukkit.broadcast(prefix().append(message));
	}

	@Override
	public void fanfare(String title, net.kyori.adventure.text.format.TextColor color, String subtitle, String sound) {
		net.kyori.adventure.title.Title t = net.kyori.adventure.title.Title.title(Component.text(title, color),
				Component.text(subtitle, NamedTextColor.WHITE),
				net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(500), java.time.Duration.ofSeconds(4), java.time.Duration.ofSeconds(1)));
		net.kyori.adventure.sound.Sound s = net.kyori.adventure.sound.Sound.sound(net.kyori.adventure.key.Key.key(sound),
				net.kyori.adventure.sound.Sound.Source.MASTER, 1f, 1f);
		for (Player p : Bukkit.getOnlinePlayers()) {
			p.showTitle(t);
			p.playSound(s, net.kyori.adventure.sound.Sound.Emitter.self());
		}
	}

	@Override
	public void save() {
		war.save(data.createSection("war"));
		crates.save(data.createSection("crates"));
		tournament.save(data.createSection("tournament"));
		race.save(data.createSection("race"));
		for (ControlPoint cp : points) data.set("points." + cp.regionId() + ".center", key(cp.center()));
		try {
			data.save(dataFile);
		} catch (IOException e) {
			plugin.getLogger().warning("Weekly Event: couldn't save weekly-event-data.yml: " + e);
		}
	}

	@Override public WarStats records() { return records; }

	@Override
	public void saveRecords() {
		try {
			records.save(recordsFile);
		} catch (IOException e) {
			plugin.getLogger().warning("Weekly Event: couldn't save faction-war-stats.yml: " + e);
		}
	}

	@Override
	public void discord(String heading, String text, int color, boolean ping) {
		post(heading, text, color, ping, null);
	}

	@Override
	public void update(String heading, String text, int color, boolean ping) {
		post(heading, text, color, ping, data.getString("updates-thread-id", ""));
	}

	/** Posts an embed to the #events webhook: the channel, or a thread of it (threadId blank: the channel). */
	private void post(String heading, String text, int color, boolean ping, String threadId) {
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
				Webhook.Result r = new Webhook(url).post(json, threadId);
				if (!r.ok()) plugin.getLogger().warning("Weekly Event: Discord said " + r.status() + ": " + r.body());
			} catch (Exception e) {
				plugin.getLogger().warning("Weekly Event: couldn't reach Discord: " + e);
			}
		});
		war.resync(); // prize money paid around a post isn't "earned" for the Faction War
	}

	@Override
	public void champion(String player, String event) {
		String cmd = settings("hall-of-fame").getString("command", "winnersclub add {player} {event}");
		if (cmd == null || cmd.isBlank() || player == null || !player.matches("[A-Za-z0-9_.]{1,16}")) return;
		String label = event.replaceAll("[^A-Za-z0-9 ]", "").trim().replace(' ', '_');
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", player).replace("{event}", label));
	}

	@Override
	public void history(String line) {
		List<String> history = new ArrayList<>(data.getStringList("history"));
		String date = ZonedDateTime.now(zone()).format(DateTimeFormatter.ofPattern("MMM d", Locale.US));
		history.add(0, "**" + date + "** · " + line);
		while (history.size() > 12) history.remove(history.size() - 1);
		data.set("history", history);
		save();
		updateBoard();
	}

	/**
	 * Faction switching on or off: factions.select on the LuckPerms default group (the faction menus
	 * need it; see faction_change.sk). Remembered, so a restart never leaves it stuck.
	 */
	@Override
	public void lockFactions(boolean lock) {
		if (lock == data.getBoolean("factions-locked")) return;
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), lock
				? "lp group default permission unset factions.select"
				: "lp group default permission set factions.select true");
		data.set("factions-locked", lock);
		save();
		broadcast(Component.text(lock ? "Faction switching is locked until the Faction War ends." : "Faction switching is open again.", NamedTextColor.GRAY));
	}

	// ---------------------------------------------------------------- the history board

	private void updateBoard() {
		String url = data.getString("webhook-url", "");
		if (!Webhook.looksValid(url)) return;
		List<String> history = data.getStringList("history");
		// One message, several embeds: the history, the war records, then one per upcoming event.
		List<Map<String, Object>> embeds = new ArrayList<>();
		embeds.add(boardEmbed("🏆 Event History", HistoryBoard.discord(history, 6), 0xF1C40F));
		if (records.wars() > 0) {
			embeds.add(boardEmbed("⚔️ Faction War records (" + records.wars() + (records.wars() == 1 ? " war)" : " wars)"),
					records.discord(WeeklyEvent::factionName, 3), 0xC0392B));
		}
		// Each event's status starts with an unindented line; indented lines after it belong to it.
		String title = null;
		StringBuilder detail = new StringBuilder();
		List<String[]> upcoming = new ArrayList<>();
		String[] battle = war.board();   // the war has its own layout here
		if (battle != null) upcoming.add(battle);
		for (String line : otherStatus(false)) {
			if (!line.startsWith(" ") || title == null) {
				if (title != null) upcoming.add(new String[] {title, detail.toString().trim()});
				title = line.trim();
				detail.setLength(0);
			} else {
				detail.append(line.trim()).append('\n');
			}
		}
		if (title != null) upcoming.add(new String[] {title, detail.toString().trim()});
		for (String[] event : upcoming) {
			if (embeds.size() >= 10) break;   // Discord's limit per message
			String t = event[0].length() > 256 ? event[0].substring(0, 253) + "..." : event[0];
			embeds.add(boardEmbed(t, event[1], 0x3498DB));
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("username", settings.getString("webhook-name", "Kingdom Events"));
		body.put("embeds", embeds);
		body.put("allowed_mentions", Map.of("parse", List.of()));
		String json = Json.write(body);
		if (json.equals(lastBoardJson)) return;
		lastBoardJson = json;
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

	private static Map<String, Object> boardEmbed(String title, String description, int color) {
		Map<String, Object> embed = new LinkedHashMap<>();
		embed.put("title", title);
		if (description != null && !description.isBlank()) embed.put("description", description);
		embed.put("color", color);
		return embed;
	}

	// ---------------------------------------------------------------- Control Points

	/** control-point.points ("Name|theme|world,x,z"); a built one's real center comes from the data. */
	private void loadPoints() {
		points.clear();
		int capture = settings.getInt("control-point.capture-seconds", 10);
		for (String line : settings.getStringList("control-point.points")) {
			String[] parts = line.split("\\|");
			if (parts.length < 3) continue;
			String[] p = parts[2].split(",");
			World w = Bukkit.getWorld(p[0].trim());
			if (w == null || p.length < 3) continue;
			try {
				Location at = new Location(w, Integer.parseInt(p[1].trim()) + 0.5, 64, Integer.parseInt(p[2].trim()) + 0.5);
				String id = "cp_" + parts[0].trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
				String saved = data.getString("points." + id + ".center");
				ControlPoint cp = new ControlPoint(parts[0].trim(), parts[1].trim(), saved == null ? at : location(saved, at),
						plugin, WeeklyEvent::factionOf, WeeklyEvent::factionName);
				cp.captureSeconds = capture;
				points.add(cp);
			} catch (NumberFormatException ignored) {
			}
		}
	}

	private boolean built(ControlPoint cp) {
		return data.getBoolean("points." + cp.regionId() + ".built");
	}

	/** Builds (once) each arena that hasn't been built yet. */
	private void buildMissingPoints() {
		boolean any = false;
		for (ControlPoint cp : points) {
			if (built(cp)) continue;
			cp.build();
			data.set("points." + cp.regionId() + ".built", true);
			plugin.getLogger().info("Weekly Event: built the Control Point arena " + cp.label() + ".");
			any = true;
		}
		if (any) save();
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

	// ---------------------------------------------------------------- factions

	/** "azure", "verdant", "crimson" or "" (the LuckPerms "faction" meta, through Vault). */
	static String factionOf(Player p) {
		RegisteredServiceProvider<Chat> rsp = Bukkit.getServicesManager().getRegistration(Chat.class);
		if (rsp == null) return "";
		String meta = rsp.getProvider().getPlayerInfoString(p, "faction", "").toLowerCase(Locale.ROOT);
		for (String f : List.of("azure", "verdant", "crimson")) if (meta.contains(f)) return f;
		return "";
	}

	static String factionName(String id) {
		return switch (id) {
			case "azure" -> "🔵 Azure Order";
			case "verdant" -> "🟢 Verdant Syndicate";
			case "crimson" -> "🔴 Crimson Dominion";
			default -> id;
		};
	}

	@EventHandler(priority = EventPriority.MONITOR)
	public void onDeath(PlayerDeathEvent event) {
		Player victim = event.getPlayer(), killer = victim.getKiller();
		if (killer != null && !killer.equals(victim)) war.kill(killer, victim);
	}

	/** A hostile mob killed by a player: Faction War Service (not mobs from spawners). */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onMobDeath(org.bukkit.event.entity.EntityDeathEvent event) {
		if (!(event.getEntity() instanceof org.bukkit.entity.Enemy) || event.getEntity() instanceof Player) return;
		Player killer = event.getEntity().getKiller();
		if (killer == null || event.getEntity().fromMobSpawner()) return;
		war.mobKill(killer);
	}

	/** Before the death tax runs (lowest priority): the Faction War remembers the balance. */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onDeathBefore(PlayerDeathEvent event) {
		war.beforeDeath(event.getPlayer());
	}

	/** After the death tax: a tick later, so every death listener has run. */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onDeathAfter(PlayerDeathEvent event) {
		Player p = event.getPlayer();
		Bukkit.getScheduler().runTask(plugin, () -> war.afterDeath(p));
	}

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		Player p = event.getPlayer();
		war.joined(p);
		Bukkit.getScheduler().runTaskLater(plugin, () -> {
			if (!p.isOnline()) return;
			if (war.battling()) p.sendMessage(prefix().append(Component.text("The Faction War is on! /event for the standings.", NamedTextColor.RED)));
			if (tournament.running()) p.sendMessage(prefix().append(Component.text(tournament.title() + " is on right now! /event", NamedTextColor.GREEN)));
			if (race.running()) p.sendMessage(prefix().append(Component.text(race.title() + " is on right now! /event", NamedTextColor.GREEN)));
			// Faction War rewards paid while they were offline.
			List<String> receipts = records.takeReceipts(p.getName());
			if (!receipts.isEmpty()) {
				for (String receipt : receipts) FactionWar.sendReceipt(p, receipt);
				saveRecords();
			}
		}, 100L);
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onPlayerBalanceCommand(PlayerCommandPreprocessEvent event) {
		excludeCommandBalanceChange(event.getMessage());
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onConsoleBalanceCommand(ServerCommandEvent event) {
		excludeCommandBalanceChange(event.getCommand());
	}

	private void excludeCommandBalanceChange(String commandLine) {
		String recipientName = UnearnedBalanceCommand.recipient(commandLine);
		if (recipientName == null) return;
		Player recipient = Bukkit.getPlayerExact(recipientName);
		if (recipient == null) return;
		double before = Money.get(recipient);
		war.excludeBalanceChange(recipient);
		Bukkit.getScheduler().runTask(plugin, () -> {
			if (!recipient.isOnline()) {
				war.clearBalanceExclusion(recipient);
				return;
			}
			if (Money.get(recipient) > before + 0.005) war.resync(recipient);
			else war.clearBalanceExclusion(recipient);
		});
	}

	/** Money another feature just gave a player that isn't earned, so the Faction War doesn't count it. */
	public static void unearned(Player player, double amount) {
		if (instance != null) instance.war.gamblingPayout(player, amount);
	}

	/** Casino winnings (and returned bets) aren't money earned for the Faction War. */
	private void onBet(Spending.Purchase bet) {
		if (!Spending.SLOTS.equals(bet.kind()) && !Spending.BLACKJACK.equals(bet.kind())) return;
		Player player = Bukkit.getPlayerExact(bet.player());
		if (player != null) war.gamblingPayout(player, bet.won());
	}

	private static Component prefix() {
		return Component.text("[Weekly Event] ", NamedTextColor.GOLD);
	}

	// ---------------------------------------------------------------- commands

	private List<String> allStatus(boolean includeOff) {
		List<String> lines = new ArrayList<>();
		for (String line : war.status()) if (includeOff || !line.endsWith(": off")) lines.add(line);
		lines.addAll(otherStatus(includeOff));
		return lines;
	}

	/** Every event but the Faction War. */
	private List<String> otherStatus(boolean includeOff) {
		List<String> lines = new ArrayList<>();
		for (List<String> part : List.of(crates.status(), tournament.status(), race.status())) {
			for (String line : part) if (includeOff || !line.endsWith(": off")) lines.add(line);
		}
		lines.addAll(OtherEvents.status(settings, Instant.now().getEpochSecond(), zone()));   // events run elsewhere
		return lines;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
		boolean admin = sender.hasPermission(ADMIN);
		switch (sub) {
			case "win" -> {
				// From Skript (console): a minigame win.
				if (admin && args.length >= 3) tournament.win(args[1], String.join(" ", List.of(args).subList(2, args.length)));
			}
			case "score" -> {
				// From Skript (console): a finished round, /weeklyevent score <player> <score> <game>.
				if (!admin || args.length < 4) return true;
				try {
					double points = Double.parseDouble(args[2]);
					if (Double.isFinite(points)) tournament.score(args[1], points, String.join(" ", List.of(args).subList(3, args.length)));
				} catch (NumberFormatException ignored) {
				}
			}
			case "service" -> {
				// From Skript (console): /weeklyevent service <player> <points> <why...> (a Daily Bounty done: 10).
				if (!admin || args.length < 3) return true;
				Player p = Bukkit.getPlayerExact(args[1]);
				try {
					if (p != null) war.service(p, Double.parseDouble(args[2]), args.length > 3 ? String.join(" ", List.of(args).subList(3, args.length)) : "service");
				} catch (NumberFormatException ignored) {
				}
			}
			case "payout" -> payout(sender, args);
			case "time" -> {
				// From Skript (console): a race finish.
				if (!admin || args.length < 4) return true;
				try {
					double seconds = Double.parseDouble(args[2]);
					String game = String.join(" ", List.of(args).subList(3, args.length));
					race.time(args[1], seconds, game);
					tournament.time(args[1], seconds, game);
				} catch (NumberFormatException ignored) {
				}
			}
			case "war", "crates", "tournament", "race" -> {
				if (!admin) {
					Msg.error(sender, "Only staff can do that.");
					return true;
				}
				system(sender, sub, args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "");
			}
			case "me" -> {
				// Your own Faction War contribution so far.
				if (!(sender instanceof Player p)) return true;
				List<String> mine = war.contribution(p.getName());
				sender.sendMessage(prefix().append(Component.text("Your Faction War so far:", NamedTextColor.YELLOW)));
				if (mine.isEmpty()) sender.sendMessage(Component.text(" Nothing yet. Kills, money earned, Control Point time and service (Daily Bounties, mobs) all count during the battle.", NamedTextColor.GRAY));
				for (String line : mine) sender.sendMessage(Component.text(" " + line, NamedTextColor.WHITE));
			}
			case "top" -> {
				// The top 5 players in each Faction War category.
				sender.sendMessage(prefix().append(Component.text("Faction War top players:", NamedTextColor.YELLOW)));
				for (String line : war.topPlayers(5)) sender.sendMessage(Component.text(" " + line, NamedTextColor.WHITE));
			}
			case "results" -> {
				// The last Faction War: who got what, by faction.
				if (records.lastResults().isEmpty()) {
					sender.sendMessage(prefix().append(Component.text("No Faction War has finished yet.", NamedTextColor.GRAY)));
					return true;
				}
				sender.sendMessage(prefix().append(Component.text("Last Faction War (" + records.lastTitle() + "): who got what", NamedTextColor.YELLOW)));
				for (String line : records.lastResults()) {
					sender.sendMessage(Component.text(" " + line, line.startsWith(" ") ? NamedTextColor.WHITE : NamedTextColor.GOLD));
				}
			}
			case "records" -> {
				// The all-time Faction War records: wars won, most wins, the best of each category.
				sender.sendMessage(prefix().append(Component.text("Faction War records:", NamedTextColor.YELLOW)));
				List<String> lines = new ArrayList<>(records.boardLines(5));
				if (records.wars() > 0) {
					// The top 5 of each category instead of the board's single leader.
					lines = new ArrayList<>(lines.subList(0, lines.size() - 4));
					lines.addAll(records.leaderLines(5));
				}
				String mine = sender instanceof Player p ? records.mine(p.getName()) : null;
				if (mine != null) lines.add(mine);
				for (String line : lines) {
					sender.sendMessage(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(" " + line));
				}
			}
			case "points" -> {
				// Everyone: who holds each Control Point, where it is, and how far away.
				for (ControlPoint cp : points) {
					var c = cp.center();
					String dist = sender instanceof Player p && p.getWorld().equals(c.getWorld())
							? ", " + Math.round(p.getLocation().distance(c)) + " blocks away" : "";
					String holder = cp.owner().isEmpty() ? "neutral" : "held by " + factionName(cp.owner());
					sender.sendMessage(Component.text(" 🚩 " + cp.label() + ": " + holder + dist, // label() already has the coordinates
							cp.owner().isEmpty() ? NamedTextColor.GRAY : NamedTextColor.WHITE));
				}
				if (!war.battle()) sender.sendMessage(Component.text(" Control Points are only live during the Faction War battle.", NamedTextColor.DARK_GRAY));
				if (!admin) return true;
				sender.sendMessage(Component.text(" Staff details:", NamedTextColor.DARK_GRAY));
				for (ControlPoint cp : points) {
					sender.sendMessage(Component.text(" " + cp.label() + " y " + cp.center().getBlockY() + ", " + cp.themeId + ", region "
							+ cp.regionId() + (built(cp) ? "" : " (not built yet)")
							+ (cp.owner().isEmpty() ? ", neutral" : ", held by " + factionName(cp.owner())), NamedTextColor.WHITE));
				}
			}
			case "rebuildpoint" -> {
				if (!admin) return true;
				String name = args.length > 1 ? String.join(" ", List.of(args).subList(1, args.length)) : "";
				for (ControlPoint cp : points) {
					if (!cp.name.equalsIgnoreCase(name)) continue;
					cp.build();
					data.set("points." + cp.regionId() + ".built", true);
					save();
					sender.sendMessage(Component.text("Rebuilt " + cp.label() + ".", NamedTextColor.GREEN));
					return true;
				}
				Msg.error(sender, "Usage: /weeklyevent rebuildpoint <name> (see /weeklyevent points)");
			}
			case "webhook" -> {
				if (!admin || args.length < 2 || !Webhook.looksValid(args[1])) {
					Msg.error(sender, "Usage: /weeklyevent webhook <Discord webhook URL>");
					return true;
				}
				data.set("webhook-url", args[1]);
				save();
				sender.sendMessage(Component.text("Webhook saved.", NamedTextColor.GREEN));
			}
			case "thread" -> {
				// The Event Updates thread in the webhook's channel: routine posts go there (Host.update).
				if (!admin || args.length < 2 || !(args[1].matches("\\d{15,25}") || args[1].equalsIgnoreCase("none"))) {
					Msg.error(sender, "Usage: /weeklyevent thread <thread ID> (or none to post everything in the channel)");
					return true;
				}
				boolean none = args[1].equalsIgnoreCase("none");
				data.set("updates-thread-id", none ? null : args[1]);
				save();
				if (!none) update("📢 Event updates post here", "Reminders, results, daily Faction War standings and crate drops will show up in this thread. Follow it to get them!", 0x3498DB, false);
				sender.sendMessage(Component.text(none ? "Event updates now post in the channel." : "Event updates now post in thread " + args[1] + " (a test message was sent there).", NamedTextColor.GREEN));
			}
			case "board" -> {
				if (!admin) return true;
				data.set("board-message-id", null);
				lastBoardJson = null;
				save();
				updateBoard();
				sender.sendMessage(Component.text("Posting a new Event History board (pin it).", NamedTextColor.GREEN));
			}
			case "adjust" -> {
				// Staff correction: /weeklyevent adjust <player> <faction> <kills|money|service> <+/-amount>
				if (!admin || args.length < 5) {
					Msg.error(sender, "Usage: /weeklyevent adjust <player> <faction> <kills|money|service> <+/-amount>");
					return true;
				}
				try {
					Double now = war.adjust(args[1], args[2], args[3], Double.parseDouble(args[4]));
					if (now == null) Msg.error(sender, "No Faction War row for " + args[1] + " in " + args[2] + " (or unknown category).");
					else {
						sender.sendMessage(Component.text("Faction War: " + args[1] + " (" + args[2] + ") " + args[3] + " is now " + Math.round(now * 100) / 100.0 + ".", NamedTextColor.GREEN));
						plugin.getLogger().info("Faction War adjusted by " + sender.getName() + ": " + String.join(" ", args));
					}
				} catch (NumberFormatException e) {
					Msg.error(sender, "Amount must be a number, like -150.");
				}
			}
			case "reload" -> {
				if (!admin) return true;
				settings = YamlConfiguration.loadConfiguration(settingsFile);
				sender.sendMessage(Component.text("weekly-event.yml reloaded.", NamedTextColor.GREEN));
			}
			default -> {
				sender.sendMessage(prefix().append(Component.text("This week:", NamedTextColor.YELLOW)));
				for (String line : allStatus(false)) sender.sendMessage(Component.text(" " + line.replace("**", ""), NamedTextColor.WHITE));
				if (admin) sender.sendMessage(Component.text("Staff: /weeklyevent <war|crates|tournament|race> <on|off|start|stop>, crates drop, points, rebuildpoint, board",
						NamedTextColor.DARK_GRAY));
			}
		}
		return true;
	}

	private void payout(CommandSender sender, String[] args) {
		if (!(sender instanceof ConsoleCommandSender)) {
			Msg.error(sender, "This payout command can only be used by the server console.");
			return;
		}
		if (args.length != 4 || !(args[1].equalsIgnoreCase("parkour") || args[1].equalsIgnoreCase("excluded"))) {
			plugin.getLogger().warning("Weekly Event: Invalid payout command. Usage: weeklyevent payout <parkour|excluded> <player> <amount>");
			return;
		}
		Player player = Bukkit.getPlayerExact(args[2]);
		if (player == null) {
			plugin.getLogger().warning("Weekly Event: Cannot pay " + args[2] + "; the player is not online.");
			return;
		}
		double amount;
		try {
			amount = Double.parseDouble(args[3]);
		} catch (NumberFormatException e) {
			plugin.getLogger().warning("Weekly Event: Invalid payout amount: " + args[3]);
			return;
		}
		if (!Double.isFinite(amount) || amount <= 0) {
			plugin.getLogger().warning("Weekly Event: Payout amount must be a positive finite number: " + args[3]);
			return;
		}
		if (!Money.available()) {
			plugin.getLogger().warning("Weekly Event: Cannot pay " + args[2] + "; no economy provider is available.");
			return;
		}
		double before = Money.get(player);
		Money.give(player, amount);
		double paid = Money.get(player) - before;
		if (paid <= 0.005) {
			plugin.getLogger().warning("Weekly Event: Economy did not deposit the " + Money.format(amount) + " payout for " + args[2] + ".");
			return;
		}
		war.resync(player); // neither kind counts as earned for the Faction War
	}

	/** /weeklyevent <war|crates|tournament|race> <on|off|start|stop|drop>. */
	private void system(CommandSender sender, String which, String action) {
		String path = switch (which) {
			case "war" -> "faction-war";
			case "crates" -> "crate-drop";
			case "tournament" -> "tournament";
			default -> "race-night";
		};
		switch (action) {
			case "on", "off" -> {
				settings.set(path + ".enabled", action.equals("on"));
				try {
					settings.save(settingsFile);
				} catch (IOException e) {
					Msg.error(sender, "Couldn't save weekly-event.yml: " + e);
					return;
				}
				if (which.equals("war") && action.equals("off") && war.battling()) war.endBattle();
				sender.sendMessage(Component.text(path + " is " + action + ".", NamedTextColor.GREEN));
			}
			case "start" -> {
				switch (which) {
					case "war" -> {
						if (war.battling()) Msg.error(sender, "The Faction War is already on.");
						else war.startNow();
					}
					case "crates" -> crates.drop();
					case "tournament" -> {
						if (tournament.running()) {
							Msg.error(sender, "It's already running.");
							return;
						}
						if (!tournament.startNow()) {
							Msg.error(sender, "Cannot start: configure a different tournament game in weekly-event.yml.");
							return;
						}
					}
					default -> {
						if (race.running()) {
							Msg.error(sender, "It's already running.");
							return;
						}
						if (!race.startNow()) {
							Msg.error(sender, "Cannot start: configure a different race game in weekly-event.yml.");
							return;
						}
					}
				}
				sender.sendMessage(Component.text("Started " + which + ".", NamedTextColor.GREEN));
			}
			case "drop" -> {
				if (which.equals("crates")) {
					crates.drop();
					sender.sendMessage(Component.text("Dropped new crates.", NamedTextColor.GREEN));
				}
			}
			case "stop" -> {
				switch (which) {
					case "war" -> {
						if (!war.battling()) {
							Msg.error(sender, "No Faction War battle is on.");
							return;
						}
						war.endBattle();
						war.announce(Instant.now().getEpochSecond());
					}
					case "tournament" -> {
						if (tournament.running()) tournament.finish();
					}
					case "race" -> {
						if (race.running()) race.finish();
					}
					default -> {
					}
				}
				sender.sendMessage(Component.text("Stopped " + which + " (results posted, prizes paid).", NamedTextColor.GREEN));
			}
			default -> Msg.error(sender, "Usage: /weeklyevent " + which + " <on|off|start|stop" + (which.equals("crates") ? "|drop" : "") + ">");
		}
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (!sender.hasPermission(ADMIN)) return args.length == 1 ? Msg.matching(List.of("me", "top", "results", "records", "points"), args[0]) : List.of();
		if (args.length == 1) {
			List<String> all = new ArrayList<>(SYSTEMS);
			all.addAll(List.of("me", "top", "results", "records", "points","rebuildpoint", "board", "webhook", "thread", "adjust", "reload"));
			return Msg.matching(all, args[0]);
		}
		if (args.length == 2 && SYSTEMS.contains(args[0].toLowerCase(Locale.ROOT))) {
			return Msg.matching(args[0].equalsIgnoreCase("crates") ? List.of("on", "off", "drop") : List.of("on", "off", "start", "stop"), args[1]);
		}
		if (args.length == 2 && args[0].equalsIgnoreCase("rebuildpoint")) {
			List<String> names = new ArrayList<>();
			for (ControlPoint cp : points) names.add(cp.name);
			return Msg.matching(names, args[1]);
		}
		return List.of();
	}
}
