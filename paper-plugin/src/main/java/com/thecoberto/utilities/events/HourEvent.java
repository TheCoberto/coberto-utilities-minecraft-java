package com.thecoberto.utilities.events;

import com.thecoberto.utilities.Money;
import com.thecoberto.utilities.events.TournamentGames.Mode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A weekly 1-hour event at a set time: the Minigame Tournament or Race Night. Each picks a game
 * weekly, scored by best score (games you can play alone), best time (races) or most wins (games
 * that need opponents: only picked when enough players came last time). Announced 24 hours before,
 * a reminder 15 minutes before, then scored automatically (Skript reports wins, scores and race times)
 * and the top 3 paid. Main thread only.
 */
final class HourEvent {
	enum Kind { TOURNAMENT, RACE }

	final Kind kind;
	/** Its section in weekly-event.yml ("tournament" or "race-night"). */
	final String id;
	private final Host host;
	private String game = "";
	private long start;
	private boolean announced, reminded, running, invalidPoolWarned;
	private Mode mode = Mode.WINS;
	/** The most players online at once during the last event (or this one, while it runs). */
	private int turnout;
	/** Player -> wins, best score or best seconds (see mode). */
	private final Map<String, Double> scores = new LinkedHashMap<>();

	HourEvent(Kind kind, String id, Host host) {
		this.kind = kind;
		this.id = id;
		this.host = host;
	}

	private ConfigurationSection settings() {
		return host.settings(id);
	}

	boolean enabled() {
		return settings().getBoolean("enabled", true);
	}

	boolean running() {
		return running;
	}

	private long duration() {
		return Math.max(10, settings().getInt("duration-minutes", 60)) * 60L;
	}

	String title() {
		return kind == Kind.TOURNAMENT ? "🏆 " + game + " Tournament" : "🏁 Race Night: " + game;
	}

	String howToPlay() {
		return switch (mode) {
			case TIME -> "Race " + game + " (`/minigames`). The fastest time in the hour wins!";
			case SCORE -> "Play " + game + " (`/minigames`), alone or with others. The best score in the hour wins! You need at least " + score(leastScore()) + ".";
			case WINS -> "Play " + game + " (`/minigames`). Most wins in the hour takes the prize! You need at least one opponent.";
		};
	}

	/** The least that counts in a SCORE game: tournament.min-scores.<game>, or the game's own default. */
	private double leastScore() {
		TournamentGames.Scored scored = TournamentGames.scored(game);
		return scored == null ? 0 : settings().getDouble("min-scores." + game, scored.least());
	}

	/** Whether enough players came last time for a game that needs opponents. */
	private boolean versusAllowed() {
		return turnout >= settings().getInt("versus-min-online", 4);
	}

	private String prizeText() {
		List<String> parts = new ArrayList<>();
		String[] places = {"1st", "2nd", "3rd"};
		List<?> prizes = settings().getList("prizes", List.of(3000, 1500, 750));
		for (int i = 0; i < prizes.size() && i < 3; i++) {
			if (prizes.get(i) instanceof Number n) parts.add(places[i] + " " + Money.format(n.doubleValue()));
		}
		return "Prizes: " + String.join(", ", parts) + ".";
	}

	private String score(double v) {
		if (mode == Mode.TIME) return String.format(Locale.US, "%.1fs", v);
		TournamentGames.Scored scored = mode == Mode.SCORE ? TournamentGames.scored(game) : null;
		if (scored != null) return scored.format(v);
		long n = Math.round(v);
		return n + (n == 1 ? " win" : " wins");
	}

	// ---------- the clock ----------

	void tick(long now) {
		if (running) {
			turnout = Math.max(turnout, Bukkit.getOnlinePlayers().size());
			if (now >= start + duration()) finish();
			return;
		}
		if (!enabled()) return;
		if (start == 0 || now > start + duration()) {
			schedule(now);
			return;
		}
		// Picked before (or by an older version), but too few players came last time: take another.
		if (!announced && now < start && mode == Mode.WINS && !versusAllowed()
				&& choices().stream().anyMatch(name -> TournamentGames.mode(name, races()) != Mode.WINS)) {
			pickGame();
			host.save();
		}
		if (!announced && now >= start - Math.max(1, settings().getInt("announce-hours-before", 24)) * 3600L) {
			announced = true;
			host.save();
			host.update("📅 " + title() + ": " + Weekly.when(start, host.zone()), howToPlay() + "\n\n🏆 " + prizeText(), 0x3498DB, true);
			host.broadcast(Component.text("Coming up: " + title() + ", " + Weekly.when(start, host.zone()) + ". /event", NamedTextColor.YELLOW));
			host.fanfare("Coming up: " + title(), NamedTextColor.YELLOW, Weekly.when(start, host.zone()), "block.note_block.pling");
		}
		int remind = Math.max(1, settings().getInt("reminder-minutes-before", 15));
		if (!reminded && now >= start - remind * 60L && now < start) {
			reminded = true;
			host.save();
			host.update("⏰ " + title() + " starts in " + remind + " minutes!", howToPlay(), 0xE67E22, false);
			host.broadcast(Component.text(title() + " starts in " + remind + " minutes!", NamedTextColor.YELLOW));
			host.fanfare(title(), NamedTextColor.YELLOW, "Starts in " + remind + " minutes! /minigames", "block.note_block.pling");
		}
		if (now >= start) begin();
	}

	private void schedule(long now) {
		if (!pickGame()) {
			boolean changed = start != 0 || announced || reminded || running || !scores.isEmpty();
			start = 0;
			announced = reminded = running = false;
			scores.clear();
			if (changed) host.save();
			return;
		}
		start = Weekly.of(settings(), kind == Kind.TOURNAMENT ? "WEDNESDAY" : "FRIDAY", "20:00", host.zone()).next(now);
		announced = reminded = running = false;
		scores.clear();
		host.save();
	}

	private List<String> races() {
		return host.settings("race-night").getStringList("games");
	}

	private List<String> choices() {
		List<String> games = new ArrayList<>(settings().getStringList("games"));
		if (kind == Kind.TOURNAMENT) games.addAll(races());
		return TournamentGames.choices(games, races(), game, versusAllowed());
	}

	private boolean pickGame() {
		List<String> choices = choices();
		if (choices.isEmpty()) {
			if (!invalidPoolWarned) {
				host.plugin().getLogger().warning("Weekly Event: " + id + " needs a game different from its previous selection in weekly-event.yml.");
				invalidPoolWarned = true;
			}
			return false;
		}
		invalidPoolWarned = false;
		game = choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
		mode = TournamentGames.mode(game, races());
		return true;
	}

	/** Repair an unannounced legacy selection if the history shows it repeated the last event. */
	boolean repairLegacySchedule(ConfigurationSection saved, List<String> history, long now) {
		if (saved == null || saved.contains("timed-game") || running || announced || start <= now) return false;
		String marker = kind == Kind.TOURNAMENT ? " · 🏆 " : " · 🏁 Race Night: ";
		for (String entry : history) {
			int index = entry.indexOf(marker);
			if (index < 0) continue;
			String event = entry.substring(index + marker.length());
			String expected = kind == Kind.TOURNAMENT ? game + " Tournament:" : game + ":";
			return event.startsWith(expected) && pickGame();
		}
		return false;
	}

	/** Staff: start it now (with this week's game, or a new one if none). */
	boolean startNow() {
		if (game.isEmpty() || start == 0) schedule(Instant.now().getEpochSecond());
		if (game.isEmpty() || start == 0) return false;
		start = Instant.now().getEpochSecond();
		announced = reminded = true;
		begin();
		return true;
	}

	private void begin() {
		running = true;
		turnout = Bukkit.getOnlinePlayers().size();
		scores.clear();
		host.save();
		host.broadcast(Component.text(title() + " has started! ", NamedTextColor.GREEN).append(Component.text(howToPlay(), NamedTextColor.WHITE)));
		host.fanfare(title(), NamedTextColor.GOLD, "Starting now!", "block.bell.use");
		host.update("🎉 " + title() + " has started!", howToPlay() + "\nIt runs for **" + (duration() / 60) + " minutes**. Hop on!", 0x2ECC71, true);
	}

	/** Ends it: results, prizes, history. Also staff: stop. */
	void finish() {
		running = false;
		List<Map.Entry<String, Double>> ranked = new ArrayList<>(scores.entrySet());
		if (mode == Mode.TIME) ranked.sort(Map.Entry.comparingByValue());
		else ranked.sort(Map.Entry.<String, Double>comparingByValue().reversed());
		List<?> prizes = settings().getList("prizes", List.of(3000, 1500, 750));
		StringBuilder out = new StringBuilder();
		String[] medals = {"🥇", "🥈", "🥉"};
		if (ranked.isEmpty()) out.append("Nobody scored this time. Next week!");
		for (int i = 0; i < ranked.size() && i < 3; i++) {
			String name = ranked.get(i).getKey();
			double prize = i < prizes.size() && prizes.get(i) instanceof Number n ? n.doubleValue() : 0;
			OfflinePlayer p = Bukkit.getOfflinePlayerIfCached(name);
			if (p != null && prize > 0) Money.give(p, prize);
			out.append(medals[i]).append(" **").append(name).append("**: ").append(score(ranked.get(i).getValue()))
					.append(prize > 0 ? " · " + Money.format(prize) : "").append('\n');
		}
		host.update("🏁 " + title() + ": results", out.toString(), 0xF1C40F, false);
		host.broadcast(Component.text(title() + " is over!", NamedTextColor.GOLD));
		host.fanfare(title() + " is over!", NamedTextColor.GOLD,
				ranked.isEmpty() ? "Nobody scored this time" : ranked.get(0).getKey() + " wins!", "ui.toast.challenge_complete");
		for (String line : out.toString().split("\n")) {
			if (!line.isBlank()) Bukkit.broadcast(Component.text(" " + line.replace("**", ""), NamedTextColor.WHITE));
		}
		if (!ranked.isEmpty()) host.champion(ranked.get(0).getKey(), title());
		host.history(title() + ": " + (ranked.isEmpty() ? "nobody scored" : "🥇 " + ranked.get(0).getKey() + " (" + score(ranked.get(0).getValue()) + ")"));
		schedule(Instant.now().getEpochSecond() + 60);
	}

	// ---------- scores (from Skript) ----------

	/** A minigame win: counts in a tournament of that game. */
	void win(String name, String wonGame) {
		if (!running || mode != Mode.WINS || !TournamentGames.same(wonGame, game)) return;
		scores.merge(name, 1.0, Double::sum);
		host.save();
		Player p = host.onlinePlayer(name);
		if (p != null) p.sendActionBar(Component.text("+1 win in the " + game + " Tournament (" + score(scores.get(name)) + ")", NamedTextColor.GREEN));
	}

	/** A finished round of a game with a score: the best one counts. */
	void score(String name, double points, String playedGame) {
		if (!running || mode != Mode.SCORE || !TournamentGames.same(playedGame, game)) return;
		Player p = host.onlinePlayer(name);
		if (points < leastScore()) {
			if (p != null) p.sendActionBar(Component.text(score(points) + ": the " + game + " Tournament needs at least " + score(leastScore()), NamedTextColor.YELLOW));
			return;
		}
		Double best = scores.get(name);
		if (best != null && points <= best) return;
		scores.remove(name); // back to the end of the list, so a tie goes to whoever got there first
		scores.put(name, points);
		host.save();
		if (p != null) p.sendActionBar(Component.text("New " + game + " Tournament best: " + score(points) + "!", NamedTextColor.GREEN));
	}

	/** A race finish: the best time counts in a Race Night of that race. */
	void time(String name, double secs, String race) {
		if (!running || mode != Mode.TIME || !TournamentGames.same(race, game)) return;
		Double best = scores.get(name);
		if (best != null && secs >= best) return;
		scores.put(name, secs);
		host.save();
		Player p = host.onlinePlayer(name);
		if (p != null) {
			String event = kind == Kind.TOURNAMENT ? game + " Tournament" : "Race Night";
			p.sendActionBar(Component.text("New " + event + " best: " + score(secs) + "!", NamedTextColor.GREEN));
		}
	}

	List<String> status() {
		List<String> lines = new ArrayList<>();
		if (!enabled()) {
			lines.add((kind == Kind.TOURNAMENT ? "🏆 Minigame Tournament" : "🏁 Race Night") + ": off");
			return lines;
		}
		if (running) {
			long left = Math.max(0, start + duration() - Instant.now().getEpochSecond()) / 60;
			lines.add(title() + ": ON NOW, " + left + " minutes left. " + howToPlay());
			List<Map.Entry<String, Double>> ranked = new ArrayList<>(scores.entrySet());
			if (mode == Mode.TIME) ranked.sort(Map.Entry.comparingByValue());
			else ranked.sort(Map.Entry.<String, Double>comparingByValue().reversed());
			for (int i = 0; i < ranked.size() && i < 5; i++) lines.add("   " + (i + 1) + ". " + ranked.get(i).getKey() + ": " + score(ranked.get(i).getValue()));
		} else if (start > 0) {
			lines.add(title() + ": " + Weekly.when(start, host.zone()));
		}
		return lines;
	}

	void save(ConfigurationSection to) {
		to.set("game", game);
		to.set("timed-game", mode == Mode.TIME);
		to.set("mode", mode.name());
		to.set("turnout", turnout);
		to.set("start", start);
		to.set("announced", announced);
		to.set("reminded", reminded);
		to.set("running", running);
		List<String> list = new ArrayList<>();
		scores.forEach((n, s) -> list.add(s + "\t" + n));
		to.set("scores", list);
	}

	void load(ConfigurationSection from) {
		if (from == null) return;
		game = from.getString("game", "");
		if (from.getBoolean("timed-game", kind == Kind.RACE)) mode = Mode.TIME;
		else if (from.contains("mode")) mode = "SCORE".equals(from.getString("mode")) ? Mode.SCORE : Mode.WINS;
		else mode = from.getBoolean("running") ? Mode.WINS : TournamentGames.mode(game, races()); // saved by an older version
		turnout = from.getInt("turnout");
		start = from.getLong("start");
		announced = from.getBoolean("announced");
		reminded = from.getBoolean("reminded");
		running = from.getBoolean("running");
		scores.clear();
		for (String line : from.getStringList("scores")) {
			String[] p = line.split("\t", 2);
			try {
				if (p.length == 2) scores.put(p[1], Double.parseDouble(p[0]));
			} catch (NumberFormatException ignored) {
			}
		}
	}
}
